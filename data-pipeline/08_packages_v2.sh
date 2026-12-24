#!/usr/bin/env bash
# Version 2: one download package per region (regions/v2, made by 07_regions_v2.sh).
#
# Each package is cut from the country files along the region border:
#   basemap-<id>.pmtiles   own base map (06_basemap_v2.sh)
#   terrain-<id>.pmtiles   relief and heights (02_terrain.sh)
#   contours-<id>.pmtiles  contour lines (03_contours.sh)
#   routes-<id>.pmtiles    GR paths, node numbers, MTB (04_gr_routes.sh)
#   search-<id>.db         search index (05_search_index.py): places inside the region,
#                          and routes and areas that reach into it
# plus output/v2/catalog.json with per region: id, names, size and sha256 of every file.
# The file names carry the region id: a GitHub Release keeps all files in one flat list.
#
# Usage (WSL): ./08_packages_v2.sh                 -> all regions
#              ./08_packages_v2.sh belgium-antwerp  -> one region
#              ./08_packages_v2.sh germany          -> all regions of one country (id prefix)
set -euo pipefail
cd "$(dirname "$0")"

OUT=output/v2/packages
VERSION=$(date +%Y%m%d)
if [[ -x tools/pmtiles ]]; then PMTILES=tools/pmtiles; else PMTILES=tools/pmtiles.exe; fi

# Source files per country: base map, terrain, contours, routes, search index.
sources() {
  case "$1" in
    Belgium|Netherlands|Luxembourg)
      echo output/v2/basemap.pmtiles output/terrain.pmtiles output/contours.pmtiles output/routes.pmtiles output/search.db ;;
    France)
      echo output/v2/basemap-france.pmtiles output/terrain-fr.pmtiles output/contours-fr.pmtiles output/routes-france.pmtiles output/search-france.db ;;
    Germany)
      echo output/v2/basemap-germany.pmtiles output/terrain-de.pmtiles output/contours-de.pmtiles output/routes-germany.pmtiles output/search-germany.db ;;
    "Bosnia and Herzegovina")
      echo output/v2/basemap-bosnia-herzegovina.pmtiles output/terrain-ba.pmtiles output/contours-ba.pmtiles output/routes-bosnia-herzegovina.pmtiles output/search-bosnia-herzegovina.db ;;
    Spain)
      echo output/v2/basemap-spain.pmtiles output/terrain-es.pmtiles output/contours-es.pmtiles output/routes-spain.pmtiles output/search-spain.db ;;
    Switzerland)
      echo output/v2/basemap-switzerland.pmtiles output/terrain-ch.pmtiles output/contours-ch.pmtiles output/routes-switzerland.pmtiles output/search-switzerland.db ;;
    Austria)
      echo output/v2/basemap-austria.pmtiles output/terrain-at.pmtiles output/contours-at.pmtiles output/routes-austria.pmtiles output/search-austria.db ;;
    Italy)
      echo output/v2/basemap-italy.pmtiles output/terrain-it.pmtiles output/contours-it.pmtiles output/routes-italy.pmtiles output/search-italy.db ;;
    Slovenia)
      echo output/v2/basemap-slovenia.pmtiles output/terrain-si.pmtiles output/contours-si.pmtiles output/routes-slovenia.pmtiles output/search-slovenia.db ;;
    Croatia)
      echo output/v2/basemap-croatia.pmtiles output/terrain-hr.pmtiles output/contours-hr.pmtiles output/routes-croatia.pmtiles output/search-croatia.db ;;
    Montenegro)
      echo output/v2/basemap-montenegro.pmtiles output/terrain-me.pmtiles output/contours-me.pmtiles output/routes-montenegro.pmtiles output/search-montenegro.db ;;
    UK)
      # Northern Ireland is in the Geofabrik extract of Ireland, not in that of Great Britain.
      if [[ "${2:-}" == uk-northern-ireland* ]]; then echo output/v2/basemap-ireland-and-northern-ireland.pmtiles output/terrain-ie.pmtiles output/contours-ie.pmtiles output/routes-ireland-and-northern-ireland.pmtiles output/search-ireland-and-northern-ireland.db
      else echo output/v2/basemap-great-britain.pmtiles output/terrain-gb.pmtiles output/contours-gb.pmtiles output/routes-great-britain.pmtiles output/search-great-britain.db; fi ;;
    Ireland)
      echo output/v2/basemap-ireland-and-northern-ireland.pmtiles output/terrain-ie.pmtiles output/contours-ie.pmtiles output/routes-ireland-and-northern-ireland.pmtiles output/search-ireland-and-northern-ireland.db ;;
    Portugal)
      echo output/v2/basemap-portugal.pmtiles output/terrain-pt.pmtiles output/contours-pt.pmtiles output/routes-portugal.pmtiles output/search-portugal.db ;;
    Denmark)
      echo output/v2/basemap-denmark.pmtiles output/terrain-dk.pmtiles output/contours-dk.pmtiles output/routes-denmark.pmtiles output/search-denmark.db ;;
    Andorra)
      echo output/v2/basemap-andorra.pmtiles output/terrain-ad.pmtiles output/contours-ad.pmtiles output/routes-andorra.pmtiles output/search-andorra.db ;;
    Liechtenstein)
      echo output/v2/basemap-liechtenstein.pmtiles output/terrain-li.pmtiles output/contours-li.pmtiles output/routes-liechtenstein.pmtiles output/search-liechtenstein.db ;;
    *) echo "No source files for country '$1'" >&2; return 1 ;;
  esac
}

