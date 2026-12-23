#!/usr/bin/env python3
"""
Offline search index: place names, peaks, viewpoints, woods/nature areas and hiking routes
from OpenStreetMap (the same Geofabrik extracts as 04_gr_routes.sh) -> output/search.db.

Runs in WSL (Ubuntu): needs osmium-tool, GDAL (ogr2ogr) and python3.
  sudo apt install osmium-tool gdal-bin

The database has a table "places" (name, kind, position, optional bounding box, route ref,
nearest town, height) and an FTS4 table "search" with unicode61 remove_diacritics, so
"liege" finds Liège. FTS4 because Android's built-in SQLite has it (FTS5 is not guaranteed).

Usage:
  ./05_search_index.py                 -> output/search.db (belgium netherlands luxembourg)
  ./05_search_index.py luxembourg      -> output/search-luxembourg.db (quick test)
"""
import json
import math
import os
import sqlite3
import subprocess
import sys

os.chdir(os.path.dirname(os.path.abspath(__file__)))

COUNTRIES = sys.argv[1:] or ["belgium", "netherlands", "luxembourg"]
SUFFIX = "" if len(sys.argv) == 1 else "-" + "-".join(COUNTRIES)
CACHE = "cache/osm"
WORK = f"output/search{SUFFIX}.work"
OUT = f"output/search{SUFFIX}.db"
os.makedirs(WORK, exist_ok=True)

# Lower rank = higher in the results.
PLACE_RANK = {
    "city": 1, "town": 2, "village": 3, "suburb": 4, "hamlet": 5,
    "neighbourhood": 6, "quarter": 5, "locality": 6, "isolated_dwelling": 7,
}
OTHER_RANK = {"route": 2, "peak": 4, "nature": 4, "viewpoint": 5}
# These get "bij <nearest town>" so you know which one it is.
NEEDS_NEAR = {"village", "suburb", "hamlet", "neighbourhood", "quarter", "locality",
              "isolated_dwelling", "peak", "viewpoint", "nature"}
NAME_TAGS = ["name", "name:nl", "name:fr", "name:de", "alt_name", "official_name"]


def run(*cmd, env=None):
    subprocess.run(cmd, check=True, stdin=subprocess.DEVNULL, env=env)


# 1. Download (if newer) and keep only what we search for.
# KEEP=1 reuses the extracts of an interrupted run (step 2 takes hours for Germany).
KEEP = bool(os.environ.get("KEEP"))
filtered = []
for c in ([] if KEEP and os.path.exists(f"{WORK}/all.osm.pbf") else COUNTRIES):
    print("==", c, flush=True)
    # NO_DOWNLOAD=1 uses the file in cache/osm as it is (Geofabrik can be slow).
    if not (os.environ.get("NO_DOWNLOAD") and os.path.exists(f"{CACHE}/{c}-latest.osm.pbf")):
        run("wget", "-q", "-N", "-P", CACHE, f"https://download.geofabrik.de/europe/{c}-latest.osm.pbf")
    f = f"{WORK}/{c}.osm.pbf"
    run("osmium", "tags-filter", "--overwrite", "-o", f, f"{CACHE}/{c}-latest.osm.pbf",
        "n/place", "w/place", "r/place",
        "n/natural=peak", "n/tourism=viewpoint",
        "w/natural=wood", "r/natural=wood", "w/landuse=forest", "r/landuse=forest",
        "w/leisure=nature_reserve", "r/leisure=nature_reserve", "r/boundary=protected_area",
        "r/route=hiking,foot", "r/boundary=administrative")
    filtered.append(f)
if filtered:
    run("osmium", "merge", "--overwrite", "-o", f"{WORK}/all.osm.pbf", *filtered)

# 2. OSM -> GeoJSON with the tags we need as columns.
conf = f"{WORK}/osmconf.ini"
attrs = ",".join(NAME_TAGS + ["place", "natural", "tourism", "landuse", "leisure", "boundary",
                              "route", "network", "network:type", "ref", "ele", "admin_level"])
with open("/usr/share/gdal/osmconf.ini") as src, open(conf, "w") as dst:
    for line in src:
        dst.write(f"attributes={attrs}\n" if line.startswith("attributes=") else line)
