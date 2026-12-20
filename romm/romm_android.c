/* The RetroArch side of RomM: passes launches, closed games and covers to the app's Kotlin side
 * (RetroArchBridge and RommNative in pkg/android/phoenix-romm), and does on RetroArch's main thread
 * what it asks for. */

#include <dlfcn.h>
#include <stdlib.h>
#include <string.h>

#include <jni.h>

#include <compat/strl.h>
#include <rthreads/rthreads.h>
#include <string/stdstring.h>
#include <vfs/vfs_implementation_romm.h>

#include "romm.h"
#include "../command.h"
#include "../configuration.h"
#include "../content.h"
#include "../defaults.h"
#include "../paths.h"
#include "../playlist.h"
#include "../retroarch.h"
#include "../runloop.h"
#include "../tasks/tasks_internal.h"
#ifdef HAVE_MENU
#include "../menu/menu_driver.h"
#endif
#include "../frontend/drivers/platform_unix.h"

extern void android_input_take(void); /* input/drivers/android_input.c */

#define ROMM_JNI(type, name) \
   JNIEXPORT type JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_##name

enum romm_request
{
   ROMM_LAUNCH            = (1 << 0),
   ROMM_CLOSE             = (1 << 1),
   ROMM_REFRESH_PLAYLISTS = (1 << 2),
   ROMM_REFRESH_THUMBNAIL = (1 << 3)
};

static struct
{
   jclass bridge; /* NULL until the app has started */
   jmethodID on_started;
   jmethodID on_settings;
   jmethodID hold;
   jmethodID start;
   jmethodID on_closed;
   jmethodID show_settings;
   jmethodID fetch_cover;
   jmethodID on_shutdown;

   slock_t *lock; /* for the requests */
   unsigned requests;
   bool new_core;
   char launch_core[PATH_MAX_LENGTH];
   char launch_path[PATH_MAX_LENGTH];
   char launch_label[NAME_MAX_LENGTH];

   /* Only used on RetroArch's main thread. */
   char playing[PATH_MAX_LENGTH];
   bool started;
   bool launching;
} romm_st;

static JNIEnv *romm_env(void)
{
   return romm_st.bridge ? jni_thread_getenv() : NULL;
}

/* An exception in the app's code must not take RetroArch down. */
static bool romm_failed(JNIEnv *env)
{
   if (!(*env)->ExceptionCheck(env))
      return false;
   (*env)->ExceptionDescribe(env);
   (*env)->ExceptionClear(env);
   return true;
}

/* Paths are UTF-8, which NewStringUTF only takes for characters of the basic plane. */
static jbyteArray romm_bytes(JNIEnv *env, const char *s)
{
   jsize len        = s ? (jsize)strlen(s) : 0;
   jbyteArray array = (*env)->NewByteArray(env, len);
   if (array && len)
      (*env)->SetByteArrayRegion(env, array, 0, len, (const jbyte*)s);
   return array;
}

static void romm_string(JNIEnv *env, jbyteArray array, char *s, size_t len)
{
   size_t _len = array ? (size_t)(*env)->GetArrayLength(env, array) : 0;
   if (_len >= len)
      _len = len - 1;
   if (_len)
      (*env)->GetByteArrayRegion(env, array, 0, (jsize)_len, (jbyte*)s);
   s[_len] = '\0';
}

static void romm_request(unsigned request)
{
   if (!romm_st.lock)
      return;
   slock_lock(romm_st.lock);
   romm_st.requests |= request;
   slock_unlock(romm_st.lock);
}

