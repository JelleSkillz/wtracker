#!/usr/bin/env bash
# Version 2 base map: our own vector tiles from OpenStreetMap with Planetiler and
# planetiler/wtracker.yml (only what a hiker needs, Protomaps-compatible layer names).
#
# Needs Java 21+ (Android Studio's JBR works) and tools/planetiler.jar
# (https://github.com/onthegomap/planetiler/releases). The OSM extracts come from
# 04_gr_routes.sh (cache/osm); the land polygons are downloaded on the first run (~1 GB).
#
# Usage (Git Bash):
#   ./06_basemap_v2.sh            -> output/v2/basemap.pmtiles (Belgium, Netherlands, Luxembourg)
#   ./06_basemap_v2.sh belgium    -> output/v2/basemap-belgium.pmtiles
set -euo pipefail
cd "$(dirname "$0")"

JAVA="${JAVA:-/c/Program Files/Android/Android Studio/jbr/bin/java}"
if [[ $# -gt 0 ]]; then COUNTRIES=("$@"); OUT="output/v2/basemap-${*// /-}.pmtiles"
else COUNTRIES=(belgium netherlands luxembourg); OUT=output/v2/basemap.pmtiles
fi
mkdir -p output/v2 cache/planetiler-tmp

# Planetiler reads one file: merge the countries (in WSL, with osmium).
if [[ ${#COUNTRIES[@]} -eq 1 ]]; then PBF="cache/osm/${COUNTRIES[0]}-latest.osm.pbf"
else
  PBF=cache/osm/merged.osm.pbf
  wsl -e osmium merge --overwrite -o "$PBF" $(printf 'cache/osm/%s-latest.osm.pbf ' "${COUNTRIES[@]}")
fi

"$JAVA" -Xmx8g -jar tools/planetiler.jar generate-custom --schema=planetiler/wtracker.yml \
  --osm_path="$PBF" --download --output="$OUT" --force --tmpdir=cache/planetiler-tmp
ls -la "$OUT"
