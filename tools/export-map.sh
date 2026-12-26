#!/usr/bin/env bash
# Regenerates art/map/brackwater.json from the Kotlin map. Run from anywhere; commit the result.
set -euo pipefail
cd "$(dirname "$0")/.."
./gradlew testDebugUnitTest --tests '*MapExportTest*' -Pblarkov.exportMap=true
echo "wrote art/map/brackwater.json"
