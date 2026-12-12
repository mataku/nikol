#!/bin/bash
# Runs scripts/bench/run.sh in a throwaway Nikol window with no keyboard, as on CI, and writes its result file for :app:checkBench.
# The window and the tab are the ones NIKOL_COMMAND gives `./gradlew run`; the app quits once run.sh ends, which ends its only tab.
# Usage: scripts/bench/ci.sh <result.txt> [Gradle arguments...]
set -euo pipefail
cd "$(dirname "$0")/../.."

if [ $# -lt 1 ]; then
  echo "usage: $0 <result.txt> [Gradle arguments...]" >&2
  exit 2
fi
mkdir -p "$(dirname "$1")"
result=$(cd "$(dirname "$1")" && pwd)/$(basename "$1")
shift
rm -f "$result"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

./gradlew -q "$@" :app:writeBenchFiles --args="'$work/bench'"

# An empty config folder, so that the user's settings, font and lenses do not change the grid or what is drawn.
mkdir -p "$work/config"
export XDG_CONFIG_HOME="$work/config"

# Quoted for the zsh that runs the command, since the paths may hold spaces; the replacement is held in a variable, as macOS's bash 3.2 keeps quotes written inside one.
quote() {
  local escaped="'\\''"
  printf "'%s'" "${1//\'/$escaped}"
}
export NIKOL_COMMAND="$(quote "$PWD/scripts/bench/run.sh") $(quote "$work/bench") $(quote "$result")"
# With a copy of the terminal server of its own: the app quits without keeping programs, and with run's server it would end those a run of this checkout kept.
status=0
./gradlew -q "$@" -PbenchTerminalServer :app:run || status=$?

# The result decides, not how the app exited: a crash on the way out after the last cat leaves a complete result.
if ! grep -q '^size-after ' "$result" 2>/dev/null; then
  echo "the benchmark did not finish: $result has no size-after line" >&2
  exit 1
fi
if [ "$status" -ne 0 ]; then echo "warning: the app exited with $status after the benchmark finished" >&2; fi
