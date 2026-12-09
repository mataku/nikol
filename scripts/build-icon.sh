#!/bin/zsh -f
# Renders packaging/nikol.svg into packaging/nikol.icns, app/src/jvmMain/resources/icon/nikol.png, the image the About window shows, and the site's favicons in site/src/wasmJsMain/resources. Needs Google Chrome and the Xcode command line tools.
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

# The app icon keeps the transparent margin of the macOS icon grid, which would leave a favicon a size smaller than other sites' in a browser tab.
# Nothing is drawn outside the body (everything is clipped to it), so cropping the view box to the body loses nothing.
site=$root/site/src/wasmJsMain/resources
sed -e 's/width="1024" height="1024" viewBox="0 0 1024 1024"/width="824" height="824" viewBox="100 100 824 824"/' $work/nikol.svg > $work/favicon.svg
grep -q 'viewBox="100 100 824 824"' $work/favicon.svg
cp $work/favicon.svg $site/favicon.svg
print "wrote $site/favicon.svg"
# 64 px keeps the 32 px favicon of a Retina display sharp.
render favicon 64 $site/favicon.png
print "wrote $site/favicon.png"
# iOS fills a transparent pixel with black and rounds the corners itself, so the home screen icon is a square without corners or the outline.
sed -e 's/rx="185"/rx="0"/g' -e '/stroke-opacity="0.14"/d' $work/favicon.svg > $work/touch.svg
! grep -q -e 'rx="185"' -e 'stroke-opacity="0.14"' $work/touch.svg
render touch 180 $site/apple-touch-icon.png
print "wrote $site/apple-touch-icon.png"

# IconFilesTest fails while this differs from the SVG's hash, which is how a change of the SVG without a run of this script is noticed.
# Of the copy the icons were drawn from, so that an edit during the run is noticed too.
shasum -a 256 < $work/nikol.svg | cut -d' ' -f1 > $root/packaging/nikol.svg.sha256
print "wrote $root/packaging/nikol.svg.sha256"
