# Shared helpers for data-pipeline scripts (sourced, not executed directly).

# Read a simple "key: value" from config.yaml (first match, quotes and CR stripped).
cfg() {
  grep -E "^[[:space:]]*$1:" config.yaml | head -n1 | sed -E "s/^[^:]*:[[:space:]]*//; s/[[:space:]]+#.*$//; s/\"//g; s/\r//g"
}

# Locate the pmtiles CLI: native binary in PATH or data-pipeline/tools/, or Windows .exe (works on Git Bash and WSL).
find_pmtiles() {
  if command -v pmtiles >/dev/null; then
    echo "pmtiles"
  elif [[ -x tools/pmtiles ]]; then
    echo "tools/pmtiles"
  elif [[ -x tools/pmtiles.exe || -f tools/pmtiles.exe ]]; then
    echo "tools/pmtiles.exe"
  else
    echo "pmtiles not found. Download it from https://github.com/protomaps/go-pmtiles/releases into data-pipeline/tools/" >&2
    exit 1
  fi
}
