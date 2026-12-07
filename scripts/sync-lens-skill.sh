#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
test -f scripts/sync-lens-skill.sh
skill=plugins/nikol/skills/nikol-lens
# Every page of the guide but README.md, its table of contents for people: SKILL.md is the agent's, so that an agent reads only the pages its lens needs.
rm -rf "$skill/references"
mkdir -p "$skill/references"
# Only tracked files, as with the examples below, so that a local note or a link in docs/lenses/ is never shipped.
git ls-files 'docs/lenses/*.md' | while IFS= read -r page; do
  [ "$(basename "$page")" = README.md ] || cp "$page" "$skill/references/"
done
rm -rf "$skill/examples"
# Only tracked files, so that a local node_modules, .DS_Store or note in examples/ is never shipped in the plugin.
git ls-files examples/lenses | while IFS= read -r path; do
  mkdir -p "$skill/$(dirname "$path")"
  cp "$path" "$skill/$path"
done
