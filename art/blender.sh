#!/usr/bin/env bash
# Run an art script in Blender and fail when it fails: art/blender.sh art/props/demo.py [args]
set -euo pipefail
script=$1; shift
exec "${BLENDER:-C:/dev/tools/blender-5.3.1-windows-x64/blender.exe}" -b --factory-startup --python-exit-code 1 \
  -P "$script" -- "$@"
