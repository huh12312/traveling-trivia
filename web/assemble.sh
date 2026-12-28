#!/bin/sh
# Puts together the site that GitHub Pages serves: web/, with the TV page's own files beside web/cast/index.html.
# There is one copy of those, in core/src/main/resources/tvpage/tv. make-a-theme.html is made from docs/MAKE_A_THEME.md.
#
#   web/assemble.sh <output folder>
set -eu
out=${1:?usage: web/assemble.sh <output folder>}
root=$(cd "$(dirname "$0")/.." && pwd)
mkdir -p "$out/cast/tv"
cp "$root/web/index.html" "$root/web/privacy.html" "$out/"
python3 "$root/web/guide.py" "$root/docs/MAKE_A_THEME.md" "$out/make-a-theme.html"
cp "$root/web/cast/index.html" "$root/web/cast/cast.js" "$out/cast/"
for file in render.js sound.js tv.css logo.jpg oxanium.ttf atkinson_hyperlegible_next.ttf; do
  cp "$root/core/src/main/resources/tvpage/tv/$file" "$out/cast/tv/"
done
