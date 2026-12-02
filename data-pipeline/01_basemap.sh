#!/usr/bin/env bash
# Cut Belgium (or a small test area) out of the Protomaps daily world build.
# Only the needed part is downloaded (HTTP range requests).
#
# Usage:
#   ./01_basemap.sh          -> output/basemap.pmtiles       (bbox from config.yaml)
#   ./01_basemap.sh --test   -> output/basemap-test.pmtiles  (test_bbox from config.yaml)
#
# Needs the pmtiles CLI: in PATH, or in data-pipeline/tools/ (pmtiles or pmtiles.exe).
set -euo pipefail
cd "$(dirname "$0")"

# Read a simple "key: value" from config.yaml (first match, quotes stripped).
cfg() {
  grep -E "^[[:space:]]*$1:" config.yaml | head -n1 | sed -E "s/^[^:]*:[[:space:]]*//; s/[[:space:]]+#.*$//; s/\"//g"
}

if [[ "${1:-}" == "--test" ]]; then
  BBOX="$(cfg test_bbox)"; OUT_NAME="basemap-test.pmtiles"
else
  BBOX="$(cfg bbox)"; OUT_NAME="basemap.pmtiles"
fi
BUILD="$(cfg build)"
MAXZOOM="$(cfg maxzoom)"
OUT_DIR="$(cfg output_dir)"

# Find the pmtiles tool.
if [[ -x tools/pmtiles.exe ]]; then PMTILES=tools/pmtiles.exe
elif [[ -x tools/pmtiles ]]; then PMTILES=tools/pmtiles
elif command -v pmtiles >/dev/null; then PMTILES=pmtiles
else
  echo "pmtiles not found. Download it from https://github.com/protomaps/go-pmtiles/releases into data-pipeline/tools/" >&2
  exit 1
fi

# Resolve "latest" to the newest daily build.
if [[ "$BUILD" == "latest" ]]; then
  BUILD="$(curl -fsS https://build-metadata.protomaps.dev/builds.json \
    | grep -oE '"key":"[0-9]{8}\.pmtiles"' | tail -n1 | grep -oE '[0-9]{8}')"
fi
SOURCE="https://build.protomaps.com/${BUILD}.pmtiles"

mkdir -p "$OUT_DIR"
TMP="$OUT_DIR/$OUT_NAME.tmp"
rm -f "$TMP"

echo "Source : $SOURCE"
echo "Bbox   : $BBOX"
echo "Maxzoom: $MAXZOOM"
echo "Output : $OUT_DIR/$OUT_NAME"

"$PMTILES" extract "$SOURCE" "$TMP" --bbox="$BBOX" --maxzoom="$MAXZOOM"
mv -f "$TMP" "$OUT_DIR/$OUT_NAME"

"$PMTILES" show "$OUT_DIR/$OUT_NAME" | head -n 20
ls -lh "$OUT_DIR/$OUT_NAME"
