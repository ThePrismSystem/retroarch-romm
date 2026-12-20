// Reads "romm://" paths with the RomM-On-Demand engine, for RetroArch's file layer.

#include "romm_files.h"

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <memory>
#include <system_error>

#include <jni.h>

#include <vfs/vfs_implementation_romm.h>

#include "RomMEngine.h"
#include "romm.h"

namespace fs = std::filesystem;

namespace
{
constexpr std::size_t COPY_CHUNK = 1024 * 1024;

Romm::Files s_files;

// The path the engine knows the file by.
std::string Resolve(const char* path)
{
  return s_files.Resolve(path).value_or(path);
}

void* Open(const char* path)
{
  return RomM::OpenFile::Open(Resolve(path)).release();
}

std::int64_t Read(void* file, std::int64_t offset, void* s, std::size_t len)
{
  return static_cast<std::int64_t>(static_cast<RomM::OpenFile*>(file)->Read(
      static_cast<std::uint64_t>(offset), static_cast<std::uint8_t*>(s), len));
}

void Close(void* file)
{
  delete static_cast<RomM::OpenFile*>(file);
}

std::int64_t Size(const char* path)
{
  const std::optional<std::uint64_t> size = RomM::KnownSize(Resolve(path));
  return size ? static_cast<std::int64_t>(*size) : -1;
}

const struct Install
{
  Install()
  {
    static constexpr retro_vfs_romm_source_t source = {Open, Read, Close, Size};
    retro_vfs_set_source_romm(&source);
  }
} s_install;

bool Give(const std::string& path, char* s, std::size_t len)
{
  if (path.empty() || path.size() >= len)
    return false;
  std::memcpy(s, path.c_str(), path.size() + 1);
  return true;
}

// The copy of a game is in a folder named after its file id.
fs::path CopyFolder(const char* cache_dir, std::uint64_t id)
{
  return fs::path(cache_dir) / "romm" / std::to_string(id);
}

std::string Text(JNIEnv* env, jbyteArray bytes)
{
  std::string text(static_cast<std::size_t>(env->GetArrayLength(bytes)), '\0');
  env->GetByteArrayRegion(bytes, 0, static_cast<jsize>(text.size()),
                          reinterpret_cast<jbyte*>(text.data()));
  return text;
}

std::string FileName(const std::string& path)
{
  return path.substr(path.rfind('/') + 1);
}

// Whether the file only lists others, which then have to be copied too.
bool NamesOtherFiles(const std::string& path)
{
  std::string extension = path.substr(path.rfind('.') + 1);
  std::transform(extension.begin(), extension.end(), extension.begin(),
                 [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
  for (const char* const list : {"m3u", "cue", "gdi", "ccd", "toc", "mds"})
  {
    if (extension == list)
      return true;
  }
  return false;
}

bool Copy(const std::string& path, const fs::path& to)
{
  const std::unique_ptr<RomM::OpenFile> file = RomM::OpenFile::Open(path);
  if (!file)
    return false;
  std::error_code error;
  if (fs::file_size(to, error) == file->Size() && !error)
    return true;

  const fs::path partial = to.string() + ".part";
  std::FILE* const out = std::fopen(partial.c_str(), "wb");
  if (!out)
    return false;
  const auto chunk = std::make_unique<std::uint8_t[]>(COPY_CHUNK);
  std::uint64_t done = 0;
  while (done < file->Size())
  {
    const std::size_t count = file->Read(done, chunk.get(), COPY_CHUNK);
    if (count == 0 || std::fwrite(chunk.get(), 1, count, out) != count)
      break;
    done += count;
  }
  const bool complete = std::fclose(out) == 0 && done == file->Size();
  if (complete)
    fs::rename(partial, to, error);
  else
    fs::remove(partial, error);
  return complete && !error;
}
}  // namespace

extern "C" {

void romm_frame_shown(void)
{
  RomM::FrameShown();
}

bool romm_platform_folder(const char* path, char* s, size_t len)
{
  return Give(s_files.Platform(path), s, len);
}

bool romm_unpacked(const char* path, const char* cache_dir, char* s, size_t len)
{
  const std::string archive = Resolve(std::string(path, std::strcspn(path, "#")).c_str());
  const std::optional<std::uint64_t> id = RomM::ParseFileId(archive);
  if (!id || !cache_dir || NamesOtherFiles(archive))
    return false;
  // The app has left a note of the file to open.
  const fs::path folder = CopyFolder(cache_dir, *id);
  std::string sheet;
  std::ifstream note(folder / ".sheet");
  return std::getline(note, sheet) && Give((folder / sheet).string(), s, len);
}

bool romm_local_copy(const char* path, const char* cache_dir, char* s, size_t len)
{
  const std::string game = Resolve(path);
  const std::optional<std::uint64_t> id = RomM::ParseFileId(game);
  if (!id)
    return false;
  std::vector<std::string> needed{game};
  if (NamesOtherFiles(game))
    needed = s_files.OfSameRom(game);

  // One game at a time: the copies are as large as the games.
  std::error_code error;
  const fs::path folder = CopyFolder(cache_dir, *id);
  for (const fs::directory_entry& entry : fs::directory_iterator(folder.parent_path(), error))
  {
    if (entry.path() != folder)
      fs::remove_all(entry.path(), error);
  }
  fs::create_directories(folder, error);

  for (const std::string& file : needed)
  {
    if (!Copy(file, folder / FileName(file)))
      return false;
  }
  return Give((folder / FileName(game)).string(), s, len);
}

// The files of the library, one per line of UTF-8: id, ROM id, folder and name, separated by tabs.
JNIEXPORT void JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_setFiles(
    JNIEnv* env, jclass, jbyteArray j_list)
{
  const std::string list = Text(env, j_list);
  std::vector<Romm::File> files;
  for (std::size_t start = 0; start < list.size();)
  {
    const std::size_t end = std::min(list.find('\n', start), list.size());
    const std::size_t rom = list.find('\t', start) + 1;
    const std::size_t folder = list.find('\t', rom) + 1;
    const std::size_t name = list.find('\t', folder) + 1;
    if (rom && folder && name && name <= end)
    {
      files.push_back({std::strtoull(list.c_str() + start, nullptr, 10),
                       std::strtoull(list.c_str() + rom, nullptr, 10),
                       list.substr(folder, name - 1 - folder), list.substr(name, end - name)});
    }
    start = end + 1;
  }
  s_files.Set(std::move(files));
}

// Files for the app itself: it gets 0 for one that can't be opened.
JNIEXPORT jlong JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_openFile(
    JNIEnv* env, jclass, jbyteArray path)
{
  return reinterpret_cast<jlong>(Open(Text(env, path).c_str()));
}

JNIEXPORT jlong JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_fileSize(
    JNIEnv*, jclass, jlong file)
{
  return static_cast<jlong>(reinterpret_cast<RomM::OpenFile*>(file)->Size());
}

JNIEXPORT jint JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_readFile(
    JNIEnv* env, jclass, jlong file, jlong offset, jbyteArray into, jint count)
{
  std::vector<std::uint8_t> bytes(static_cast<std::size_t>(count));
  const std::int64_t read =
      Read(reinterpret_cast<RomM::OpenFile*>(file), offset, bytes.data(), bytes.size());
  if (read > 0)
    env->SetByteArrayRegion(into, 0, static_cast<jsize>(read), reinterpret_cast<jbyte*>(bytes.data()));
  return static_cast<jint>(read);
}

JNIEXPORT void JNICALL Java_io_github_theprismsystem_retroarchromm_RommNative_closeFile(
    JNIEnv*, jclass, jlong file)
{
  Close(reinterpret_cast<RomM::OpenFile*>(file));
}

// Ends the reads that wait for a server that is gone, so that RetroArch can go on.
JNIEXPORT void JNICALL
Java_io_github_theprismsystem_retroarchromm_RommNative_stopReading(JNIEnv*, jclass)
{
  RomM::QuitGame();
}

}  // extern "C"
