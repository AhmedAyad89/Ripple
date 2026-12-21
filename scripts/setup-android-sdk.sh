#!/usr/bin/env bash
# Installs the Android SDK pieces this project builds with. Safe to run again: it skips what is there.
# Needs dl.google.com. Used in cloud sessions, where no SDK is preinstalled.
set -euo pipefail

CMDLINE_TOOLS_ZIP="commandlinetools-linux-17093898_latest.zip"
PACKAGES=("platforms;android-37.2" "build-tools;36.0.0" "platform-tools")

SDK="${ANDROID_HOME:-$HOME/android-sdk}"
SDKMANAGER="$SDK/cmdline-tools/latest/bin/sdkmanager"

if [ ! -x "$SDKMANAGER" ]; then
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL "https://dl.google.com/android/repository/$CMDLINE_TOOLS_ZIP" -o "$tmp/tools.zip"
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$SDK/cmdline-tools"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
fi

# sdkmanager reads the licence answers from stdin; `yes` ends with SIGPIPE, which is expected.
(yes || true) | "$SDKMANAGER" --sdk_root="$SDK" --licenses > /dev/null
"$SDKMANAGER" --sdk_root="$SDK" "${PACKAGES[@]}" > /dev/null

echo "sdk.dir=$SDK" > "$(dirname "$0")/../local.properties"
echo "Android SDK ready in $SDK"
