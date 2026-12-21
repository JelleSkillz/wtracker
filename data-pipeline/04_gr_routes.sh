#!/usr/bin/env bash
# Hiking routes (GR, streek-GR, LAW), hiking node numbers and MTB paths from OpenStreetMap.
# Runs in WSL (Ubuntu): needs osmium-tool, GDAL (ogr2ogr) and tippecanoe.
#   sudo apt install osmium-tool gdal-bin tippecanoe
#
# Steps: Geofabrik extracts (BE, NL, LU) -> osmium tags-filter (only routes, nodes, MTB ways)
#        -> ogr2ogr (OSM driver builds route relations as lines) -> tippecanoe
#        -> routes.pmtiles with three layers:
#             hiking  route=hiking/foot with network iwn/nwn/rwn (not node networks); ref, name, network,
#                     osm_id (relation, for Waymarked Trails), website, wikipedia
#             nodes   hiking node numbers (rwn_ref); ref
#             mtb     route=mtb relations, mtb=designated, and path/track/bridleway for bikes only.
#                     Not mtb:scale: that is a difficulty rating mappers add to almost every forest path.
#
# Usage:
#   ./04_gr_routes.sh                 -> output/routes.pmtiles (belgium netherlands luxembourg)
#   ./04_gr_routes.sh luxembourg      -> output/routes-luxembourg.pmtiles (quick test)
set -euo pipefail
cd "$(dirname "$0")"

cfg() {
  grep -E "^[[:space:]]*$1:" config.yaml | head -n1 | sed -E "s/^[^:]*:[[:space:]]*//; s/[[:space:]]+#.*$//; s/\"//g; s/\r//g"
}

if [[ $# -gt 0 ]]; then COUNTRIES=("$@"); SUFFIX="-${*// /-}"
else COUNTRIES=(belgium netherlands luxembourg); SUFFIX=""
fi
OUT_DIR="$(cfg output_dir)"
CACHE=cache/osm
WORK="$OUT_DIR/routes$SUFFIX.work"
OUT="$OUT_DIR/routes$SUFFIX.pmtiles"
mkdir -p "$CACHE" "$WORK"

for tool in osmium ogr2ogr tippecanoe wget; do
  command -v "$tool" >/dev/null || { echo "$tool not found. Install: sudo apt install osmium-tool gdal-bin tippecanoe" >&2; exit 1; }
done

# 1. Download (only when Geofabrik has a newer file) and keep only what we need.
FILTERED=()
for c in "${COUNTRIES[@]}"; do
  echo "== $c"
  # NO_DOWNLOAD=1 uses the file in cache/osm as it is (Geofabrik can be slow).
  [[ -n "${NO_DOWNLOAD:-}" && -f "$CACHE/$c-latest.osm.pbf" ]] || (cd "$CACHE" && wget -q -N "https://download.geofabrik.de/europe/$c-latest.osm.pbf")
  f="$WORK/$c.osm.pbf"
  osmium tags-filter --overwrite -o "$f" "$CACHE/$c-latest.osm.pbf" \
    r/route=hiking,foot,mtb \
    n/rwn_ref \
    w/mtb=designated \
    w/highway=path,track,bridleway
  FILTERED+=("$f")
done
osmium merge --overwrite -o "$WORK/all.osm.pbf" "${FILTERED[@]}"

# 2. OSM -> GeoJSON lines and points. Our own osmconf.ini exposes the tags we need as columns.
CONF="$WORK/osmconf.ini"
sed -E \
  -e '/^\[points\]/,/^\[/ s/^attributes=.*/attributes=name,rwn_ref,network:type/' \
  -e '/^\[lines\]/,/^\[/ s/^attributes=.*/attributes=name,highway,mtb,bicycle,foot/' \
  -e '/^\[multilinestrings\]/,/^\[/ s/^attributes=.*/attributes=name,ref,route,network,network:type,osmc:symbol,website,url,wikipedia/' \
  /usr/share/gdal/osmconf.ini > "$CONF"
export OSM_CONFIG_FILE="$CONF"
export OSM_MAX_TMPFILE_SIZE=2000

rm -f "$WORK"/*.geojsonl
ogr2ogr -f GeoJSONSeq "$WORK/hiking.geojsonl" "$WORK/all.osm.pbf" -dialect SQLite -sql \
  "SELECT geometry, COALESCE(ref, name) AS ref, name, network, osm_id,
          COALESCE(website, url) AS website, wikipedia FROM multilinestrings
   WHERE route IN ('hiking','foot') AND network IN ('iwn','nwn','rwn')
     AND COALESCE(network_type, '') <> 'node_network'
     AND NOT COALESCE(ref, '') GLOB '[0-9]*-[0-9]*'"
ogr2ogr -f GeoJSONSeq "$WORK/nodes.geojsonl" "$WORK/all.osm.pbf" -dialect SQLite -sql \
  "SELECT geometry, rwn_ref AS ref FROM points WHERE rwn_ref IS NOT NULL"
# Two passes: one query over both layers runs out of memory on the large "lines" layer.
ogr2ogr -f GeoJSONSeq "$WORK/mtb.geojsonl" "$WORK/all.osm.pbf" -dialect SQLite -sql \
  "SELECT geometry, name FROM multilinestrings WHERE route = 'mtb'"
ogr2ogr -f GeoJSONSeq "$WORK/mtb-ways.geojsonl" "$WORK/all.osm.pbf" --config OGR_INTERLEAVED_READING YES -sql \
  "SELECT name FROM lines
   WHERE mtb = 'designated'
      OR (highway IN ('path','track','bridleway')
          AND (foot = 'no' OR (bicycle = 'designated' AND (foot IS NULL OR foot NOT IN ('designated','yes','permissive')))))"
cat "$WORK/mtb-ways.geojsonl" >> "$WORK/mtb.geojsonl"
wc -l "$WORK"/*.geojsonl

# 3. Vector tiles. Lines from zoom 8 (GR paths are long), node numbers only from zoom 13.
tippecanoe -q --force -o "$OUT" -Z8 -z14 \
  --no-tile-size-limit --no-feature-limit --simplification=4 \
  -L hiking:"$WORK/hiking.geojsonl" \
  -L mtb:"$WORK/mtb.geojsonl" \
  -L '{"file":"'"$WORK/nodes.geojsonl"'","layer":"nodes","minzoom":13}'
ls -la "$OUT"
