// Finds the file that a game means by a name next to its own: the discs of an .m3u, the tracks of a
// .cue, the parent and BIOS sets of an arcade game. On RomM these are files with ids of their own.

#pragma once

#include <cstdint>
#include <mutex>
#include <optional>
#include <string>
#include <string_view>
#include <unordered_map>
#include <vector>

namespace Romm
{
struct File
{
  std::uint64_t id = 0;
  std::uint64_t rom = 0;
  std::string platform;  // the folder of the library, such as "psx"
  std::string name;
};

class Files
{
public:
  void Set(std::vector<File> files);

  // "romm://<id>/<name>" for the file `path` means: the one with its id if the name is its own,
  // else the one with that name in the same ROM, else in another ROM of the same platform.
  std::optional<std::string> Resolve(std::string_view path) const;

  // The files of the ROM that `path` belongs to, as paths.
  std::vector<std::string> OfSameRom(std::string_view path) const;

  std::string Platform(std::string_view path) const;

private:
  const File* Find(std::uint64_t id) const;

  mutable std::mutex m_mutex;
  std::vector<File> m_files;  // ordered by id
  // By name in lower case: an .m3u written on Windows needn't match the case of the files.
  std::unordered_map<std::string, std::vector<const File*>> m_by_name;
  std::unordered_map<std::uint64_t, std::vector<const File*>> m_by_rom;
};

std::string PathOf(const File& file);
}  // namespace Romm
