#!/bin/sh
# Makes every picture derived from the logo out of the owner's artwork, docs/brand/traveling-trivia-logo.png.
# Needs ImageMagick 7 with WebP. Run it from anywhere, then commit what it changes:
#
#   tools/make_logo.sh
#
# The artwork is a neon frame on black, 1254 px square. Its frame runs from 19 to 1235 px across and from 20 to 1216 px down,
# with corners of about 215 px. Outside the frame there is only glow, so there black becomes transparent and the logo can sit
# on any dark or light ground. The mask below stays a few pixels inside the frame's outer edge: any wider and black shows as a band under it.
set -eu
root=$(cd "$(dirname "$0")/.." && pwd)
art=$root/docs/brand/traveling-trivia-logo.png
app=$root/app/src/main/res
tv=$root/core/src/main/resources/tvpage/tv
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# --- the logo on a transparent ground ---
# How opaque the glow is: its brightest channel, faded out before the edge of the picture so that no square shows.
magick -size 1254x1254 xc:black -fill white -draw 'rectangle 10,10 1243,1243' -blur 0x5 -alpha off "$work/fade.png"
magick "$art" -separate -evaluate-sequence Max "$work/light.png"
magick "$work/light.png" "$work/fade.png" -compose Multiply -composite "$work/glow.png"
magick -size 1254x1254 xc:black -fill white -draw 'roundrectangle 22,23 1232,1214 212,212' -alpha off "$work/frame.png"
magick "$work/glow.png" "$work/frame.png" -compose Lighten -composite "$work/alpha.png"
# The glow at full strength (colour divided by opacity); inside the frame the artwork as it is.
magick "$art" "$work/light.png" -compose DivideSrc -composite "$work/bright.png"
magick "$work/bright.png" \( "$art" "$work/frame.png" -alpha off -compose CopyOpacity -composite \) -compose Over -composite "$work/colour.png"
magick "$work/colour.png" "$work/alpha.png" -alpha off -compose CopyOpacity -composite "$work/logo.png"

# webp <px> <quality> <in> <out>
webp() { magick "$3" -filter Lanczos -resize "$1x$1" -strip -quality "$2" -define webp:method=6 -define webp:alpha-quality=90 "$4"; }

# --- in the app: Home and About, at most 200 dp ---
mkdir -p "$app/drawable-nodpi"
webp 640 86 "$work/logo.png" "$app/drawable-nodpi/logo.webp"

# --- launcher icon ---
# An adaptive icon is 108 dp wide and only the middle 66 dp circle is safe from every mask. A frame of 52 dp has its corners
# just inside that circle, so the whole artwork is scaled to 52 * 1254 / 1216 = 53.6 dp of the 108.
magick "$work/logo.png" -filter Lanczos -resize 1254x1254 -background none -gravity center -extent 2526x2526 "$work/foreground.png"
# Icons for whatever still reads plain bitmaps: the frame is the shape, or sits in a circle of the artwork's own ground.
magick "$work/logo.png" -gravity center -crop 1238x1238+0+0 +repage "$work/square.png"
magick -size 1560x1560 xc:none -fill '#00040C' -draw 'circle 780,780 780,2' "$work/logo.png" -gravity center -compose Over -composite "$work/round.png"
for density in mdpi:1 hdpi:1.5 xhdpi:2 xxhdpi:3 xxxhdpi:4; do
  dir=$app/mipmap-${density%%:*}
  mkdir -p "$dir"
  size() { awk "BEGIN { print $1 * ${density##*:} }"; }
  webp "$(size 108)" 92 "$work/foreground.png" "$dir/ic_launcher_foreground.webp"
  webp "$(size 48)" 90 "$work/square.png" "$dir/ic_launcher.webp"
  webp "$(size 48)" 90 "$work/round.png" "$dir/ic_launcher_round.webp"
done

# --- on a TV ---
# JPEG, which every browser in a TV can read, cut off at the frame; tv.css rounds the corners and adds the glow.
magick "$art" -crop 1216x1216+19+19 +repage -filter Lanczos -resize 560x560 -strip -quality 84 "$tv/logo.jpg"

# --- in the README and on the web page ---
webp 480 86 "$work/logo.png" "$root/docs/brand/logo.webp"
