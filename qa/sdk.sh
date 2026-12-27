#!/usr/bin/env bash
set -euo pipefail
SDK="$HOME/qa-android-sdk"
mkdir -p "$SDK"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
pkg() {
  local url=$1 checksum=$2 dest=$3 check=$4
  [[ -f "$check" ]] && return 0
  curl -fL --retry 2 --max-time 240 "$url" -o "$tmp/pkg.zip"
  echo "$checksum  $tmp/pkg.zip" | sha256sum -c -
  mkdir -p "$dest"
  unzip -q -o "$tmp/pkg.zip" -d "$dest"
  rm "$tmp/pkg.zip"
  test -f "$check"
}
pkg https://dl.google.com/android/repository/platform-tools_r37.0.3-linux.zip 214548146cadb2ca3508143d8a1d4be4c59de5bb837253e3ede89ed74cf450d1 "$SDK" "$SDK/platform-tools/adb"
pkg https://dl.google.com/android/repository/emulator-linux_x64-16970787.zip a4405349d8a9c52136ab7861e5331dc40e85574bd91cb8889a298a2ff4c52e26 "$SDK" "$SDK/emulator/emulator"
pkg https://dl.google.com/android/repository/sys-img/google_apis/x86_64-30_r16.zip daae27654be74ae83a484daea4db2c0c77b4f4ad661a645bd5f36d96ce03e4d5 "$SDK/system-images/android-30/google_apis" "$SDK/system-images/android-30/google_apis/x86_64/system.img"
printf 'ANDROID_HOME=%s\nANDROID_SDK_ROOT=%s\n' "$SDK" "$SDK" >> "$GITHUB_ENV"
printf '%s\n%s\n' "$SDK/emulator" "$SDK/platform-tools" >> "$GITHUB_PATH"
