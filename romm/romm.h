/* RomM in RetroArch: games that are streamed from a RomM server, whose saves are kept there too.
 *
 * The work is done by the app's Kotlin side (pkg/android/phoenix-romm) and the RomM kit; these are
 * the calls RetroArch makes to it. All of them belong on RetroArch's main thread unless noted, and
 * none waits for the network, except for romm_local_copy. */

#ifndef ROMM_H__
#define ROMM_H__

#include <stddef.h>

#include <boolean.h>
#include <retro_common_api.h>

RETRO_BEGIN_DECLS

/* Every pass of the main loop: does what the app has asked for since the last one. */
void romm_iterate(void);

/* The game has shown a frame. */
void romm_frame_shown(void);

/* Gives a game to the app, which gets its saves and its core before it asks for it to be loaded.
 * Returns false if the app has nothing to do for it, so that it can be loaded right away. */
bool romm_hold_launch(const char *core_path, const char *path, const char *label);

/* The same for a game on RomM, which always goes through the app. @core_path may be NULL: then the
 * app picks one. Returns false, after telling the player, if it can't be started. */
bool romm_start(const char *core_path, const char *path, const char *label);

/* The core has been unloaded and has written its saves. */
void romm_content_closed(void);

/* RetroArch is about to end its process. */
void romm_shutdown(void);

void romm_show_settings(void);

/* Gets the cover of a game on RomM, to be stored at @thumbnail_path. Returns false if this isn't
 * one; the thumbnail is drawn again once it's there. */
bool romm_request_cover(const char *path, const char *thumbnail_path);

/* Copies a game, and the files that go with it, to @cache_dir for a core that can't read it from
 * RomM. Writes the path of the copy to @s. This can take long. */
bool romm_local_copy(const char *path, const char *cache_dir, char *s, size_t len);

/* The disc in @cache_dir that the app has unpacked from the archive at @path, if there is one. */
bool romm_unpacked(const char *path, const char *cache_dir, char *s, size_t len);

/* The folder of the library a game on RomM is in, such as "psx". */
bool romm_platform_folder(const char *path, char *s, size_t len);

RETRO_END_DECLS

#endif
