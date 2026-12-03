#!/bin/zsh -f
# Renders packaging/nikol.svg into packaging/nikol.icns and app/src/jvmMain/resources/icon/nikol.png, the image the About window shows. Needs Google Chrome and the Xcode command line tools.
# Chrome draws the SVG because the other renderers on macOS fail it: NSImage drops the blur filters and gradients, and Quick Look fills the transparent corners with white.
set -eu
root=${0:A:h:h}
chrome="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
work=$(mktemp -d)
trap 'rm -rf $work' EXIT
cp $root/packaging/nikol.svg $work/nikol.svg
mkdir $work/nikol.iconset

render() {
  local source=$1 size=$2 output=$3
  print "<!doctype html><style>html,body{margin:0;background:transparent}img{display:block;width:${size}px;height:${size}px}</style><img src=$source.svg>" > $work/page.html
  $chrome --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --default-background-color=00000000 \
    --window-size=$size,$size --user-data-dir=$work/profile --screenshot=$output "file://$work/page.html" > /dev/null 2>&1
}

for size in 16 32 128 256 512; do
  render nikol $size $work/nikol.iconset/icon_${size}x${size}.png
  render nikol $((size * 2)) $work/nikol.iconset/icon_${size}x${size}@2x.png
done
iconutil -c icns -o $root/packaging/nikol.icns $work/nikol.iconset
print "wrote $root/packaging/nikol.icns"
# The About window shows the icon at 64 pt, so the 128 px image stays sharp on Retina displays.
mkdir -p $root/app/src/jvmMain/resources/icon
cp $work/nikol.iconset/icon_128x128.png $root/app/src/jvmMain/resources/icon/nikol.png
print "wrote $root/app/src/jvmMain/resources/icon/nikol.png"
