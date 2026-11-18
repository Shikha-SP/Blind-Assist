#!/usr/bin/env bash
# Pushes the on-device model weights into the app's private filesDir.
#
# The weights are deliberately NOT in the APK (297 MB LLM + 63 MB voice), so a
# fresh install — or anything that uninstalls the app, such as
# `gradlew connectedAndroidTest` — leaves the app with no model and no voice.
# Re-run this after any uninstall.
#
# Usage: scripts/push-models.sh [MODEL_SRC_DIR]   (default: ~/NetraModels)
#
# VOICE picks the Piper voice (default en_US-lessac-medium). The app uses the
# best-quality voice it finds under files/piper/, so pushing a -medium voice
# next to an old -low one upgrades it; SKIP_LLM=1 pushes only the voice.
#   VOICE=en_US-amy-low scripts/push-models.sh
set -euo pipefail

# Git Bash / MSYS rewrites any argument that looks like a Unix path into a
# Windows path, which turns /data/local/tmp into C:/Program Files/Git/data/...
export MSYS_NO_PATHCONV=1
export MSYS2_ARG_CONV_EXCL="*"

PKG=io.github.shikhasp.netra
ADB="${ADB:-${LOCALAPPDATA:-$HOME}/Android/Sdk/platform-tools/adb.exe}"
command -v "$ADB" >/dev/null 2>&1 || ADB=adb

SRC="${1:-$HOME/NetraModels}"
# adb.exe is a Windows program and path conversion is switched off above, so a
# Git Bash path like /c/Users/... must be turned into C:/Users/... first.
if command -v cygpath >/dev/null 2>&1; then SRC="$(cygpath -m "$SRC")"; fi
LLM="$SRC/functiongemma.litertlm"
VOICE_NAME="${VOICE:-en_US-lessac-medium}"
VOICE="$SRC/piper_x/vits-piper-$VOICE_NAME"

[ -n "${SKIP_LLM:-}" ] || [ -f "$LLM" ] || { echo "missing LLM bundle: $LLM" >&2; exit 1; }
[ -d "$VOICE" ] || { echo "missing Piper voice dir: $VOICE" >&2
  echo "download: https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/vits-piper-$VOICE_NAME.tar.bz2" >&2; exit 1; }
# `pm path` only looks at the main user. `pm list packages` walks every user
# and fails on Samsung phones with a Secure Folder ("Shell does not have
# permission to access user 150").
[[ "$("$ADB" shell pm path "$PKG" 2>/dev/null)" == package:* ]] || {
  echo "$PKG is not installed — install the app first" >&2; exit 1; }

stage() {  # stage <local> <relative-dest-under-filesDir>
  local src="$1" dest="$2"
  echo "  -> $dest"
  "$ADB" push -q "$src" "/data/local/tmp/netra_stage" >/dev/null
  "$ADB" shell run-as "$PKG" mkdir -p "files/$(dirname "$dest")"
  "$ADB" shell "run-as $PKG sh -c 'cat > files/$dest' < /data/local/tmp/netra_stage"
  "$ADB" shell rm -f /data/local/tmp/netra_stage
}

if [ -z "${SKIP_LLM:-}" ]; then
  echo "Pushing FunctionGemma LLM (297 MB, takes a minute)..."
  stage "$LLM" "models/model.litertlm"
fi

echo "Pushing Piper voice $VOICE_NAME..."
stage "$VOICE/$VOICE_NAME.onnx" "piper/$VOICE_NAME/$VOICE_NAME.onnx"
stage "$VOICE/tokens.txt"       "piper/$VOICE_NAME/tokens.txt"

echo "Pushing espeak-ng-data (many small files, slowest step)..."
"$ADB" push -q "$VOICE/espeak-ng-data" /data/local/tmp/netra_espeak >/dev/null
# The tar pipe must stay inside a single `adb shell`: piping between two adb
# invocations routes the stream through the host, which truncates it.
"$ADB" shell "run-as $PKG mkdir -p files/piper/$VOICE_NAME/espeak-ng-data; tar cf - -C /data/local/tmp/netra_espeak . | run-as $PKG sh -c 'cd files/piper/$VOICE_NAME/espeak-ng-data && tar xf -'"
"$ADB" shell rm -rf /data/local/tmp/netra_espeak

echo "Done. Verifying:"
[ -n "${SKIP_LLM:-}" ] || "$ADB" shell run-as "$PKG" ls -l files/models
"$ADB" shell run-as "$PKG" ls -l "files/piper/$VOICE_NAME"
