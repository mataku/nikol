#!/bin/sh
# Unpacks <dir>/nikol-<platform>.tar.gz, as scripts/package-cli.sh writes it, and runs the command in it as a user's CI would: elsewhere, without the app.
set -eu
usage="usage: check-cli-archive.sh (macos-arm64 | linux-x64) <dir>"
name="nikol-${1:?$usage}"
dir="$(CDPATH='' cd -- "${2:?$usage}" && pwd)"
cd "$(dirname "$0")/.."

(cd "$dir" && shasum -a 256 -c "$name.tar.gz.sha256")
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
tar -xzf "$dir/$name.tar.gz" -C "$work"
"$work/$name/nikol" --help
# The tag of a release comes from cli/version, so a command that names another version would be published under the wrong one.
version="$("$work/$name/nikol" --version)"
if [ "$version" != "nikol $(cat cli/version)" ]; then
  echo "The command says '$version', and cli/version holds $(cat cli/version)." >&2
  exit 1
fi
"$work/$name/nikol" lens lint examples/lenses
