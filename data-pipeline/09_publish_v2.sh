#!/usr/bin/env bash
# Version 2: publishes output/v2/catalog.json and all regional packages in
# output/v2/packages/<region>/ to GitHub Releases.
# A release holds at most 1000 files, so packages are spread over releases: a file whose catalog
# entry has a "url" goes to the release named in that url (e.g. maps-v2-b), the rest to maps-v2.
# catalog.json always goes to maps-v2 (the app's default base URL), as the last upload.
#
# Requires: gh CLI logged in with push access to the repository, and node.
# Usage: ./09_publish_v2.sh
set -euo pipefail
cd "$(dirname "$0")"

MAIN=maps-v2
CATALOG="output/v2/catalog.json"
PKG_DIR="output/v2/packages"
MAX_BYTES=$((2 * 1024 * 1024 * 1024 - 1))

[[ -f "$CATALOG" ]] || { echo "Missing $CATALOG (run 08_packages_v2.sh first)" >&2; exit 1; }
command -v gh >/dev/null || { echo "gh CLI is required" >&2; exit 1; }

# "tag<TAB>path" for every package file in the catalog.
LIST=$(node -e '
const c = require(process.argv[1]);
for (const r of c.regions) for (const f of r.files) {
  const m = (f.url || "").match(/\/releases\/download\/([^/]+)\//);
  console.log((m ? m[1] : process.argv[2]) + "\t" + process.argv[3] + "/" + r.id + "/" + f.name);
}' "./$CATALOG" "$MAIN" "$PKG_DIR")

NOTES="Regional offline map packages for wtracker v2 (catalog version $(sed -n 's/.*"version": *"\([^"]*\)".*/\1/p' "$CATALOG" | head -n1)).

Data sources and licences:
- Base map, hiking routes and search index: © OpenStreetMap contributors, Open Database License (ODbL) 1.0, https://www.openstreetmap.org/copyright
- Elevation data (relief and contour lines): © Mapterhorn, https://mapterhorn.com/attribution
- Region borders: Organic Maps (data/borders), OpenStreetMap data under the ODbL, https://github.com/organicmaps/organicmaps
- Land polygons: osmdata.openstreetmap.de, © OpenStreetMap contributors, ODbL"

for TAG in $(cut -f1 <<< "$LIST" | sort -u); do
  FILES=()
  while IFS=$'\t' read -r t f; do
    [[ "$t" == "$TAG" ]] || continue
    [[ -f "$f" ]] || { echo "Missing package file: $f" >&2; exit 1; }
    (( $(stat -c%s "$f") <= MAX_BYTES )) || { echo "File exceeds the 2 GB limit: $f" >&2; exit 1; }
    FILES+=("$f")
  done <<< "$LIST"
  (( ${#FILES[@]} < 1000 )) || { echo "Release $TAG would get ${#FILES[@]} files (max 1000)" >&2; exit 1; }

  if ! gh release view "$TAG" >/dev/null 2>&1; then
    echo "Creating GitHub Release '$TAG'..."
    gh release create "$TAG" --title "Offline maps ($TAG)" --notes "$NOTES"
  else
    gh release edit "$TAG" --notes "$NOTES"
  fi

  # Resumable: files already on the release with the same size are skipped.
  declare -A HAVE=()
  while read -r name size; do
    [[ -n "$name" ]] && HAVE["$name"]=$size
  done < <(gh release view "$TAG" --json assets -q '.assets[] | "\(.name) \(.size)"')
  TODO=()
  for f in "${FILES[@]}"; do
    [[ "${HAVE[$(basename "$f")]:-}" == "$(stat -c%s "$f")" ]] || TODO+=("$f")
  done
  unset HAVE
  echo "$TAG: uploading ${#TODO[@]} of ${#FILES[@]} package files..."
  for (( i = 0; i < ${#TODO[@]}; i += 10 )); do
    gh release upload "$TAG" "${TODO[@]:i:10}" --clobber
    echo "  $(( i + 10 < ${#TODO[@]} ? i + 10 : ${#TODO[@]} ))/${#TODO[@]}"
  done
done

gh release upload "$MAIN" "$CATALOG" --clobber
echo "Done."
