#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
MC_VERSION="${1:-1.21.4}"
INSTANCE_NAME="${2:-$MC_VERSION}"
MOD_VERSION="$(awk -F= '/^mod_version=/{print $2}' "$SCRIPT_DIR/gradle.properties" | tr -d '[:space:]')"
ARCHIVES_BASE="$(awk -F= '/^archives_base_name=/{print $2}' "$SCRIPT_DIR/gradle.properties" | tr -d '[:space:]')"

JAR_NAME="${ARCHIVES_BASE}-${MOD_VERSION}+mc${MC_VERSION}.jar"
JAR_PATH="$SCRIPT_DIR/dist/${JAR_NAME}"
REMOTE_DIR="/sdcard/Android/data/com.qcxr.qcxr/files/instances/${INSTANCE_NAME}/mods"

if [[ ! -f "$JAR_PATH" ]]; then
  echo "Artifact not found in dist/: $JAR_PATH"
  echo "Building Minecraft ${MC_VERSION} first..."
  "$SCRIPT_DIR/build-all.sh" "$MC_VERSION"
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "ERROR: 'adb' not found in PATH. Install Android Platform Tools to deploy via USB/Wi-Fi." >&2
  exit 1
fi

echo "=== Deploying LibreHaptics for Minecraft (${MC_VERSION}) to QuestCraft ==="
echo "Local JAR     : $JAR_PATH"
echo "QuestCraft dir: $REMOTE_DIR"

adb get-state >/dev/null
adb shell "mkdir -p \"$REMOTE_DIR\""
adb shell "rm -f \"$REMOTE_DIR\"/librehaptics-minecraft-*.jar \"$REMOTE_DIR\"/librehaptics-questcraft-*.jar"
adb push "$JAR_PATH" "$REMOTE_DIR/$JAR_NAME"

echo ""
echo "Installed mods matching librehaptics:"
adb shell "ls -lh \"$REMOTE_DIR\"/librehaptics-*.jar"
echo "=== DEPLOY COMPLETE ==="
