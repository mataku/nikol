#!/bin/sh
set -eu

VERSION=1.0.2
SHA256=15477209ce86ad1c944f217e925c84acf796ecc51aba7a935aaa1a7769890bd6
ZIP="ghostty-vt-$VERSION.xcframework.zip"
URL="https://release.files.ghostty.org/libghostty-vt/$VERSION/$ZIP"
SLICE=ghostty-vt.xcframework/macos-arm64_x86_64

NATIVE="$(cd "$(dirname "$0")/.." && pwd)/native"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

if [ ! -f "$NATIVE/vt/$SLICE/libghostty-vt.a" ]; then
  echo "Downloading $URL"
  curl -fsSL -o "$WORK/$ZIP" "$URL"
  echo "$SHA256  $WORK/$ZIP" | shasum -a 256 -c -
  mkdir "$WORK/vt"
  unzip -q "$WORK/$ZIP" -d "$WORK/vt"
  mkdir -p "$NATIVE"
  rm -rf "$NATIVE/vt"
  mv "$WORK/vt" "$NATIVE/vt"
fi

clang -dynamiclib -arch arm64 \
  -Wl,-force_load,"$NATIVE/vt/$SLICE/libghostty-vt.a" \
  -install_name @rpath/libghostty-vt.1.dylib \
  -o "$NATIVE/libghostty-vt.1.dylib"
clang -O2 -arch arm64 -o "$NATIVE/ctty" "$NATIVE/ctty.c"
echo "$VERSION $(shasum -a 256 "$NATIVE/ctty.c" | cut -d " " -f 1)" > "$NATIVE/stamp"
echo "Built $NATIVE/libghostty-vt.1.dylib and $NATIVE/ctty"