# "id<TAB>country" for the chosen regions (all, or ids and id prefixes from the command line).
mapfile -t ROWS < <(python3 - "$@" <<'PY'
import json, sys
wanted = sys.argv[1:]
for r in json.load(open("regions/v2/regions.json")):
    if not wanted or any(r["id"] == w or r["id"].startswith(w + "-") for w in wanted):
        print(r["id"] + "\t" + r["country"])
PY
)
[[ ${#ROWS[@]} -gt 0 ]] || { echo "No regions match: $*" >&2; exit 1; }
for row in "${ROWS[@]}"; do
  read -r -a src <<< "$(sources "${row#*$'\t'}" "${row%%$'\t'*}")"
  for f in "${src[@]}"; do [[ -f "$f" ]] || { echo "Missing $f" >&2; exit 1; }; done
done

for row in "${ROWS[@]}"; do
  id="${row%%$'\t'*}"
  read -r basemap terrain contours routes search <<< "$(sources "${row#*$'\t'}" "${row%%$'\t'*}")"
  echo "== $id"
  dir="$OUT/$id"; rm -rf "$dir"; mkdir -p "$dir"
  region="regions/v2/$id.geojson"
  "$PMTILES" extract "$basemap"  "$dir/basemap-$id.pmtiles"  --region="$region" >/dev/null
  "$PMTILES" extract "$terrain"  "$dir/terrain-$id.pmtiles"  --region="$region" >/dev/null
  "$PMTILES" extract "$contours" "$dir/contours-$id.pmtiles" --region="$region" >/dev/null
  "$PMTILES" extract "$routes"   "$dir/routes-$id.pmtiles"   --region="$region" >/dev/null
  python3 - "$region" "$search" "$dir/search-$id.db" <<'PY'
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
minx, maxx, miny, maxy = area.GetEnvelope()
near = """SELECT * FROM places WHERE (lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?)
  OR (min_lat IS NOT NULL AND max_lat >= ? AND min_lat <= ? AND max_lon >= ? AND min_lon <= ?)"""
for row in s.execute(near, (miny, maxy, minx, maxx, miny, maxy, minx, maxx)).fetchall():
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
# A GitHub release holds at most 1000 files: the countries after Spain go to a second release.
# catalog.json stays in maps-v2; files elsewhere get a full "url" (the app supports that).
FIRST = {"Belgium", "Netherlands", "Luxembourg", "France", "Germany", "Bosnia and Herzegovina", "Spain"}
BASE = "https://github.com/JelleSkillz/wtracker/releases/download"
for r in catalog["regions"]:
    if r["country"] not in FIRST:
        for f in r["files"]:
            f["url"] = f"{BASE}/maps-v2-b/{f['name']}"
json.dump(catalog, open("output/v2/catalog.json", "w", encoding="utf-8"), ensure_ascii=False, indent=1)
total = sum(r["size"] for r in catalog["regions"])
print(len(catalog["regions"]), "regions,", total // 1_000_000, "MB")
PY
