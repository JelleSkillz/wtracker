#!/usr/bin/env bash
# Cut one country (or a small test area) out of the Protomaps daily world build,
# along the outline in regions/<code>.geojson (made by 00_regions.sh).
# Only the needed part is downloaded (HTTP range requests).
#
# Usage:
#   ./01_basemap.sh be       -> output/basemap-be.pmtiles    (Belgium; also nl, lu)
#   ./01_basemap.sh --test   -> output/basemap-test.pmtiles  (test_bbox from config.yaml)
#
# Needs the pmtiles CLI: in PATH, or in data-pipeline/tools/ (pmtiles or pmtiles.exe).
set -euo pipefail
cd "$(dirname "$0")"

source ./common.sh

REGION="${1:-be}"
if [[ "$REGION" == "--test" ]]; then
  AREA="--bbox=$(cfg test_bbox)"; OUT_NAME="basemap-test.pmtiles"
else
  [[ -f "regions/$REGION.geojson" ]] || { echo "Unknown region '$REGION' (see regions/)" >&2; exit 1; }
  AREA="--region=regions/$REGION.geojson"; OUT_NAME="basemap-$REGION.pmtiles"
fi
BUILD="$(cfg build)"
MAXZOOM="$(cfg maxzoom)"
OUT_DIR="$(cfg output_dir)"
PMTILES="$(find_pmtiles)"

# Resolve "latest" to the newest daily build.
if [[ "$BUILD" == "latest" ]]; then
  BUILD="$(curl -fsS https://build-metadata.protomaps.dev/builds.json \
    | grep -oE '"key":"[0-9]{8}\.pmtiles"' | tail -n1 | grep -oE '[0-9]{8}' || true)"
  [[ -n "$BUILD" ]] || { echo "Could not resolve latest Protomaps build from builds.json" >&2; exit 1; }
fi
SOURCE="https://build.protomaps.com/${BUILD}.pmtiles"

mkdir -p "$OUT_DIR"
TMP="$OUT_DIR/$OUT_NAME.tmp"
trap 'rm -f "$TMP"' EXIT
rm -f "$TMP"

echo "Source : $SOURCE"
echo "Area   : $AREA"
echo "Maxzoom: $MAXZOOM"
echo "Output : $OUT_DIR/$OUT_NAME"

"$PMTILES" extract "$SOURCE" "$TMP" "$AREA" --maxzoom="$MAXZOOM"
mv -f "$TMP" "$OUT_DIR/$OUT_NAME"

"$PMTILES" show "$OUT_DIR/$OUT_NAME" | head -n 20
ls -lh "$OUT_DIR/$OUT_NAME"
