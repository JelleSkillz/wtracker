// Small region outlines for the app (assets/regions.geojson): the v2 regions (BE/NL/LU) plus France
// as one area, simplified. The app uses them to name the regions a GPX route needs but has no map for.
// Run: node data-pipeline/09_app_regions.js   (repeatable; overwrites the output)
const fs = require("fs");
const path = require("path");

const here = __dirname;
const out = path.join(here, "..", "app", "src", "main", "assets", "regions.geojson");
const TOLERANCE = 0.002; // degrees, about 150-200 m
const extra = [{ file: "regions/fr.geojson", id: "france", nl: "Frankrijk", en: "France" }];

function simplify(points, tol) {
  if (points.length < 4) return points;
  const keep = new Uint8Array(points.length);
  keep[0] = keep[points.length - 1] = 1;
  const stack = [[0, points.length - 1]];
  while (stack.length) {
    const [a, b] = stack.pop();
    const [ax, ay] = points[a], [bx, by] = points[b];
    const dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
    let max = -1, at = -1;
    for (let i = a + 1; i < b; i++) {
      const [px, py] = points[i];
      const d = len === 0 ? Math.hypot(px - ax, py - ay) : Math.abs(dy * px - dx * py + bx * ay - by * ax) / len;
      if (d > max) { max = d; at = i; }
    }
    if (max > tol) { keep[at] = 1; stack.push([a, at], [at, b]); }
  }
  return points.filter((_, i) => keep[i]).map(([x, y]) => [Math.round(x * 1e4) / 1e4, Math.round(y * 1e4) / 1e4]);
}

function polygons(geometry) {
  const list = geometry.type === "Polygon" ? [geometry.coordinates] : geometry.coordinates;
  return list
    .map(poly => poly.map(ring => simplify(ring, TOLERANCE)).filter(ring => ring.length >= 4))
    .filter(poly => poly.length > 0);
}

function feature(id, nl, en, geometry) {
  return { type: "Feature", properties: { id, nl, en }, geometry: { type: "MultiPolygon", coordinates: polygons(geometry) } };
}

const names = JSON.parse(fs.readFileSync(path.join(here, "regions/v2/names.json"), "utf8"));
const features = [];
for (const id of Object.keys(names).sort()) {
  const f = JSON.parse(fs.readFileSync(path.join(here, "regions/v2", id + ".geojson"), "utf8"));
  const geometry = f.type === "FeatureCollection" ? f.features[0].geometry : f.geometry;
  features.push(feature(id, names[id].nl, names[id].en, geometry));
}
for (const e of extra) {
  const fc = JSON.parse(fs.readFileSync(path.join(here, e.file), "utf8"));
  features.push(feature(e.id, e.nl, e.en, fc.features[0].geometry));
}
fs.writeFileSync(out, JSON.stringify({ type: "FeatureCollection", features }));
console.log(`${features.length} regions -> ${out} (${Math.round(fs.statSync(out).size / 1024)} KB)`);
