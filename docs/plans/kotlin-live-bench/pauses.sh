#!/usr/bin/env bash
# Summarizes each safepoint log: how many stop-the-world pauses, how long the longest was and what it was.
cd "$(dirname "$0")/results"
for f in *-safepoint.log; do
  awk -v name="${f%-safepoint.log}" '
    /Safepoint "/ {
      match($0, /Safepoint "[^"]+"/); op = substr($0, RSTART + 11, RLENGTH - 12)
      match($0, /Total: [0-9]+ ns/); t = substr($0, RSTART + 7, RLENGTH - 10) / 1e6
      n++; sum += t
      if (t > 1) over1++
      if (t > 5) over5++
      if (t > max) { max = t; maxop = op }
    }
    END { printf "%-11s pauses=%4d  >1ms=%3d  >5ms=%3d  total=%7.1f ms  max=%6.2f ms (%s)\n", name, n, over1, over5, sum, max, maxop }
  ' "$f"
done