/* Tells the app where RetroArch keeps things, which the player can change at any time. */
static void romm_send_settings(JNIEnv *env)
{
   size_t i;
   settings_t *settings = config_get_ptr();
   const char *folders[9];
   jobjectArray array;
   jint flags           = 0;

   folders[0] = settings->paths.directory_playlist;
   folders[1] = settings->paths.directory_thumbnails;
   folders[2] = dir_get_ptr(RARCH_DIR_SAVEFILE);
   folders[3] = dir_get_ptr(RARCH_DIR_SAVESTATE);
   folders[4] = settings->paths.directory_libretro;
   folders[5] = settings->paths.path_libretro_info;
   folders[6] = settings->paths.directory_system;
   folders[7] = settings->paths.directory_cache;
   folders[8] = settings->paths.directory_menu_config;

   if (settings->bools.sort_savefiles_enable)
      flags |= 1;
   if (settings->bools.sort_savefiles_by_content_enable)
      flags |= 2;
   if (settings->bools.sort_savestates_enable)
      flags |= 4;
   if (settings->bools.sort_savestates_by_content_enable)
      flags |= 8;

   array = (*env)->NewObjectArray(env, ARRAY_SIZE(folders),
         (*env)->FindClass(env, "[B"), NULL);
   for (i = 0; i < ARRAY_SIZE(folders); i++)
   {
      jbyteArray folder = romm_bytes(env, folders[i]);
      (*env)->SetObjectArrayElement(env, array, (jsize)i, folder);
      (*env)->DeleteLocalRef(env, folder);
   }
   (*env)->CallStaticVoidMethod(env, romm_st.bridge, romm_st.on_settings,
         array, flags);
   romm_failed(env);
   (*env)->DeleteLocalRef(env, array);
}

static void romm_call_with_path(JNIEnv *env, jmethodID method, const char *path)
{
   jbyteArray j_path = romm_bytes(env, path);
   (*env)->CallStaticVoidMethod(env, romm_st.bridge, method, j_path);
   romm_failed(env);
   (*env)->DeleteLocalRef(env, j_path);
}

static void romm_launch(void)
{
   content_ctx_info_t content_info = {0};
   char core[PATH_MAX_LENGTH];
   char path[PATH_MAX_LENGTH];
   char label[NAME_MAX_LENGTH];
   bool new_core;

   slock_lock(romm_st.lock);
   strlcpy(core,  romm_st.launch_core,  sizeof(core));
   strlcpy(path,  romm_st.launch_path,  sizeof(path));
   strlcpy(label, romm_st.launch_label, sizeof(label));
   new_core         = romm_st.new_core;
   romm_st.new_core = false;
   slock_unlock(romm_st.lock);

   if (new_core)
      command_event(CMD_EVENT_CORE_INFO_INIT, NULL);

   romm_st.launching = true;
   /* RetroArch goes back to its dummy core if the game doesn't load. */
   if (   task_push_load_content_from_playlist_from_menu(core, path,
            string_is_empty(label) ? NULL : label, &content_info, NULL, NULL)
       && !retroarch_ctl(RARCH_CTL_IS_DUMMY_CORE, NULL))
      strlcpy(romm_st.playing, path, sizeof(romm_st.playing));
   else
   {
      JNIEnv *env = romm_env();
      if (env)
         romm_call_with_path(env, romm_st.on_closed, path);
   }
   romm_st.launching = false;
}

static void romm_refresh_playlists(void)
{
#ifdef HAVE_MENU
   struct menu_state *menu_st  = menu_state_get_ptr();
   playlist_t *cached_playlist = playlist_get_cached();

   /* The one on screen has to be read again, or its old contents are
    * written back later. */
   if (cached_playlist)
   {
      playlist_config_t playlist_config;
      if (playlist_config_copy(playlist_get_config(cached_playlist),
               &playlist_config))
      {
         playlist_free_cached();
         playlist_init_cached(&playlist_config);
      }
   }
   if (menu_st->driver_ctx && menu_st->driver_ctx->environ_cb)
      menu_st->driver_ctx->environ_cb(MENU_ENVIRON_RESET_HORIZONTAL_LIST,
            NULL, menu_st->userdata);
#endif
}

static void romm_refresh_thumbnail(void)
{
#ifdef HAVE_MENU
   struct menu_state *menu_st = menu_state_get_ptr();
   if (   (menu_st->flags & MENU_ST_FLAG_ALIVE)
       && menu_st->driver_ctx
       && menu_st->driver_ctx->refresh_thumbnail_image)
      menu_st->driver_ctx->refresh_thumbnail_image(menu_st->userdata,
            menu_st->selection_ptr);
#endif
}