env = dict(os.environ, OSM_CONFIG_FILE=conf, OSM_MAX_TMPFILE_SIZE="2000", OGR_INTERLEAVED_READING="YES")
for layer in ["points", "multipolygons", "multilinestrings"]:
    out = f"{WORK}/{layer}.geojsonl"
    if KEEP and os.path.exists(out) and os.path.getsize(out) > 0:
        continue
    if os.path.exists(out):
        os.remove(out)
    run("ogr2ogr", "-f", "GeoJSONSeq", out, f"{WORK}/all.osm.pbf", layer,
        "-where", "name IS NOT NULL", env=env)


def coords(geom):
    """All (lon, lat) of a geometry."""
    def walk(c):
        if isinstance(c[0], (int, float)):
            yield c[0], c[1]
        else:
            for x in c:
                yield from walk(x)
    return list(walk(geom["coordinates"]))


def kind_of(p):
    if p.get("route") in ("hiking", "foot"):
        if p.get("network") in ("iwn", "nwn", "rwn") and p.get("network:type") != "node_network":
            return "route"
        return None
    if p.get("place") in PLACE_RANK:
        return p["place"]
    if p.get("natural") == "peak":
        return "peak"
    if p.get("tourism") == "viewpoint":
        return "viewpoint"
    if (p.get("natural") == "wood" or p.get("landuse") == "forest" or p.get("leisure") == "nature_reserve"
            or p.get("boundary") == "protected_area"):
        return "nature"
    return None


# 3. Collect rows, and the borders of countries, provinces and municipalities.
from osgeo import ogr  # noqa: E402  (GDAL's Python bindings, part of gdal-bin's python3-gdal)

ADMIN_LEVELS = {"2", "4", "6", "8"}
admin = {lvl: [] for lvl in ADMIN_LEVELS}
rows = []
seen = set()
for layer in ["points", "multipolygons", "multilinestrings"]:
    with open(f"{WORK}/{layer}.geojsonl") as f:
        for line in f:
            feat = json.loads(line.lstrip("\x1e"))
            # GDAL writes "name:nl" as "name_nl": put the colons back.
            p = {k.replace("_", ":") if k.startswith(("name_", "alt_", "network_", "official_", "admin_")) and k not in ("alt_name", "official_name", "admin_level") else k: v
                 for k, v in feat["properties"].items()}
            if p.get("boundary") == "administrative" and p.get("admin_level") in ADMIN_LEVELS and feat.get("geometry"):
                g = ogr.CreateGeometryFromJson(json.dumps(feat["geometry"]))
                if g is not None:
                    admin[p["admin_level"]].append((g.GetEnvelope(), g, p))
                continue
            kind = kind_of(p)
            if kind is None or not feat.get("geometry"):
                continue
            pts = coords(feat["geometry"])
            if not pts:
                continue
            lons = [x for x, _ in pts]
            lats = [y for _, y in pts]
            bbox = (min(lats), min(lons), max(lats), max(lons))
            # Small woods are not worth finding: at least about 10 ha.
            if kind == "nature":
                w = (bbox[3] - bbox[1]) * 111_000 * math.cos(math.radians(bbox[0]))
                h = (bbox[2] - bbox[0]) * 111_000
                if w * h < 100_000:
                    continue
            lat, lon = (lats[0], lons[0]) if layer == "points" else ((bbox[0] + bbox[2]) / 2, (bbox[1] + bbox[3]) / 2)
            name = p["name"].strip()
            ref = (p.get("ref") or "").strip() or None
            # The same place mapped twice (node and area): keep one.
            key = (name.lower(), kind, round(lat, 2), round(lon, 2))
            if key in seen:
                continue
            seen.add(key)
            alt = " ".join(sorted({p[t] for t in NAME_TAGS[1:] if p.get(t)} - {name}))
            ele = None
            if p.get("ele"):
                try:
                    ele = round(float(p["ele"].replace(",", ".").split()[0]))
                except ValueError:
                    pass
            rows.append({
                "name": name, "alt": alt, "kind": kind, "lat": lat, "lon": lon,
                "bbox": bbox if layer != "points" else None, "ref": ref, "ele": ele,
                "rank": PLACE_RANK.get(kind) or OTHER_RANK[kind],
            })
print(len(rows), "names", flush=True)

# 4. Country, province and municipality of every place (point in polygon).
def norm(s):
    import unicodedata
    return "".join(c for c in unicodedata.normalize("NFD", s) if unicodedata.category(c) != "Mn").lower().strip()


