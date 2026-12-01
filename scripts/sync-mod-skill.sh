#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
test -f scripts/sync-mod-skill.sh
skill=plugins/nikol/skills/nikol-mod
mkdir -p "$skill/references"
cp docs/mods/README.md "$skill/references/mods.md"
rm -rf "$skill/examples"
# Only tracked files, so that a local node_modules, .DS_Store or note in examples/ is never shipped in the plugin.
git ls-files examples/mods | while IFS= read -r path; do
  mkdir -p "$skill/$(dirname "$path")"
  cp "$path" "$skill/$path"
done
