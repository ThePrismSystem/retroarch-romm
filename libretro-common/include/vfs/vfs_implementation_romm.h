/* Copyright  (C) 2010-2020 The RetroArch team
*
* ---------------------------------------------------------------------------------------
* The following license statement only applies to this file (vfs_implementation_romm.h).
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

#ifndef __LIBRETRO_SDK_VFS_IMPLEMENTATION_ROMM_H
#define __LIBRETRO_SDK_VFS_IMPLEMENTATION_ROMM_H

#include <stdio.h>
#include <stdint.h>
#include <stddef.h>

#include <boolean.h>
#include <retro_common_api.h>

RETRO_BEGIN_DECLS

/* "romm://<file id>/<file name>" paths are files of a RomM server. They can
 * only be read. What reads them is set by the frontend; until then, or without
 * a frontend that does, no such file exists. */
typedef struct retro_vfs_romm_source
{
   /* Returns NULL if there's no such file. */
   void *(*open)(const char *path);
   /* Returns fewer bytes than asked for at the end of the file, or after an
    * error. May be called from any thread, but not twice at a time for a file. */
   int64_t (*read)(void *file, int64_t offset, void *s, size_t len);
   void (*close)(void *file);
   /* The size of a file that needn't be open; -1 if there's no such file. */
   int64_t (*size)(const char *path);
} retro_vfs_romm_source_t;

/* @source isn't copied, and NULL removes the one that is set. Call it before
 * any of these files is opened. */
void retro_vfs_set_source_romm(const retro_vfs_romm_source_t *source);

bool retro_vfs_path_is_romm(const char *path);

/* @mode is the one of retro_vfs_file_open_impl(). */
FILE *retro_vfs_file_open_romm(const char *path, unsigned mode);

/* See retro_vfs_stat_impl(). */
int retro_vfs_stat_romm(const char *path, int32_t *size);

RETRO_END_DECLS

#endif
