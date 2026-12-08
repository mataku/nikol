#!/bin/bash
# Prints a Markdown table of memory watch reports side by side: each value at the last cycle, and in brackets how much it grew from the second.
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

# From the second cycle rather than the first, which carries the warm-up.
cell() {
  jq -r --arg field "$1" '
    def mib: if . == null then null else (. / 1048576 * 10 | round / 10) end;
    def value: if $field == "lens" then (.lensServerFootprints | map(. // 0) | add | mib)
      elif $field == "appThreads" or $field == "appDescriptors" then .[$field]
      else .[$field] | mib end;
    def signed: if . >= 0 then "+\(.)" else tostring end;
    if .error != null or (.cycles | length) < 2 then "-"
    else (.cycles[-1] | value) as $last | (.cycles[1] | value) as $second
      | if $last == null then "-"
        elif $second == null then "\($last)"
        else "\($last) (\(($last - $second) * 10 | round / 10 | signed))" end
    end' "$2"
}

printf '| |'
for label in "${labels[@]}"; do printf ' %s |' "$label"; done
printf '\n|---|'
for _ in "${labels[@]}"; do printf -- '---|'; done
printf '\n'
for row in "App heap after GC (MiB)=appHeap" "App (MiB)=appFootprint" "Terminal server (MiB)=terminalServerFootprint" \
  "Lens servers (MiB)=lens" "App threads=appThreads" "App descriptors=appDescriptors"; do
  printf '| %s |' "${row%%=*}"
  for report in "${reports[@]}"; do printf ' %s |' "$(cell "${row#*=}" "$report")"; done
  printf '\n'
done
