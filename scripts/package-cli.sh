#!/bin/sh
# Packs the nikol command into <out>/nikol-<platform>.tar.gz with the notices its libraries' licenses ask for, and writes the archive's SHA-256 beside it.
# The binary is the one ./gradlew :cli:linkReleaseExecutable<Target> links, unless NIKOL_CLI names another.
set -eu
cd "$(dirname "$0")/.."
usage="usage: package-cli.sh (macos-arm64 | linux-x64) <out-dir>"
case "${1:?$usage}" in
  macos-arm64) target=macosArm64 ;;
  linux-x64) target=linuxX64 ;;
  *) echo "$usage" >&2; exit 2 ;;
esac
out="${2:?$usage}"
binary="${NIKOL_CLI:-cli/build/bin/$target/releaseExecutable/nikol.kexe}"
texts=app/src/jvmMain/resources/acknowledgements
name="nikol-$1"

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
mkdir -p "$out" "$work/$name"
cp "$binary" "$work/$name/nikol"
chmod 755 "$work/$name/nikol"
cp LICENSE "$work/$name/LICENSE"

# The app shows these in its About window; the command alone has no window, so they travel as a file.
# Listed by hand, as native.json is: update it when the libraries cli/ links change (docs/development/licenses.md).
{
  echo "The nikol command contains the following libraries."
  echo
  echo "Under the Apache License 2.0, whose text is at the end:"
  echo "  Kotlin Standard Library (https://kotlinlang.org)"
  echo "  kotlinx.coroutines (https://github.com/Kotlin/kotlinx.coroutines)"
  echo "  kotlinx.serialization (https://github.com/Kotlin/kotlinx.serialization)"
  echo "  kotlinx.atomicfu (https://github.com/Kotlin/kotlinx-atomicfu)"
  echo "  quickjs-kt (https://github.com/dokar3/quickjs-kt)"
  for entry in "QuickJS (https://bellard.org/quickjs/):quickjs" "c-vector (https://github.com/eteran/c-vector):c-vector" "Apache License 2.0:../texts/Apache-2.0"; do
    printf '\n%s\n\n%s\n\n' "----------------------------------------" "${entry%:*}"
    cat "$texts/native/${entry##*:}.txt"
  done
} > "$work/$name/THIRD-PARTY-NOTICES.txt"

# COPYFILE_DISABLE keeps macOS tar from adding ._ files for extended attributes.
COPYFILE_DISABLE=1 tar -czf "$out/$name.tar.gz" -C "$work" "$name"
(cd "$out" && shasum -a 256 "$name.tar.gz" > "$name.tar.gz.sha256")
echo "Wrote $out/$name.tar.gz"
