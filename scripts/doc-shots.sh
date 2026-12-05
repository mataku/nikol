#!/bin/bash
# Captures the scenes of the doc-shots app (app/src/jvmTest/kotlin/io/github/mataku/nikol/docshots/) into docs/images/, one window each.
# Usage: scripts/doc-shots.sh [scene...]; without scenes it captures all of them.
set -euo pipefail
cd "$(dirname "$0")/.."

scenes=("$@")
all=(hero orchestration lenses)
if [ ${#scenes[@]} -eq 0 ]; then scenes=("${all[@]}"); fi
for scene in "${scenes[@]}"; do
  known=0
  for name in "${all[@]}"; do [ "$scene" = "$name" ] && known=1; done
  if [ $known -eq 0 ]; then
    echo "unknown scene: $scene (one of: ${all[*]})" >&2
    exit 2
  fi
done

if ! command -v pngquant >/dev/null; then
  echo "pngquant is missing: brew install pngquant" >&2
  exit 1
fi

out=docs/images
mkdir -p "$out"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

finder=build/doc-shots/window-id
if [ ! -x "$finder" ] || [ scripts/doc-shots/window-id.swift -nt "$finder" ]; then
  mkdir -p build/doc-shots
  swiftc -O -o "$finder" scripts/doc-shots/window-id.swift
fi

# Built once here, so that each scene below only starts the app.
./gradlew -q :app:compileTestKotlinJvm :app:prepareRunBundle

for scene in "${scenes[@]}"; do
  done_file="$work/$scene.done"
  log="$work/$scene.log"
  ./gradlew -q :app:runDocShots --args="$scene $done_file" >"$log" 2>&1 &
  gradle=$!
  pid=""
  for _ in $(seq 1 600); do
    pid=$(sed -n 's/^nikol-doc-shots ready \([0-9][0-9]*\)$/\1/p' "$log")
    if [ -n "$pid" ] || ! kill -0 "$gradle" 2>/dev/null; then break; fi
    sleep 0.2
  done
  if [ -z "$pid" ]; then
    echo "$scene: the app did not get ready; its output:" >&2
    cat "$log" >&2
    touch "$done_file"
    wait "$gradle" || true
    exit 1
  fi
  raw="$work/$scene.png"
  captured=0
  if window=$("$finder" "$pid") && screencapture -x -l"$window" "$raw"; then captured=1; fi
  touch "$done_file"
  wait "$gradle" || true
  if [ $captured -eq 0 ]; then
    echo "$scene: could not capture the window. Allow the app that runs this script (Terminal, nikol, ...) under System Settings > Privacy & Security > Screen & System Audio Recording, then run it again." >&2
    exit 1
  fi
  # Kept with its metadata when not compressed: screencapture writes only the color profile and the resolution, and the colors need the profile.
  # pngquant exits with 99 and writes nothing when it cannot keep the lower quality bound; the picture then stays as captured.
  status=0
  pngquant --quality=80-95 --speed 1 --strip --force --output "$out/$scene.png" "$raw" || status=$?
  if [ $status -eq 99 ]; then
    cp "$raw" "$out/$scene.png"
    echo "$scene: kept as captured, since compressing it would lose too much" >&2
  elif [ $status -ne 0 ]; then
    exit $status
  fi
  echo "$out/$scene.png"
done
