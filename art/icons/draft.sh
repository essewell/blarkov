#!/usr/bin/env bash
# Quick draft of icons into art-build/icons plus a contact sheet: bash art/icons/draft.sh [item id ...]
set -euo pipefail
cd "$(dirname "$0")/../.."
PY=C:/dev/active/blarkov-turbocharge/.venv/Scripts/python.exe
ICON_SAMPLES=${ICON_SAMPLES:-24} ICON_OUT=$PWD/art-build/icons bash art/blender.sh art/icons/build.py "$@" 2>&1 | grep -E "Traceback|Error|rror:|icon " || true
cd art-build/icons
if [ $# -eq 0 ]; then set -- $(ls *.png | sed 's/\.png//'); fi
$PY ../../art/icons/sheet.py ../sheet.png $(for n in "$@"; do echo $n.png; done)
