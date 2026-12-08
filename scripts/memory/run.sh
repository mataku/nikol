#!/bin/bash
# Opens and closes tabs in a real Nikol window in cycles and writes the memory of its processes after each cycle (app/src/jvmTest/kotlin/io/github/mataku/nikol/memorywatch/).
# Usage: scripts/memory/run.sh <report.json> [Gradle arguments...]
set -euo pipefail
cd "$(dirname "$0")/../.."

if [ $# -lt 1 ]; then
  echo "usage: $0 <report.json> [Gradle arguments...]" >&2
  exit 2
fi
mkdir -p "$(dirname "$1")"
report=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
shift

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# More than a terminal's 10 MB of scrollback, in the three kinds of output the benchmark uses.
./gradlew -q "$@" :app:writeBenchFiles --args="'$work/bench'"
for part in ascii:8388608 japanese:4194304 sgr:4194304; do
  head -c "${part#*:}" "$work/bench/${part%%:*}.txt"
  printf '\033[0m\n'
done >"$work/workload.txt"
rm -rf "$work/bench"

# An empty config folder, so that the user's settings and lenses do not change what is measured.
mkdir -p "$work/config"
export XDG_CONFIG_HOME="$work/config"

status=0
./gradlew -q "$@" :app:runMemoryWatch --args="'$work/workload.txt' '$report'" | tee "$work/output" || status=$?

# The server is started to outlive the app; one left after the run would be measured again by the next.
server=$(sed -n 's/^nikol-memory terminal-server \([0-9][0-9]*\)$/\1/p' "$work/output" | tail -1)
# Only while the pid still names that server: it ends by itself once no app and no terminal is left, and its pid may have gone to another process.
if [ -n "$server" ] && ps -p "$server" -o comm= | grep -q 'nikol-terminal-server'; then kill "$server" 2>/dev/null || true; fi

exit $status
