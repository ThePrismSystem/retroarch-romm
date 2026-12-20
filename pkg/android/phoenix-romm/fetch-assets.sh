#!/usr/bin/env bash
# Takes the assets (menu graphics, core information, controller profiles, ...) out of the official
# RetroArch APK of the version this is built from, so that both apps start with the same ones.
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
version="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$here/../phoenix/AndroidManifest.xml")"
[[ -n "$version" ]] || { echo "No version in phoenix/AndroidManifest.xml" >&2; exit 1; }
if [[ "$(cat "$here/assets/.version" 2>/dev/null)" == "$version" ]]; then
  echo "Assets of RetroArch $version are there already"
  exit 0
fi

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
url="https://buildbot.libretro.com/stable/$version/android/RetroArch_aarch64.apk"
curl -fL --retry 3 -sS -o "$work/retroarch.apk" "$url"
unzip -q "$work/retroarch.apk" 'assets/*' -d "$work"
rm -rf "$here/assets"
mv "$work/assets" "$here/assets"
echo "$version" > "$here/assets/.version"
echo "Assets of RetroArch $version: $(du -sh "$here/assets" | cut -f1)"
