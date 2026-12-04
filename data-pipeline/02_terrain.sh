#!/usr/bin/env bash
# Cut Belgium, the Netherlands and Luxembourg (regions/all.geojson) or a small test area
# out of the Mapterhorn world elevation data. One file for all countries: no seams.
# The tiles are terrarium-encoded WebP images: the app uses them for the relief
# shading (hillshade) and to look up the height of a point.
# Only the needed part is downloaded (HTTP range requests).
#
# Usage:
#   ./02_terrain.sh          -> output/terrain.pmtiles       (regions/all.geojson)
#   ./02_terrain.sh --test   -> output/terrain-test.pmtiles  (hills_test_bbox: Durbuy)
#   ./02_terrain.sh fr       -> output/terrain-fr.pmtiles    (regions/fr.geojson)
#
# Needs the pmtiles CLI: in PATH, or in data-pipeline/tools/ (pmtiles or pmtiles.exe).
set -euo pipefail
cd "$(dirname "$0")"

# Read a simple "key: value" from config.yaml (first match, quotes stripped).
cfg() {
  grep -E "^[[:space:]]*$1:" config.yaml | head -n1 | sed -E "s/^[^:]*:[[:space:]]*//; s/[[:space:]]+#.*$//; s/\"//g"
}

if [[ "${1:-}" == "--test" ]]; then
  AREA="--bbox=$(cfg hills_test_bbox)"; OUT_NAME="terrain-test.pmtiles"
elif [[ -n "${1:-}" ]]; then
  # One country from regions/ (e.g. "fr"): output/terrain-fr.pmtiles
  [[ -f "regions/$1.geojson" ]] || { echo "Unknown region '$1' (see regions/)" >&2; exit 1; }
  AREA="--region=regions/$1.geojson"; OUT_NAME="terrain-$1.pmtiles"
else
  AREA="--region=regions/all.geojson"; OUT_NAME="terrain.pmtiles"
fi
SOURCE="$(cfg terrain_source)"
MAXZOOM="$(cfg terrain_maxzoom)"
OUT_DIR="$(cfg output_dir)"

# Find the pmtiles tool.
if [[ -x tools/pmtiles.exe ]]; then PMTILES=tools/pmtiles.exe
elif [[ -x tools/pmtiles ]]; then PMTILES=tools/pmtiles
elif command -v pmtiles >/dev/null; then PMTILES=pmtiles
else
  echo "pmtiles not found. Download it from https://github.com/protomaps/go-pmtiles/releases into data-pipeline/tools/" >&2
  exit 1
fi

mkdir -p "$OUT_DIR"
TMP="$OUT_DIR/$OUT_NAME.tmp"
rm -f "$TMP"

echo "Source : $SOURCE"
echo "Area   : $AREA"
echo "Maxzoom: $MAXZOOM"
echo "Output : $OUT_DIR/$OUT_NAME"

"$PMTILES" extract "$SOURCE" "$TMP" "$AREA" --maxzoom="$MAXZOOM"
mv -f "$TMP" "$OUT_DIR/$OUT_NAME"

"$PMTILES" show "$OUT_DIR/$OUT_NAME" | head -n 20
ls -lh "$OUT_DIR/$OUT_NAME"