void romm_iterate(void)
{
   unsigned requests;
   JNIEnv *env;

   if (!romm_st.lock)
      return;

   if (!romm_st.started && (env = romm_env()))
   {
      romm_st.started = true;
      romm_send_settings(env);
      (*env)->CallStaticVoidMethod(env, romm_st.bridge, romm_st.on_started);
      romm_failed(env);
   }

   slock_lock(romm_st.lock);
   requests         = romm_st.requests;
   /* The game may need another video driver, which RetroArch
    * can't switch to while it's unfocused: the one it has
    * draws nothing until then. */
   if (((struct android_app*)g_android)->unfocused)
      requests     &= ~ROMM_LAUNCH;
   romm_st.requests &= ~requests;
   slock_unlock(romm_st.lock);

   if (!requests)
      return;
   if ((requests & ROMM_CLOSE) && !string_is_empty(romm_st.playing))
      command_event(CMD_EVENT_UNLOAD_CORE, NULL);
   if (requests & ROMM_REFRESH_PLAYLISTS)
      romm_refresh_playlists();
   if (requests & ROMM_REFRESH_THUMBNAIL)
      romm_refresh_thumbnail();
   if (requests & ROMM_LAUNCH)
      romm_launch();
}

static bool romm_give(jmethodID method, const char *core_path,
      const char *path, const char *label)
{
   bool ret;
   jbyteArray j_core, j_path, j_label;
   JNIEnv *env = romm_env();

   if (!env || romm_st.launching || string_is_empty(path))
      return false;

   romm_send_settings(env);
   j_core  = romm_bytes(env, core_path);
   j_path  = romm_bytes(env, path);
   j_label = romm_bytes(env, label);
   ret     = (*env)->CallStaticBooleanMethod(env, romm_st.bridge, method,
         j_path, j_core, j_label);
   if (romm_failed(env))
      ret  = false;
   (*env)->DeleteLocalRef(env, j_core);
   (*env)->DeleteLocalRef(env, j_path);
   (*env)->DeleteLocalRef(env, j_label);

   /* The saves of the game that is open have to be written, and those of the
    * new one can only be put in place while it isn't. */
   if (ret && (runloop_get_flags() & RUNLOOP_FLAG_CORE_RUNNING)
           && !retroarch_ctl(RARCH_CTL_IS_DUMMY_CORE, NULL))
      command_event(CMD_EVENT_UNLOAD_CORE, NULL);
   return ret;
}

bool romm_hold_launch(const char *core_path, const char *path,
      const char *label)
{
   return romm_give(romm_st.hold, core_path, path, label);
}

bool romm_start(const char *core_path, const char *path, const char *label)
{
   return romm_give(romm_st.start, core_path, path, label);
}

void romm_content_closed(void)
{
   char path[PATH_MAX_LENGTH];
   JNIEnv *env = romm_env();

   if (!env || string_is_empty(romm_st.playing))
      return;
   strlcpy(path, romm_st.playing, sizeof(path));
   romm_st.playing[0] = '\0';
   romm_call_with_path(env, romm_st.on_closed, path);
}

void romm_shutdown(void)
{
   JNIEnv *env = romm_env();
   if (!env)
      return;
   (*env)->CallStaticVoidMethod(env, romm_st.bridge, romm_st.on_shutdown);
   romm_failed(env);
}

void romm_show_settings(void)
{
   JNIEnv *env = romm_env();
   if (!env)
      return;
   (*env)->CallStaticVoidMethod(env, romm_st.bridge, romm_st.show_settings);
   romm_failed(env);
}

