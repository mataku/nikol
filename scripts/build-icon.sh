#!/bin/zsh -f
# Renders packaging/nikol.svg into packaging/nikol.icns. Needs Google Chrome and the Xcode command line tools.
# Images of 256 px and less come from packaging/nikol-small.svg, which leaves out the chevron: below 44 px it shows as a blur, and up to 128 px it looks cramped next to the two panes.
# The limit is 256 rather than 128 because the Dock draws a 38 pt tile from a larger image than the 128 px one IconServices picks for that size.
# Chrome draws the SVG because the other renderers on macOS fail it: NSImage drops the blur filters and gradients, and Quick Look fills the transparent corners with white.
set -eu
root=${0:A:h:h}
chrome="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
small_max=256
work=$(mktemp -d)
trap 'rm -rf $work' EXIT
cp $root/packaging/nikol.svg $work/full.svg
cp $root/packaging/nikol-small.svg $work/small.svg
mkdir $work/nikol.iconset

render() {
  local source=$1 size=$2 output=$3
  print "<!doctype html><style>html,body{margin:0;background:transparent}img{display:block;width:${size}px;height:${size}px}</style><img src=$source.svg>" > $work/page.html
  $chrome --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --default-background-color=00000000 \
    --window-size=$size,$size --user-data-dir=$work/profile --screenshot=$output "file://$work/page.html" > /dev/null 2>&1
}

icon() {
  local size=$1 name=$2
  if (( size <= small_max )); then render small $size $work/nikol.iconset/$name; else render full $size $work/nikol.iconset/$name; fi
}

for size in 16 32 128 256 512; do
  icon $size icon_${size}x${size}.png
  icon $((size * 2)) icon_${size}x${size}@2x.png
done
iconutil -c icns -o $root/packaging/nikol.icns $work/nikol.iconset
print "wrote $root/packaging/nikol.icns"
