#!/usr/bin/env bash
# Makes the region outlines in regions/ (one GeoJSON polygon per country, a little wider
# than the border so nothing is missing along the edge). The other scripts cut the map
# files with these outlines. Only needed again when a country is added.
# Runs in WSL (needs GDAL: sudo apt install gdal-bin). Source: Natural Earth (public domain).
#
# Usage: ./00_regions.sh
set -euo pipefail
cd "$(dirname "$0")"

SRC=output/src/ne_10m_admin_0_countries.geojson
mkdir -p output/src regions
[[ -f "$SRC" ]] || curl -fsSL -o "$SRC" \
  https://raw.githubusercontent.com/nvkelso/natural-earth-vector/master/geojson/ne_10m_admin_0_countries.geojson

# code ISO_A3  (buffer ~3 km; only the European part, overseas territories are left out)
for region in "be BEL" "nl NLD" "lu LUX"; do
  read -r code iso <<< "$region"
  rm -f "regions/$code.geojson"
  ogr2ogr -f GeoJSON -lco COORDINATE_PRECISION=4 -dialect SQLite -nln "$code" \
    -sql "SELECT ST_SimplifyPreserveTopology(ST_Buffer(ST_Intersection(geometry, BuildMbr(2, 49, 8, 54, 4326)), 0.04), 0.005) AS geometry FROM ne_10m_admin_0_countries WHERE ADM0_A3 = '$iso'" \
    "regions/$code.geojson" "$SRC"
  echo "regions/$code.geojson"
done

# All regions together (for the elevation data and contour lines: one file without seams).
rm -f regions/all.geojson
ogr2ogr -f GeoJSON -lco COORDINATE_PRECISION=4 -dialect SQLite -nln all \
  -sql "SELECT ST_SimplifyPreserveTopology(ST_Union(geometry), 0.005) AS geometry FROM (SELECT ST_Buffer(ST_Intersection(geometry, BuildMbr(2, 49, 8, 54, 4326)), 0.04) AS geometry FROM ne_10m_admin_0_countries WHERE ADM0_A3 IN ('BEL', 'NLD', 'LUX'))" \
  regions/all.geojson "$SRC"
echo regions/all.geojson
