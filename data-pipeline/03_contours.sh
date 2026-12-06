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
#   ./03_contours.sh fr       -> output/contours-fr.pmtiles    (from output/terrain-fr.pmtiles, cut to regions/fr.geojson)
set -euo pipefail
cd "$(dirname "$0")"

cfg() {
  grep -E "^[[:space:]]*$1:" config.yaml | head -n1 | sed -E "s/^[^:]*:[[:space:]]*//; s/[[:space:]]+#.*$//; s/\"//g; s/\r//g"
}

if [[ "${1:-}" == "--test" ]]; then
  BBOX="$(cfg hills_test_bbox)"; SUFFIX="-test"; CLIP=(-clipdst ${BBOX//,/ })
elif [[ -n "${1:-}" ]]; then
  # One country from regions/ (e.g. "fr"), like ./02_terrain.sh fr.
  [[ -f "regions/$1.geojson" ]] || { echo "Unknown region '$1' (see regions/)" >&2; exit 1; }
  BBOX="$(ogrinfo -so -al "regions/$1.geojson" | sed -nE 's/^Extent: \(([^,]+), ([^)]+)\) - \(([^,]+), ([^)]+)\)/\1,\2,\3,\4/p' | tr -d ' ')"
  SUFFIX="-$1"; CLIP=(-clipdst "regions/$1.geojson")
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
if command -v pmtiles >/dev/null; then PMTILES=pmtiles
elif [[ -x tools/pmtiles ]]; then PMTILES=tools/pmtiles
elif [[ -f tools/pmtiles.exe ]]; then PMTILES=tools/pmtiles.exe   # Windows tool, works from WSL
else echo "pmtiles not found (data-pipeline/tools/)" >&2; exit 1
fi

ZOOM="$("$PMTILES" show "$TERRAIN" | sed -nE 's/^max zoom: ([0-9]+).*/\1/p')"
echo "Terrain : $TERRAIN (zoom $ZOOM)"
echo "Bbox    : $BBOX"
echo "Interval: $INTERVAL m, major every $MAJOR m"
echo "Output  : $OUT"

# RESUME=1 keeps the tiles of an interrupted run (step 1 takes about an hour for France).
if [[ -z "${RESUME:-}" ]]; then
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
fi

# 2. One elevation raster in metres: R * 256 + G + B / 256 - 32768 (kept by RESUME=1).
if [[ -z "${RESUME:-}" || ! -s "$WORK/elevation.tif" ]]; then
  gdalbuildvrt -q "$WORK/rgb.vrt" "$WORK"/tiles/*.tif
  rm -f "$WORK/elevation.tif"
  gdal_calc --quiet -A "$WORK/rgb.vrt" --A_band=1 -B "$WORK/rgb.vrt" --B_band=2 -C "$WORK/rgb.vrt" --C_band=3 \
    --calc="A*256.0+B+C/256.0-32768.0" --type=Float32 --co=COMPRESS=DEFLATE --co=TILED=YES --co=BIGTIFF=YES \
    --outfile="$WORK/elevation.tif"
fi

# 3. Contour lines, reprojected to WGS84 and cut to the area; "major" marks every $MAJOR m.
#    In blocks of BLOCK px, 4 at a time: one gdal_contour over all of France runs out of memory.
#    Neighbouring blocks share one pixel row, so the lines meet at the seams.
BLOCK=8192
read -r W H < <(gdalinfo "$WORK/elevation.tif" | sed -nE 's/^Size is ([0-9]+), ([0-9]+)/\1 \2/p')
contour_block() {
  local x=$1 y=$2 w=$3 h=$4 b="$WORK/blocks/$1-$2"
  [[ -f "$b.done" ]] && return 0
  gdal_translate -q -of VRT -srcwin "$x" "$y" "$w" "$h" "$WORK/elevation.tif" "$b.vrt"
  rm -f "$b.fgb"
  gdal_contour -q -i "$INTERVAL" -a ele -nln contours -f FlatGeobuf "$b.vrt" "$b.fgb"
  ogr2ogr -f GeoJSONSeq -t_srs EPSG:4326 "${CLIP[@]}" -dialect SQLite \
    -sql "SELECT GEOMETRY, CAST(ROUND(ele) AS INTEGER) AS ele, CASE WHEN CAST(ROUND(ele) AS INTEGER) % $MAJOR = 0 THEN 1 ELSE 0 END AS major FROM contours WHERE ele > 0" \
    "$b.tmp.geojsonl" "$b.fgb"
  mv -f "$b.tmp.geojsonl" "$b.geojsonl"; rm -f "$b.vrt" "$b.fgb"; touch "$b.done"
}
mkdir -p "$WORK/blocks"
n=0; total=$(( ((W + BLOCK - 1) / BLOCK) * ((H + BLOCK - 1) / BLOCK) ))
for ((y = 0; y < H; y += BLOCK)); do
  for ((x = 0; x < W; x += BLOCK)); do
    w=$(( W - x < BLOCK + 1 ? W - x : BLOCK + 1 )); h=$(( H - y < BLOCK + 1 ? H - y : BLOCK + 1 ))
    contour_block "$x" "$y" "$w" "$h" &
    n=$((n + 1)); printf "\rBlocks %d/%d" "$n" "$total"
    if (( n % 4 == 0 )); then wait; fi
  done
done
wait; echo
cat "$WORK"/blocks/*.geojsonl > "$WORK/contours.geojsonl"

# 4. Vector tiles. Zoom 11-14 (the app shows them from zoom 12 and zooms further in itself).
tippecanoe -q -f -o "$OUT.tmp.pmtiles" -n contours -l contours -Z 11 -z 14 \
  --attribution='<a href="https://mapterhorn.com/attribution">© Mapterhorn</a>' \
  --simplification=4 --no-tile-size-limit --no-feature-limit \
  "$WORK/contours.geojsonl"
mv -f "$OUT.tmp.pmtiles" "$OUT"
rm -rf "$WORK"

"$PMTILES" show "$OUT" | head -n 12
ls -lh "$OUT"
