#!/bin/bash
# Prints a Markdown table of scripts/bench/run.sh results side by side: the median seconds of each cat, and the grid it was measured at.
# Usage: scripts/bench/compare.sh <label>=<result.txt>... (this run first, then the earlier ones)
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "usage: $0 <label>=<result.txt>..." >&2
  exit 2
fi

labels=()
results=()
for pair in "$@"; do
  labels+=("${pair%%=*}")
  results+=("${pair#*=}")
done

# The median, as :app:checkBench takes it, so that one run slowed by something else on the runner does not decide.
median() {
  awk -v name="$1" '$1 == name && NF == 3 { print $3 }' "$2" | sort -n |
    awk '{ v[NR] = $1 } END { if (NR == 0) print "-"; else if (NR % 2) printf "%.3f\n", v[(NR + 1) / 2]; else printf "%.3f\n", (v[NR / 2] + v[NR / 2 + 1]) / 2 }'
}

# Both grids when the window changed during the run, whose times then do not compare.
grid() {
  awk '$1 == "size" { before = $3 "x" $2 } $1 == "size-after" { after = $3 "x" $2 }
    END { if (before == "") print "-"; else if (after != "" && after != before) print before " then " after; else print before }' "$1"
}

printf '| |'
for label in "${labels[@]}"; do printf ' %s |' "$label"; done
printf '\n|---|'
for _ in "${labels[@]}"; do printf -- '---|'; done
printf '\n'
for name in ascii japanese sgr; do
  printf '| cat %s (s) |' "$name"
  for result in "${results[@]}"; do printf ' %s |' "$(median "$name" "$result")"; done
  printf '\n'
done
printf '| Grid (cols x rows) |'
for result in "${results[@]}"; do printf ' %s |' "$(grid "$result")"; done
printf '\n'
