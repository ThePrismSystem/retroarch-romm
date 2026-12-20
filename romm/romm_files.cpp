#include "romm_files.h"

#include <algorithm>
#include <charconv>

namespace Romm
{
namespace
{
constexpr std::string_view PREFIX = "romm://";

std::string Lower(std::string_view text)
{
  std::string out(text);
  for (char& c : out)
  {
    if (c >= 'A' && c <= 'Z')
      c = static_cast<char>(c - 'A' + 'a');
  }
  return out;
}

// The name as it stands in a path.
std::string NameInPath(const File& file)
{
  std::string name = file.name;
  std::replace(name.begin(), name.end(), '/', '_');
  return name;
}

struct Parts
{
  std::uint64_t id;
  std::string_view name;
};

std::optional<Parts> Split(std::string_view path)
{
  if (path.substr(0, PREFIX.size()) != PREFIX)
    return std::nullopt;
  path.remove_prefix(PREFIX.size());
  const std::size_t slash = path.find('/');
  if (slash == 0 || slash == std::string_view::npos)
    return std::nullopt;
  Parts parts{0, path.substr(path.rfind('/') + 1)};
  const char* const end = path.data() + slash;
  const auto [stop, error] = std::from_chars(path.data(), end, parts.id);
  if (error != std::errc{} || stop != end)
    return std::nullopt;
  return parts;
}
}  // namespace

std::string PathOf(const File& file)
{
  return std::string(PREFIX) + std::to_string(file.id) + "/" + NameInPath(file);
}

void Files::Set(std::vector<File> files)
{
  std::sort(files.begin(), files.end(), [](const File& a, const File& b) { return a.id < b.id; });
  std::lock_guard lock(m_mutex);
  m_files = std::move(files);
  m_by_name.clear();
  m_by_rom.clear();
  for (const File& file : m_files)
  {
    m_by_name[Lower(NameInPath(file))].push_back(&file);
    m_by_rom[file.rom].push_back(&file);
  }
}

const File* Files::Find(std::uint64_t id) const
{
  const auto it = std::lower_bound(m_files.begin(), m_files.end(), id,
                                   [](const File& file, std::uint64_t key) { return file.id < key; });
  return it != m_files.end() && it->id == id ? &*it : nullptr;
}

std::optional<std::string> Files::Resolve(std::string_view path) const
{
  const std::optional<Parts> parts = Split(path);
  if (!parts)
    return std::nullopt;

  std::lock_guard lock(m_mutex);
  const File* const own = Find(parts->id);
  if (!own)
    return std::nullopt;
  if (NameInPath(*own) == parts->name)
    return PathOf(*own);

  const auto named = m_by_name.find(Lower(parts->name));
  if (named == m_by_name.end())
    return std::nullopt;
  for (const File* const file : named->second)
  {
    if (file->rom == own->rom)
      return PathOf(*file);
  }
  for (const File* const file : named->second)
  {
    if (file->platform == own->platform)
      return PathOf(*file);
  }
  return std::nullopt;
}

std::vector<std::string> Files::OfSameRom(std::string_view path) const
{
  const std::optional<Parts> parts = Split(path);
  if (!parts)
    return {};
  std::lock_guard lock(m_mutex);
  const File* const own = Find(parts->id);
  if (!own)
    return {};
  std::vector<std::string> paths;
  for (const File* const file : m_by_rom.at(own->rom))
    paths.push_back(PathOf(*file));
  return paths;
}

std::string Files::Platform(std::string_view path) const
{
  const std::optional<Parts> parts = Split(path);
  if (!parts)
    return {};
  std::lock_guard lock(m_mutex);
  const File* const own = Find(parts->id);
  return own ? own->platform : std::string();
}
}  // namespace Romm
