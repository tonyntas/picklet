#!/bin/sh
# Builds Browser-tests.html and runs it in headless Chrome, printing the GLIMPSE PASS line or the failure.
set -eu
cd "$(dirname "$0")/.."
node tests/preview.cjs --test
chrome="${CHROME:-/Applications/Google Chrome.app/Contents/MacOS/Google Chrome}"
profile="$(mktemp -d)"
output="$(mktemp)"
trap 'rm -rf "$profile" "$output"' EXIT
"$chrome" --headless=new --disable-gpu --autoplay-policy=no-user-gesture-required --enable-logging=stderr --v=0 \
  --user-data-dir="$profile" "file://$PWD/Browser-tests.html" >"$output" 2>&1 &
browser=$!
for _ in $(seq 1 60); do
  if grep -qE 'GLIMPSE (PASS|FAIL)' "$output"; then break; fi
  sleep 1
done
kill "$browser" 2>/dev/null || true
result="$(grep -oE 'GLIMPSE PASS [0-9]+|GLIMPSE FAIL [^"]*' "$output" | head -1)"
echo "${result:-NO RESULT}"
case "$result" in "GLIMPSE PASS"*) exit 0 ;; *) exit 1 ;; esac
