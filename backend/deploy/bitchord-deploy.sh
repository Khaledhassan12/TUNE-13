#!/usr/bin/env bash
# Pulls main and rebuilds. The GitHub deploy key is pinned to this script
# (forced command), so a leaked key can do nothing but redeploy main.
set -euo pipefail
SRC=/opt/tune13-src
ORIGIN=https://github.com/Khaledhassan12/TUNE-13.git
if [ ! -d "$SRC/.git" ]; then
  git clone --depth 1 --branch main "$ORIGIN" "$SRC"
fi
# A checkout made while this script still named BitChord keeps upstream as its
# origin, and the fetch below would go on pulling upstream's backend. Point it
# at the fork first: nothing here may deploy anything but Khaledhassan12/TUNE-13.
git -C "$SRC" remote set-url origin "$ORIGIN"
git -C "$SRC" fetch --depth 1 origin main
git -C "$SRC" reset --hard FETCH_HEAD
echo "deploying $(git -C "$SRC" log -1 --format='%h %s')"
DOMAIN="$(cat /etc/tune13-domain)" bash "$SRC/backend/deploy/setup.sh"
