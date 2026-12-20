#if defined(__linux__) && !defined(_GNU_SOURCE)
#define _GNU_SOURCE /* fopencookie */
#endif

/* Copyright  (C) 2010-2020 The RetroArch team
*
* ---------------------------------------------------------------------------------------
* The following license statement only applies to this file (vfs_implementation_romm.c).
* ---------------------------------------------------------------------------------------
*
* Permission is hereby granted, free of charge,
* to any person obtaining a copy of this software and associated documentation files (the "Software"),
* to deal in the Software without restriction, including without limitation the rights to
* use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software,
* and to permit persons to whom the Software is furnished to do so, subject to the following conditions:
*
* The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
*
* THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED,
* INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
* FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT.
* IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
* WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
* OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
*/

#include <stdlib.h>
#include <string.h>

#include <libretro.h>
#include <vfs/vfs_implementation_romm.h>

#define ROMM_PREFIX "romm://"

typedef struct
{
   const retro_vfs_romm_source_t *source;
   void *handle;
   int64_t pos;
   int64_t size;
} romm_file_t;

static const retro_vfs_romm_source_t *romm_source = NULL;

void retro_vfs_set_source_romm(const retro_vfs_romm_source_t *source)
{
   romm_source = source;
}

bool retro_vfs_path_is_romm(const char *path)
{
   return path && !strncmp(path, ROMM_PREFIX, sizeof(ROMM_PREFIX) - 1);
}

static int64_t romm_file_read(romm_file_t *file, char *s, size_t len)
{
   int64_t ret = file->source->read(file->handle, file->pos, s, len);
   if (ret > 0)
      file->pos += ret;
   return ret;
}

static int64_t romm_file_seek(romm_file_t *file, int64_t offset, int whence)
{
   int64_t pos = offset;

   if (whence == SEEK_CUR)
      pos += file->pos;
   else if (whence == SEEK_END)
      pos += file->size;

   if (pos < 0)
      return -1;
   file->pos = pos;
   return pos;
}

static int romm_file_close(void *data)
{
   romm_file_t *file = (romm_file_t*)data;
   file->source->close(file->handle);
   free(file);
   return 0;
}

/* A stdio stream that reads from the source, so the rest of the file layer
 * treats it like any other file. */
#ifdef __ANDROID__
static int romm_cookie_read(void *data, char *s, int len)
{
   return (int)romm_file_read((romm_file_t*)data, s, (size_t)len);
}

static fpos64_t romm_cookie_seek(void *data, fpos64_t offset, int whence)
{
   return romm_file_seek((romm_file_t*)data, offset, whence);
}

static FILE *romm_open_stream(romm_file_t *file)
{
   return funopen64(file, romm_cookie_read, NULL, romm_cookie_seek,
         romm_file_close);
}
#else
static ssize_t romm_cookie_read(void *data, char *s, size_t len)
{
   return (ssize_t)romm_file_read((romm_file_t*)data, s, len);
}

static int romm_cookie_seek(void *data, off64_t *offset, int whence)
{
   int64_t pos = romm_file_seek((romm_file_t*)data, *offset, whence);
   if (pos < 0)
      return -1;
   *offset = pos;
   return 0;
}

static FILE *romm_open_stream(romm_file_t *file)
{
   cookie_io_functions_t functions;
   functions.read  = romm_cookie_read;
   functions.write = NULL;
   functions.seek  = romm_cookie_seek;
   functions.close = romm_file_close;
   return fopencookie(file, "rb", functions);
}
#endif

FILE *retro_vfs_file_open_romm(const char *path, unsigned mode)
{
   FILE *stream;
   romm_file_t *file;
   const retro_vfs_romm_source_t *source = romm_source;

   if (!source || mode != RETRO_VFS_FILE_ACCESS_READ)
      return NULL;
   if (!(file = (romm_file_t*)malloc(sizeof(*file))))
      return NULL;

   file->source = source;
   file->pos    = 0;
   file->size   = source->size(path);
   file->handle = (file->size < 0) ? NULL : source->open(path);
   if (!file->handle)
   {
      free(file);
      return NULL;
   }

   if (!(stream = romm_open_stream(file)))
   {
      romm_file_close(file);
      return NULL;
   }

   /* The source keeps what it has read in memory. A buffer of our own would
    * make it fetch more than the core asked for after every seek. */
   setvbuf(stream, NULL, _IONBF, 0);
   return stream;
}

int retro_vfs_stat_romm(const char *path, int32_t *size)
{
   int64_t _size = romm_source ? romm_source->size(path) : -1;

   if (_size < 0)
      return 0;
   if (size)
      *size = (int32_t)_size;
   return RETRO_VFS_STAT_IS_VALID;
}