bool romm_request_cover(const char *path, const char *thumbnail_path)
{
   jbyteArray j_path, j_thumbnail;
   JNIEnv *env = romm_env();

   if (!env || !retro_vfs_path_is_romm(path))
      return false;
   /* RomM has box art only. */
   if (!strstr(thumbnail_path, "/Named_Boxarts/"))
      return true;

   j_path      = romm_bytes(env, path);
   j_thumbnail = romm_bytes(env, thumbnail_path);
   (*env)->CallStaticVoidMethod(env, romm_st.bridge, romm_st.fetch_cover,
         j_path, j_thumbnail);
   romm_failed(env);
   (*env)->DeleteLocalRef(env, j_path);
   (*env)->DeleteLocalRef(env, j_thumbnail);
   return true;
}

/* Called once, when the app starts. */
ROMM_JNI(void, install)(JNIEnv *env, jclass clazz, jclass bridge)
{
   romm_st.on_started    = (*env)->GetStaticMethodID(env, bridge, "onStarted", "()V");
   romm_st.on_settings   = (*env)->GetStaticMethodID(env, bridge, "onSettings", "([[BI)V");
   romm_st.hold          = (*env)->GetStaticMethodID(env, bridge, "hold", "([B[B[B)Z");
   romm_st.start         = (*env)->GetStaticMethodID(env, bridge, "start", "([B[B[B)Z");
   romm_st.on_closed     = (*env)->GetStaticMethodID(env, bridge, "onClosed", "([B)V");
   romm_st.show_settings = (*env)->GetStaticMethodID(env, bridge, "showSettings", "()V");
   romm_st.fetch_cover   = (*env)->GetStaticMethodID(env, bridge, "fetchCover", "([B[B)V");
   romm_st.on_shutdown   = (*env)->GetStaticMethodID(env, bridge, "onShutdown", "()V");
   if ((*env)->ExceptionCheck(env))
      return; /* the app reports it */
   romm_st.lock          = slock_new();
   romm_st.bridge        = (jclass)(*env)->NewGlobalRef(env, bridge);
}

ROMM_JNI(void, launch)(JNIEnv *env, jclass clazz, jbyteArray core,
      jbyteArray path, jbyteArray label, jboolean new_core)
{
   slock_lock(romm_st.lock);
   romm_string(env, core,  romm_st.launch_core,  sizeof(romm_st.launch_core));
   romm_string(env, path,  romm_st.launch_path,  sizeof(romm_st.launch_path));
   romm_string(env, label, romm_st.launch_label, sizeof(romm_st.launch_label));
   romm_st.new_core  = new_core;
   romm_st.requests |= ROMM_LAUNCH;
   slock_unlock(romm_st.lock);
}

ROMM_JNI(void, closeGame)(JNIEnv *env, jclass clazz)
{
   romm_request(ROMM_CLOSE);
}

/* For any thread: takes the input RetroArch can't take while it waits. */
ROMM_JNI(void, takeInput)(JNIEnv *env, jclass clazz)
{
   android_input_take();
}

ROMM_JNI(void, refreshPlaylists)(JNIEnv *env, jclass clazz)
{
   romm_request(ROMM_REFRESH_PLAYLISTS);
}

ROMM_JNI(void, refreshThumbnail)(JNIEnv *env, jclass clazz)
{
   romm_request(ROMM_REFRESH_THUMBNAIL);
}

/* The name a core goes by, which is also that of its save folders; NULL if it can't be loaded. */
ROMM_JNI(jbyteArray, coreName)(JNIEnv *env, jclass clazz, jbyteArray j_path)
{
   char path[PATH_MAX_LENGTH];
   void (*get_info)(struct retro_system_info*);
   struct retro_system_info info = {0};
   jbyteArray name               = NULL;
   void *core                    = NULL;

   romm_string(env, j_path, path, sizeof(path));
   if (!(core = dlopen(path, RTLD_LAZY | RTLD_LOCAL)))
      return NULL;
   if ((get_info = (void (*)(struct retro_system_info*))
         dlsym(core, "retro_get_system_info")))
   {
      get_info(&info);
      if (!string_is_empty(info.library_name))
         name = romm_bytes(env, info.library_name);
   }
   dlclose(core);
   return name;
}