def containing(level, lat, lon):
    pt = ogr.Geometry(ogr.wkbPoint)
    pt.AddPoint_2D(lon, lat)
    for (minx, maxx, miny, maxy), g, p in admin[level]:
        if minx <= lon <= maxx and miny <= lat <= maxy and g.Contains(pt):
            return p
    return None


BE_REGIONS = {"Vlaanderen", "Wallonië", "Brussel Hoofdstad"}


def nl_name(p):
    return p.get("name:nl") or p["name"]


print({k: len(v) for k, v in admin.items()}, "borders", flush=True)
for r in rows:
    if r["kind"] == "route":
        continue
    country = containing("2", r["lat"], r["lon"])
    cname = nl_name(country) if country else None
    if cname == "België":
        prov = containing("6", r["lat"], r["lon"]) or containing("4", r["lat"], r["lon"])  # Brussels has no province.
        province = nl_name(prov) if prov else None
        if province and "Brussel" in province:
            province = "Brussel"
    elif cname == "Luxemburg":
        province = "Groothertogdom Luxemburg"
    else:
        # The Netherlands' country border is often incomplete in the extract: use its provinces.
        prov = containing("4", r["lat"], r["lon"])
        province = nl_name(prov) + " (NL)" if prov and nl_name(prov) not in BE_REGIONS else None
    r["province"] = province
    muni = containing("8", r["lat"], r["lon"])
    if muni:
        names = {norm(muni[t]) for t in NAME_TAGS if muni.get(t)}
        if r["kind"] in ("town", "village") and norm(r["name"]) in names:
            r["kind"] = "municipality"
            r["rank"] = 2
        elif norm(r["name"]) not in names:
            r["municipality"] = muni["name"]

# 5. Nearest town or city for small places without a known municipality (grid of 0.1 degree cells).
towns = [r for r in rows if r["kind"] in ("city", "town", "municipality")]
villages = [r for r in rows if r["kind"] == "village"]


def grid(items):
    g = {}
    for r in items:
        g.setdefault((int(r["lat"] * 10), int(r["lon"] * 10)), []).append(r)
    return g


def nearest(g, lat, lon, max_km):
    best, best_d = None, max_km
    ci, cj = int(lat * 10), int(lon * 10)
    reach = int(max_km / 7) + 1
    for i in range(ci - reach, ci + reach + 1):
        for j in range(cj - reach, cj + reach + 1):
            for r in g.get((i, j), ()):
                d = math.hypot((r["lat"] - lat) * 111, (r["lon"] - lon) * 111 * math.cos(math.radians(lat)))
                if d < best_d:
                    best, best_d = r, d
    return best


town_grid, village_grid = grid(towns), grid(villages)
for r in rows:
    if r["kind"] in NEEDS_NEAR and not r.get("municipality"):
        n = nearest(town_grid, r["lat"], r["lon"], 15)
        if n is None and r["kind"] != "village":
            n = nearest(village_grid, r["lat"], r["lon"], 8)
        if n is not None and n["name"] != r["name"]:
            r["near"] = n["name"]

# 6. SQLite.
if os.path.exists(OUT):
    os.remove(OUT)
db = sqlite3.connect(OUT)
db.executescript("""
    CREATE TABLE places (
        id INTEGER PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, rank INTEGER NOT NULL,
        lat REAL NOT NULL, lon REAL NOT NULL,
        min_lat REAL, min_lon REAL, max_lat REAL, max_lon REAL,
        ref TEXT, near TEXT, ele INTEGER, municipality TEXT, province TEXT);
    CREATE VIRTUAL TABLE search USING fts4(name, alt, tokenize=unicode61 "remove_diacritics=1");
""")
rows.sort(key=lambda r: (r["rank"], r["name"]))
for i, r in enumerate(rows, 1):
    b = r["bbox"] or (None, None, None, None)
    db.execute("INSERT INTO places VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
               (i, r["name"], r["kind"], r["rank"], r["lat"], r["lon"], *b, r["ref"], r.get("near"), r["ele"],
                r.get("municipality"), r.get("province")))
    db.execute("INSERT INTO search (docid, name, alt) VALUES (?,?,?)",
               (i, r["name"], " ".join(x for x in (r["alt"], r["ref"]) if x)))
db.execute("INSERT INTO search(search) VALUES('optimize')")
db.commit()
db.execute("VACUUM")
db.close()
print(OUT, os.path.getsize(OUT) // 1024, "kB")
