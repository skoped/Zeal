#!/bin/sh
# Host tests for the GSI .vrom box CLI and format. Needs only python3.
set -e
here="$(cd "$(dirname "$0")" && pwd)"
repo="$(cd "$here/../../../../../.." && pwd)"
python3 "$here/test_gsi_box.py" "$repo"
