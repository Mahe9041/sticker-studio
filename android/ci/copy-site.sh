#!/bin/sh
# Copies the built site into the app. Run `npm run build` first (without BASE_PATH: the app serves the site from /).
set -eu
root=$(cd "$(dirname "$0")/../.." && pwd)
from="$root/${1:-apps/web/dist}"
to="$root/android/app/src/main/assets/www"
[ -f "$from/index.html" ] || { echo "No site in $from. Run: npm run build" >&2; exit 1; }
grep -q 'src="/assets/' "$from/index.html" || { echo "The site was built for another address. Build it without BASE_PATH." >&2; exit 1; }
rm -rf "$to"
mkdir -p "$to"
cp -R "$from/." "$to/"
rm -f "$to/sw.js" "$to/_headers" # web hosting only
echo "Copied $(find "$to" -type f | wc -l) files"
