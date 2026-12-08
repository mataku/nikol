#!/bin/bash
# Prints two Markdown tables of memory watch reports side by side: each value at the last cycle, and how much it grew within its run.
# Usage: scripts/memory/compare.sh <label>=<report.json>... (this run first, then the earlier ones)
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "usage: $0 <label>=<report.json>..." >&2
  exit 2
fi

labels=()
reports=()
for pair in "$@"; do
  labels+=("${pair%%=*}")
  reports+=("${pair#*=}")
done

# One value of a report: at the last cycle, or how much it grew from the second, which leaves out the warm-up of the first.
cell() {
  jq -r --arg field "$1" --arg kind "$2" '
    def mib: if . == null then null else (. / 1048576 * 10 | round / 10) end;
    def value: if $field == "lens" then (.lensServerFootprints | map(. // 0) | add | mib)
      elif $field == "appThreads" or $field == "appDescriptors" then .[$field]
      else .[$field] | mib end;
    def signed: if . >= 0 then "+\(.)" else tostring end;
    if .error != null or (.cycles | length) < 2 then "-"
    else (.cycles[-1] | value) as $last | (.cycles[1] | value) as $second
      | if $kind == "last" then ($last // "-" | tostring)
        elif $last == null or $second == null then "-"
        else (($last - $second) * 10 | round / 10 | signed) end
    end' "$3"
}

table() {
  printf '| |'
  for label in "${labels[@]}"; do printf ' %s |' "$label"; done
  printf '\n|---|'
  for _ in "${labels[@]}"; do printf -- '---|'; done
  printf '\n'
  for row in "App heap after GC (MiB)=appHeap" "App (MiB)=appFootprint" "Terminal server (MiB)=terminalServerFootprint" \
    "Lens servers (MiB)=lens" "App threads=appThreads" "App descriptors=appDescriptors"; do
    printf '| %s |' "${row%%=*}"
    for report in "${reports[@]}"; do printf ' %s |' "$(cell "${row#*=}" "$1" "$report")"; done
    printf '\n'
  done
}

echo "At the last cycle, to compare the runs with each other:"
echo
table last
echo
echo "Growth within each run, from the second cycle to the last; a leak keeps growing here run after run:"
echo
table growth
