#!/usr/bin/env bash
# Version 2: one download package per region (regions/v2, made by 07_regions_v2.sh).
#
# Each package is cut from the files for all countries along the region border:
#   basemap.pmtiles   own base map (06_basemap_v2.sh)
#   terrain.pmtiles   relief and heights (02_terrain.sh)
#   contours.pmtiles  contour lines (03_contours.sh)
#   routes.pmtiles    GR paths, node numbers, MTB (04_gr_routes.sh)
#   search.db         search index (05_search_index.py): places inside the region,
#                     and routes and areas that reach into it
# plus output/v2/catalog.json with per region: id, names, size and sha256 of every file.
#
# Usage (WSL): ./08_packages_v2.sh                 -> all regions
#              ./08_packages_v2.sh belgium-antwerp  -> one region
set -euo pipefail
cd "$(dirname "$0")"

OUT=output/v2/packages
VERSION=$(date +%Y%m%d)
if [[ -x tools/pmtiles ]]; then PMTILES=tools/pmtiles; else PMTILES=tools/pmtiles.exe; fi
for f in output/v2/basemap.pmtiles output/terrain.pmtiles output/contours.pmtiles output/routes.pmtiles output/search.db; do
  [[ -f "$f" ]] || { echo "Missing $f" >&2; exit 1; }
done

if [[ $# -gt 0 ]]; then IDS=("$@")
else mapfile -t IDS < <(python3 -c "import json; [print(r['id']) for r in json.load(open('regions/v2/regions.json'))]")
fi

for id in "${IDS[@]}"; do
  echo "== $id"
  dir="$OUT/$id"; mkdir -p "$dir"
  region="regions/v2/$id.geojson"
  "$PMTILES" extract output/v2/basemap.pmtiles "$dir/basemap-$id.pmtiles" --region="$region" >/dev/null
  "$PMTILES" extract output/terrain.pmtiles    "$dir/terrain-$id.pmtiles"  --region="$region" >/dev/null
  "$PMTILES" extract output/contours.pmtiles   "$dir/contours-$id.pmtiles" --region="$region" >/dev/null
  "$PMTILES" extract output/routes.pmtiles     "$dir/routes-$id.pmtiles"   --region="$region" >/dev/null
  python3 - "$region" output/search.db "$dir/search-$id.db" <<'PY'
import os, sqlite3, sys
from osgeo import ogr
region, src, dst = sys.argv[1:]
ogr.UseExceptions()
ds = ogr.Open(region)
feature = ds.GetLayer(0).GetNextFeature()
area = feature.GetGeometryRef()
if os.path.exists(dst):
    os.remove(dst)
s = sqlite3.connect(src)
d = sqlite3.connect(dst)
for (sql,) in s.execute("SELECT sql FROM sqlite_master WHERE name IN ('places', 'search')"):
    d.execute(sql)
def inside(lat, lon, b):
    p = ogr.Geometry(ogr.wkbPoint); p.AddPoint_2D(lon, lat)
    if area.Contains(p):
        return True
    if b[0] is None:
        return False
    ring = ogr.Geometry(ogr.wkbLinearRing)
    for x, y in ((b[1], b[0]), (b[3], b[0]), (b[3], b[2]), (b[1], b[2]), (b[1], b[0])):
        ring.AddPoint_2D(x, y)
    box = ogr.Geometry(ogr.wkbPolygon); box.AddGeometry(ring)
    return area.Intersects(box)
n = 0
for row in s.execute("SELECT * FROM places"):
    if inside(row[4], row[5], row[6:10]):
        d.execute("INSERT INTO places VALUES (" + ",".join("?" * len(row)) + ")", row)
        name, alt = s.execute("SELECT name, alt FROM search WHERE docid = ?", (row[0],)).fetchone()
        d.execute("INSERT INTO search (docid, name, alt) VALUES (?,?,?)", (row[0], name, alt))
        n += 1
d.execute("INSERT INTO search(search) VALUES('optimize')")
d.commit(); d.execute("VACUUM"); d.close()
print(f"   search: {n} names")
PY
done

# Catalogue of all packages that exist.
python3 - "$OUT" "$VERSION" <<'PY'
import hashlib, json, os, sys
out, version = sys.argv[1:]
names = json.load(open("regions/v2/names.json", encoding="utf-8"))
catalog = {"version": version, "regions": []}
for r in json.load(open("regions/v2/regions.json")):
    d = f"{out}/{r['id']}"
    if not os.path.isdir(d):
        continue
    files = []
    for f in sorted(os.listdir(d)):
        h = hashlib.sha256()
        with open(f"{d}/{f}", "rb") as fh:
            for chunk in iter(lambda: fh.read(1 << 20), b""):
                h.update(chunk)
        files.append({"name": f, "size": os.path.getsize(f"{d}/{f}"), "sha256": h.hexdigest()})
    n = names.get(r["id"], {})
    catalog["regions"].append({
        "id": r["id"], "country": r["country"],
        "name": {"nl": n.get("nl", r["id"]), "en": n.get("en", r["id"])},
        "bbox": r["bbox"], "size": sum(f["size"] for f in files), "files": files,
    })
json.dump(catalog, open("output/v2/catalog.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
total = sum(r["size"] for r in catalog["regions"])
print(len(catalog["regions"]), "regions,", total // 1_000_000, "MB")
PY
