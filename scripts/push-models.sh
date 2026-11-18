#!/usr/bin/env bash
# Pushes the FunctionGemma model into the app's private filesDir.
#
# The model is deliberately NOT in the APK (about 300 MB), so a fresh install —
# or anything that uninstalls the app, such as `gradlew connectedAndroidTest` —
# leaves the app without it. Netra still works then, with rule-based command
# understanding only. Re-run this after any uninstall.
#
# Usage: scripts/push-models.sh [MODEL_SRC_DIR]   (default: ~/NetraModels)
# Expects MODEL_SRC_DIR/functiongemma.litertlm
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

[ -f "$LLM" ] || { echo "missing model: $LLM" >&2; exit 1; }

# `pm path` only looks at the main user. `pm list packages` walks every user
# and fails on Samsung phones with a Secure Folder ("Shell does not have
# permission to access user 150").
[[ "$("$ADB" shell pm path "$PKG" 2>/dev/null)" == package:* ]] || {
  echo "$PKG is not installed — install the app first" >&2; exit 1; }

echo "Pushing FunctionGemma (about 300 MB, takes a minute)..."
"$ADB" push -q "$LLM" /data/local/tmp/netra_stage >/dev/null
"$ADB" shell run-as "$PKG" mkdir -p files/models
"$ADB" shell "run-as $PKG sh -c 'cat > files/models/model.litertlm' < /data/local/tmp/netra_stage"
"$ADB" shell rm -f /data/local/tmp/netra_stage

# Voice files pushed by older versions of this script are no longer used.
"$ADB" shell run-as "$PKG" rm -rf files/piper

echo "Done. Verifying:"
"$ADB" shell run-as "$PKG" ls -l files/models
