#!/usr/bin/env bash
set -euo pipefail
dir="${1:?usage: sync-dataset.sh <target-dir>}"
url="https://github.com/aayushmishra321/leetcode-company-wise-problems.git"
if [ -d "$dir/.git" ]; then git -C "$dir" pull --ff-only; else git clone --depth 1 "$url" "$dir"; fi
git -C "$dir" log -1 --format='dataset commit %H (%cI)'
