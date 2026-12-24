#!/usr/bin/env bash
# Version 2 regions: the download areas of Organic Maps (provinces or departments, busy ones split further).
# Their border files (data/borders/*.poly) are OpenStreetMap data (ODbL, see .reuse/dep5 in the
# Organic Maps repository). They are converted to GeoJSON for "pmtiles extract --region".
#
# Usage: ./07_regions_v2.sh            -> regions/v2/<id>.geojson and regions/v2/regions.json
# Runs in WSL or Git Bash: needs curl and python3.
set -euo pipefail
cd "$(dirname "$0")"

COUNTRIES=(Belgium Netherlands Luxembourg France Germany "Bosnia and Herzegovina" Spain Switzerland Austria Italy Slovenia Croatia Montenegro UK Portugal Ireland Denmark Andorra Liechtenstein)
BASE=https://raw.githubusercontent.com/organicmaps/organicmaps/master/data/borders
OUT=regions/v2
mkdir -p "$OUT/poly"

names=$(curl -s https://api.github.com/repos/organicmaps/organicmaps/git/trees/master:data/borders \
  | grep -o '"path": *"[^"]*\.poly"' | sed -E 's/.*"([^"]*)\.poly"/\1/')
# Only Europe: France overseas and Ceuta/Melilla are left out.
OVERSEAS="_(French Guiana|New Caledonia|Southern Islands|Ceuta|Melilla)$"
rm -f "$OUT"/poly/*.poly
for c in "${COUNTRIES[@]}"; do
  echo "$names" | grep -E "^$c(_|$)" | grep -vE "$OVERSEAS" | while read -r n; do
    curl -sf -o "$OUT/poly/$n.poly" "$BASE/$(echo "$n" | sed 's/ /%20/g').poly"
  done
done
ls "$OUT/poly" | wc -l

python3 - "$OUT" <<'PY'
import json, os, re, sys
out = sys.argv[1]
regions = []
for f in sorted(os.listdir(f"{out}/poly")):
    name = f[:-5]
    lines = open(f"{out}/poly/{f}", encoding="utf-8").read().split("\n")[1:]
    polygons, ring, hole = [], None, False
    for line in lines:
        s = line.strip()
        if not s:
            continue
        if ring is None:
            if s == "END":
                break
            ring, hole = [], s.startswith("!")
        elif s == "END":
            ring.append(ring[0])
            if hole:
                polygons[-1].append(ring)
            else:
                polygons.append([ring])
            ring = None
        else:
            lon, lat = map(float, s.split()[:2])
            ring.append([round(lon, 6), round(lat, 6)])
    rid = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")
    parts = name.split("_")
    geo = {"type": "Feature", "properties": {"id": rid, "name": name},
           "geometry": {"type": "MultiPolygon", "coordinates": polygons}}
    json.dump(geo, open(f"{out}/{rid}.geojson", "w"))
    xs = [p[0] for poly in polygons for p in poly[0]]
    ys = [p[1] for poly in polygons for p in poly[0]]
    regions.append({"id": rid, "country": parts[0], "parts": parts[1:],
                    "bbox": [min(xs), min(ys), max(xs), max(ys)]})
json.dump(regions, open(f"{out}/regions.json", "w"), indent=1)
print(len(regions), "regions")
PY
