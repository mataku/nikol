#!/bin/sh
set -eu

VERSION=1.0.2
SHA256=15477209ce86ad1c944f217e925c84acf796ecc51aba7a935aaa1a7769890bd6
ZIP="ghostty-vt-$VERSION.xcframework.zip"
URL="https://release.files.ghostty.org/libghostty-vt/$VERSION/$ZIP"
SLICE=ghostty-vt.xcframework/macos-arm64_x86_64

# No release has a library for Linux, so it is built from the source, with the Zig that release asks for.
LINUX_URL="https://release.files.ghostty.org/libghostty-vt/$VERSION"
LINUX_SOURCE_SHA256=1dcafa8a3357f3a6bbf4f2696e61de611400c5469518716793dfffd35f008b3e
LINUX_DEPS_SHA256=c56156dbea82fdf71f13bf0d704cdf4393b6a04208d7f9691e0d7f60c7f9ca4d
ZIG=zig-x86_64-linux-0.17.0
ZIG_URL="https://ziglang.org/download/0.17.0/$ZIG.tar.xz"
ZIG_SHA256=1cbe9df9f27e6b78d14ccbca43b6703a404ef79ef1c463de901d7f088d4e2026
# The last number goes up with any change to the pins above or to the flags of the build below, which a checkout that has the library would not notice.
LINUX_SLICE="linux-x86_64-$VERSION-1"

NATIVE="$(cd "$(dirname "$0")/.." && pwd)/native"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
# Without them, dash skips the line above when a signal ends the script.
trap 'exit 130' INT
trap 'exit 143' TERM

command -v shasum > /dev/null || { echo "shasum is missing" >&2; exit 1; }

# download <url> <sha256> <file>
download() {
  echo "Downloading $1"
  curl -fsSL -o "$3" "$1"
  echo "$2  $3" | shasum -a 256 -c -
}

build_linux() {
  if [ ! -d "$NATIVE/vt/$LINUX_SLICE" ]; then
    download "$LINUX_URL/libghostty-vt-$VERSION.tar.gz" "$LINUX_SOURCE_SHA256" "$WORK/source.tar.gz"
    download "$LINUX_URL/libghostty-vt-$VERSION-deps.tar.gz" "$LINUX_DEPS_SHA256" "$WORK/deps.tar.gz"
    download "$ZIG_URL" "$ZIG_SHA256" "$WORK/zig.tar.xz"
    tar -xzf "$WORK/source.tar.gz" -C "$WORK"
    tar -xzf "$WORK/deps.tar.gz" -C "$WORK"
    tar -xJf "$WORK/zig.tar.xz" -C "$WORK"
    echo "Building libghostty-vt, which takes a few minutes"
    # An old glibc, since Kotlin/Native links the terminal server against 2.19 and the default asks for functions newer than that.
    (cd "$WORK/libghostty-vt-$VERSION" && ZIG_GLOBAL_CACHE_DIR="$WORK/zig-cache" "$WORK/$ZIG/zig" build \
      -Demit-lib-vt -Doptimize=ReleaseFast -Dtarget=x86_64-linux-gnu.2.17 -Dcpu=baseline \
      --system "$WORK/libghostty-vt-$VERSION-deps" --prefix "$WORK/linux")
    mkdir -p "$NATIVE/vt"
    # Renamed once it is all there: the move out of the temporary folder is a copy, which can be interrupted.
    rm -rf "$NATIVE/vt/partial"
    mv "$WORK/linux" "$NATIVE/vt/partial"
    mv "$NATIVE/vt/partial" "$NATIVE/vt/$LINUX_SLICE"
  fi

  # Not written over the old file, which the tests of a worktree may have loaded.
  cp -L "$NATIVE/vt/$LINUX_SLICE/lib/libghostty-vt.so.1" "$NATIVE/vt/new.so.1"
  mv -f "$NATIVE/vt/new.so.1" "$NATIVE/libghostty-vt.so.1"
  cc -O2 -o "$NATIVE/ctty" "$NATIVE/ctty.c"
}

build_macos() {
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
  clang -dynamiclib -O2 -arch arm64 -fobjc-arc -mmacosx-version-min=26.0 \
    -framework AppKit -framework WebKit \
    -install_name @rpath/libnikol-webview.dylib \
    -o "$NATIVE/libnikol-webview.dylib" "$NATIVE/webview.m"
}

case "$(uname -s)-$(uname -m)" in
  Darwin-*) build_macos ;;
  Linux-x86_64) build_linux ;;
  *) echo "The native files are built on macOS and x86-64 Linux only" >&2; exit 1 ;;
esac
echo "$VERSION $(shasum -a 256 "$NATIVE/ctty.c" | cut -d " " -f 1) $(shasum -a 256 "$NATIVE/webview.m" | cut -d " " -f 1)" > "$NATIVE/stamp"
echo "Built the files in $NATIVE"
