#!/usr/bin/env bash
# Version 2: publishes output/v2/catalog.json and all regional packages in
# output/v2/packages/<region>/ to a GitHub Release (default tag: maps-v2).
#
# Requires: gh CLI logged in with push access to the repository.
# Usage: ./09_publish_v2.sh              -> publishes all built regions to tag "maps-v2"
#        ./09_publish_v2.sh maps-v2      -> explicit release tag
set -euo pipefail
cd "$(dirname "$0")"

TAG="${1:-maps-v2}"
CATALOG="output/v2/catalog.json"
PKG_DIR="output/v2/packages"
MAX_BYTES=$((2 * 1024 * 1024 * 1024 - 1))

[[ -f "$CATALOG" ]] || { echo "Missing $CATALOG (run 08_packages_v2.sh first)" >&2; exit 1; }
command -v gh >/dev/null || { echo "gh CLI is required" >&2; exit 1; }

ASSETS=("$CATALOG")
while IFS= read -r -d '' file; do
  size=$(stat -c%s "$file")
  if (( size > MAX_BYTES )); then
    echo "File exceeds GitHub Releases 2 GB limit: $file ($size bytes)" >&2
    exit 1
  fi
  ASSETS+=("$file")
done < <(find "$PKG_DIR" -mindepth 2 -maxdepth 2 -type f -print0 | sort -z)

if (( ${#ASSETS[@]} <= 1 )); then
  echo "No package files found in $PKG_DIR" >&2
  exit 1
fi

NOTES="Regional offline map packages for wtracker v2 (catalog version $(sed -n 's/.*"version": *"\([^"]*\)".*/\1/p' "$CATALOG" | head -n1)).

Data sources and licences:
- Base map, hiking routes and search index: © OpenStreetMap contributors, Open Database License (ODbL) 1.0, https://www.openstreetmap.org/copyright
- Elevation data (relief and contour lines): © Mapterhorn, https://mapterhorn.com/attribution
- Region borders: Organic Maps (data/borders), OpenStreetMap data under the ODbL, https://github.com/organicmaps/organicmaps
- Land polygons: osmdata.openstreetmap.de, © OpenStreetMap contributors, ODbL"

if ! gh release view "$TAG" >/dev/null 2>&1; then
  echo "Creating GitHub Release '$TAG'..."
  gh release create "$TAG" --title "Offline maps ($TAG)" --notes "$NOTES"
else
  gh release edit "$TAG" --notes "$NOTES"
fi

# Resumable: files already on the release with the same size are skipped. Uploads go in small
# batches, and catalog.json goes last so the app never sees regions whose files are missing.
declare -A HAVE=()
while read -r name size; do
  [[ -n "$name" ]] && HAVE["$name"]=$size
done < <(gh release view "$TAG" --json assets -q '.assets[] | "\(.name) \(.size)"')
TODO=()
for f in "${ASSETS[@]:1}"; do
  [[ "${HAVE[$(basename "$f")]:-}" == "$(stat -c%s "$f")" ]] || TODO+=("$f")
done
echo "Uploading ${#TODO[@]} of $(( ${#ASSETS[@]} - 1 )) package files to release '$TAG'..."
for (( i = 0; i < ${#TODO[@]}; i += 10 )); do
  gh release upload "$TAG" "${TODO[@]:i:10}" --clobber
  echo "  $(( i + 10 < ${#TODO[@]} ? i + 10 : ${#TODO[@]} ))/${#TODO[@]}"
done
gh release upload "$TAG" "$CATALOG" --clobber
echo "Done."
