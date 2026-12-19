#!/usr/bin/env bash
# Contour lines from the elevation data made by 02_terrain.sh.
# Runs in WSL (Ubuntu): needs GDAL (gdal-bin, python3-gdal) and tippecanoe.
#   sudo apt install gdal-bin tippecanoe
#
# Steps: terrain tiles (terrarium WebP) -> one elevation raster -> gdal_contour
#        -> tippecanoe -> contours.pmtiles (layer "contours", attributes ele and major).
#
# Usage:
#   ./03_contours.sh          -> output/contours.pmtiles       (from output/terrain.pmtiles, cut to regions/all.geojson)
#   ./03_contours.sh --test   -> output/contours-test.pmtiles  (from output/terrain-test.pmtiles)
set -euo pipefail
cd "$(dirname "$0")"

source ./common.sh

if [[ "${1:-}" == "--test" ]]; then
  BBOX="$(cfg hills_test_bbox)"; SUFFIX="-test"
  IFS=, read -r w s e n <<< "$BBOX"
  CLIP=(-clipdst "$w" "$s" "$e" "$n")
else
  BBOX="$(cfg bbox)"; SUFFIX=""; CLIP=(-clipdst regions/all.geojson)
fi
INTERVAL="$(cfg contour_interval)"
MAJOR="$(cfg contour_major)"
OUT_DIR="$(cfg output_dir)"
TERRAIN="$OUT_DIR/terrain$SUFFIX.pmtiles"
OUT="$OUT_DIR/contours$SUFFIX.pmtiles"
WORK="$OUT_DIR/contours$SUFFIX.work"

[[ -f "$TERRAIN" ]] || { echo "$TERRAIN not found: run ./02_terrain.sh${SUFFIX:+ --test} first" >&2; exit 1; }
for tool in gdal_translate gdalbuildvrt gdal_calc gdal_contour ogr2ogr tippecanoe python3; do
  command -v "$tool" >/dev/null || { echo "$tool not found. Install: sudo apt install gdal-bin tippecanoe" >&2; exit 1; }
done
PMTILES="$(find_pmtiles)"

ZOOM="$("$PMTILES" show "$TERRAIN" | sed -nE 's/^max zoom: ([0-9]+).*/\1/p')"
[[ -n "$ZOOM" ]] || { echo "Could not read max zoom from $TERRAIN" >&2; exit 1; }
echo "Terrain : $TERRAIN (zoom $ZOOM)"
echo "Bbox    : $BBOX"
echo "Interval: $INTERVAL m, major every $MAJOR m"
echo "Output  : $OUT"

trap 'rm -rf "$WORK" "$OUT.tmp.pmtiles"' EXIT
rm -rf "$WORK"; mkdir -p "$WORK/tiles"

# 1. Every tile of the bbox -> a georeferenced GeoTIFF (EPSG:3857, RGB terrarium).
python3 - "$BBOX" "$ZOOM" > "$WORK/tiles.txt" <<'PY'
import math, sys
w, s, e, n = map(float, sys.argv[1].split(",")); z = int(sys.argv[2]); N = 2 ** z
def tile(lon, lat):
    r = math.radians(lat)
    return int((lon + 180) / 360 * N), int((1 - math.log(math.tan(r) + 1 / math.cos(r)) / math.pi) / 2 * N)
x0, y0 = tile(w, n); x1, y1 = tile(e, s)
size = 2 * 20037508.342789244 / N
for x in range(x0, x1 + 1):
    for y in range(y0, y1 + 1):
        ulx = -20037508.342789244 + x * size; uly = 20037508.342789244 - y * size
        print(z, x, y, f"{ulx:.4f}", f"{uly:.4f}", f"{ulx + size:.4f}", f"{uly - size:.4f}")
PY
COUNT="$(wc -l < "$WORK/tiles.txt")"; i=0
while read -r z x y ulx uly lrx lry; do
  i=$((i + 1)); printf "\rTiles %d/%d" "$i" "$COUNT"
  webp="$WORK/tiles/$z-$x-$y.webp"
  "$PMTILES" tile "$TERRAIN" "$z" "$x" "$y" > "$webp" 2>/dev/null < /dev/null || true
  if [[ -s "$webp" ]]; then
    gdal_translate -q -of GTiff -a_srs EPSG:3857 -a_ullr "$ulx" "$uly" "$lrx" "$lry" "$webp" "${webp%.webp}.tif" < /dev/null
  fi
  rm -f "$webp"
done < "$WORK/tiles.txt"
echo

shopt -s nullglob
TIFS=("$WORK"/tiles/*.tif)
shopt -u nullglob
(( ${#TIFS[@]} > 0 )) || { echo "No elevation tiles extracted from $TERRAIN for bbox $BBOX" >&2; exit 1; }

# 2. One elevation raster in metres: R * 256 + G + B / 256 - 32768.
gdalbuildvrt -q "$WORK/rgb.vrt" "${TIFS[@]}"
gdal_calc --quiet -A "$WORK/rgb.vrt" --A_band=1 -B "$WORK/rgb.vrt" --B_band=2 -C "$WORK/rgb.vrt" --C_band=3 \
  --calc="A*256.0+B+C/256.0-32768.0" --type=Float32 --co=COMPRESS=DEFLATE --co=TILED=YES --co=BIGTIFF=YES \
  --outfile="$WORK/elevation.tif"

# 3. Contour lines, reprojected to WGS84 and cut to the bbox; "major" marks every $MAJOR m.
gdal_contour -q -i "$INTERVAL" -a ele -nln contours -f FlatGeobuf "$WORK/elevation.tif" "$WORK/contours-3857.fgb"
ogr2ogr -f GeoJSONSeq -t_srs EPSG:4326 "${CLIP[@]}" -dialect SQLite \
  -sql "SELECT GEOMETRY, CAST(ROUND(ele) AS INTEGER) AS ele, CASE WHEN CAST(ROUND(ele) AS INTEGER) % $MAJOR = 0 THEN 1 ELSE 0 END AS major FROM contours WHERE ele > 0" \
  "$WORK/contours.geojsonl" "$WORK/contours-3857.fgb"

# 4. Vector tiles. Zoom 11-14 (the app shows them from zoom 12 and zooms further in itself).
tippecanoe -q -f -o "$OUT.tmp.pmtiles" -n contours -l contours -Z 11 -z 14 \
  --attribution='<a href="https://mapterhorn.com/attribution">© Mapterhorn</a>' \
  --simplification=4 --no-tile-size-limit --no-feature-limit \
  "$WORK/contours.geojsonl"
mv -f "$OUT.tmp.pmtiles" "$OUT"

"$PMTILES" show "$OUT" | head -n 12
ls -lh "$OUT"
