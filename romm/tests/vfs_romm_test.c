/* Reads "romm://" paths through the file layer, with a made-up source in
 * place of the RomM engine. */

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <compat/strl.h>
#include <file/file_path.h>
#include <retro_miscellaneous.h>
#include <streams/file_stream.h>
#include <vfs/vfs_implementation.h>
#include <vfs/vfs_implementation_romm.h>

#define GAME      "romm://7/Game (USA).chd"
#define GAME_SIZE INT64_C(6000000000) /* more than 32 bits can hold */
#define EMPTY     "romm://8/Empty.cue"

static int failures;
static int opened;
static int closed;

#define CHECK(condition) \
   do { \
      if (!(condition)) { \
         fprintf(stderr, "%s:%d: %s\n", __FILE__, __LINE__, #condition); \
         failures++; \
      } \
   } while (0)

static uint8_t byte_at(int64_t offset)
{
   return (uint8_t)((offset * 31 + (offset >> 16)) & 0xff);
}

static int64_t fake_size(const char *path)
{
   if (!strcmp(path, GAME))
      return GAME_SIZE;
   if (!strcmp(path, EMPTY))
      return 0;
   return -1;
}

static void *fake_open(const char *path)
{
   int64_t *file;
   if (fake_size(path) < 0)
      return NULL;
   file  = (int64_t*)malloc(sizeof(*file));
   *file = fake_size(path);
   opened++;
   return file;
}

static int64_t fake_read(void *file, int64_t offset, void *s, size_t len)
{
   size_t i;
   int64_t size = *(int64_t*)file;
   if (offset >= size)
      return 0;
   if ((int64_t)len > size - offset)
      len = (size_t)(size - offset);
   for (i = 0; i < len; i++)
      ((uint8_t*)s)[i] = byte_at(offset + (int64_t)i);
   return (int64_t)len;
}

static void fake_close(void *file)
{
   closed++;
   free(file);
}

static const retro_vfs_romm_source_t source =
{
   fake_open, fake_read, fake_close, fake_size
};

static bool matches(const uint8_t *s, int64_t offset, size_t len)
{
   size_t i;
   for (i = 0; i < len; i++)
      if (s[i] != byte_at(offset + (int64_t)i))
         return false;
   return true;
}

static void test_without_source(void)
{
   retro_vfs_set_source_romm(NULL);
   CHECK(!filestream_open(GAME, RETRO_VFS_FILE_ACCESS_READ, 0));
   CHECK(!path_is_valid(GAME));
}

static void test_reading(void)
{
   uint8_t buf[5000];
   int64_t far  = GAME_SIZE - 100;
   RFILE *file  = filestream_open(GAME, RETRO_VFS_FILE_ACCESS_READ,
         RETRO_VFS_FILE_ACCESS_HINT_NONE);
   CHECK(file != NULL);
   if (!file)
      return;
   CHECK(filestream_get_size(file) == GAME_SIZE);
   CHECK(filestream_tell(file) == 0);
   CHECK(filestream_read(file, buf, 8) == 8);
   CHECK(matches(buf, 0, 8));
   CHECK(filestream_read(file, buf, sizeof(buf)) == (int64_t)sizeof(buf));
   CHECK(matches(buf, 8, sizeof(buf)));
   CHECK(filestream_tell(file) == 8 + (int64_t)sizeof(buf));

   filestream_seek(file, far, RETRO_VFS_SEEK_POSITION_START);
   CHECK(filestream_tell(file) == far);
   CHECK(filestream_read(file, buf, sizeof(buf)) == 100);
   CHECK(matches(buf, far, 100));
   CHECK(filestream_read(file, buf, 1) == 0);

   filestream_seek(file, -50, RETRO_VFS_SEEK_POSITION_END);
   CHECK(filestream_getc(file) == byte_at(GAME_SIZE - 50));
   filestream_seek(file, 9, RETRO_VFS_SEEK_POSITION_CURRENT);
   CHECK(filestream_getc(file) == byte_at(GAME_SIZE - 40));
   filestream_rewind(file);
   CHECK(filestream_getc(file) == byte_at(0));

   closed = 0;
   CHECK(filestream_close(file) == 0);
   CHECK(closed == 1);
}

static void test_read_only(void)
{
   opened = 0;
   CHECK(!filestream_open(GAME, RETRO_VFS_FILE_ACCESS_WRITE, 0));
   CHECK(!filestream_open(GAME, RETRO_VFS_FILE_ACCESS_READ_WRITE
         | RETRO_VFS_FILE_ACCESS_UPDATE_EXISTING, 0));
   CHECK(opened == 0);
   CHECK(filestream_delete(GAME) != 0);
   CHECK(filestream_rename(GAME, "/tmp/never") != 0);
}

static void test_existence(void)
{
   CHECK(path_is_valid(GAME));
   CHECK(path_is_valid(EMPTY));
   CHECK(!path_is_directory(GAME));
   CHECK(!path_is_valid("romm://7/Other.chd"));
   CHECK(!filestream_open("romm://9/Missing.chd", RETRO_VFS_FILE_ACCESS_READ, 0));
   CHECK(path_is_valid("/")); /* other paths are read as before */
   CHECK(!path_is_valid("/no/such/file"));
}

static void test_paths(void)
{
   char path[PATH_MAX_LENGTH];
   CHECK(path_is_absolute(GAME));
   strlcpy(path, GAME, sizeof(path));
   path_resolve_realpath(path, sizeof(path), true);
   CHECK(!strcmp(path, GAME));
   path_resolve_realpath(path, sizeof(path), false);
   CHECK(!strcmp(path, GAME));
   /* How cores look for the discs that a playlist file names. */
   fill_pathname_resolve_relative(path, GAME, "Game (USA) (Disc 2).chd",
         sizeof(path));
   CHECK(!strcmp(path, "romm://7/Game (USA) (Disc 2).chd"));
   fill_pathname_resolve_relative(path, GAME, EMPTY, sizeof(path));
   CHECK(!strcmp(path, EMPTY));
}

int main(void)
{
   test_without_source();
   retro_vfs_set_source_romm(&source);
   test_reading();
   test_read_only();
   test_existence();
   test_paths();
   if (failures)
   {
      fprintf(stderr, "%d checks failed\n", failures);
      return 1;
   }
   puts("vfs_romm_test: passed");
   return 0;
}
