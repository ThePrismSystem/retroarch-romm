#include "../romm_files.h"

#include <iostream>

static int s_failures = 0;

#define CHECK_EQ(actual, expected)                                                                 \
  do                                                                                               \
  {                                                                                                \
    const auto a = (actual);                                                                       \
    const decltype(a) e = (expected);                                                              \
    if (!(a == e))                                                                                 \
    {                                                                                              \
      std::cerr << __FILE__ << ":" << __LINE__ << ": " << #actual << " isn't " << #expected        \
                << "\n";                                                                           \
      ++s_failures;                                                                                \
    }                                                                                              \
  } while (0)

using Path = std::optional<std::string>;

int main()
{
  Romm::Files files;
  CHECK_EQ(files.Resolve("romm://1/Game.chd"), Path());

  files.Set({
      {30, 3, "psx", "Other.chd"},
      {10, 1, "psx", "Game.m3u"},
      {11, 1, "psx", "Game (Disc 1).chd"},
      {12, 1, "psx", "Game (Disc 2).chd"},
      {20, 2, "psx", "Game (Disc 2).chd"},  // another version's disc with the same name
      {40, 4, "arcade", "mslug.zip"},
      {41, 5, "arcade", "neogeo.zip"},
      {42, 6, "neogeo", "neogeo.zip"},
      {50, 7, "psx", "A/B.chd"},
  });

  // A file's own name, and one that isn't anywhere.
  CHECK_EQ(files.Resolve("romm://30/Other.chd"), Path("romm://30/Other.chd"));
  CHECK_EQ(files.Resolve("romm://30/Missing.chd"), Path());
  CHECK_EQ(files.Resolve("romm://99/Other.chd"), Path());
  CHECK_EQ(files.Resolve("romm://x/Other.chd"), Path());
  CHECK_EQ(files.Resolve("/sdcard/Other.chd"), Path());

  // The discs of the same ROM come before those of another one.
  CHECK_EQ(files.Resolve("romm://10/Game (Disc 1).chd"), Path("romm://11/Game (Disc 1).chd"));
  CHECK_EQ(files.Resolve("romm://10/Game (Disc 2).chd"), Path("romm://12/Game (Disc 2).chd"));
  CHECK_EQ(files.Resolve("romm://20/Game (Disc 2).chd"), Path("romm://20/Game (Disc 2).chd"));
  CHECK_EQ(files.Resolve("romm://10/game (disc 1).CHD"), Path("romm://11/Game (Disc 1).chd"));
  CHECK_EQ(files.Resolve("romm://10/./Game (Disc 1).chd"), Path("romm://11/Game (Disc 1).chd"));

  // A BIOS set is a ROM of its own, on the game's platform.
  CHECK_EQ(files.Resolve("romm://40/neogeo.zip"), Path("romm://41/neogeo.zip"));
  CHECK_EQ(files.Resolve("romm://30/neogeo.zip"), Path());

  // A slash in a name would end the path's file name.
  CHECK_EQ(files.Resolve("romm://50/A_B.chd"), Path("romm://50/A_B.chd"));

  CHECK_EQ(files.OfSameRom("romm://11/Game (Disc 1).chd"),
           (std::vector<std::string>{"romm://10/Game.m3u", "romm://11/Game (Disc 1).chd",
                                     "romm://12/Game (Disc 2).chd"}));
  CHECK_EQ(files.OfSameRom("romm://99/x").size(), std::size_t{0});
  CHECK_EQ(files.Platform("romm://11/Game (Disc 1).chd"), std::string("psx"));
  CHECK_EQ(files.Platform("romm://99/x"), std::string());

  // A new list replaces the old one.
  files.Set({{30, 3, "psx", "Renamed.chd"}});
  CHECK_EQ(files.Resolve("romm://30/Other.chd"), Path());
  CHECK_EQ(files.Resolve("romm://30/Renamed.chd"), Path("romm://30/Renamed.chd"));

  if (s_failures)
    return 1;
  std::cout << "romm_files_test: passed\n";
  return 0;
}
