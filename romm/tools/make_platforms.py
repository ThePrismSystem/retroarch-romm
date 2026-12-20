#!/usr/bin/env python3
"""Writes the app's table of platforms from platforms.txt and RetroArch's core info files.

Usage: make_platforms.py <folder with *_libretro.info> <output file>
Each line of the output: system, platform names, cores, file extensions, separated by tabs.
"""
import pathlib
import re
import sys

ARCHIVES = ["zip", "7z"]


def extensions(info: pathlib.Path) -> list[str]:
    match = re.search(r'^supported_extensions *= *"(.*)"', info.read_text(errors="replace"), re.M)
    return match.group(1).lower().split("|") if match else []


def main() -> None:
    infos, output = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2])
    lines, seen = [], {}
    source = pathlib.Path(__file__).with_name("platforms.txt").read_text()
    for line in source.splitlines():
        if not line.strip() or line.startswith("#"):
            continue
        system, names, cores = (part.strip() for part in line.split("|"))
        for name in names.split():
            if name in seen:
                sys.exit(f"{name} is both {seen[name]} and {system}")
            seen[name] = system
        known: dict[str, None] = {}
        for core in cores.split():
            info = infos / f"{core.rstrip('!')}_libretro.info"
            if not info.exists():
                sys.exit(f"{system}: no info file for {core}")
            known.update(dict.fromkeys(e for e in extensions(info) if e))
        known.update(dict.fromkeys(ARCHIVES))
        lines.append("\t".join([system, names, cores, " ".join(known)]))
    output.write_text("\n".join(lines) + "\n")
    print(f"{len(lines)} systems, {len(seen)} platform names")


if __name__ == "__main__":
    main()
