#!/usr/bin/env bash
# Renders store/frames/frame.html into the 8 Play Store screenshots (1080x1920).
# Uses Windows Edge from WSL by default; set CHROME to any Chromium-based browser instead.
set -euo pipefail
cd "$(dirname "$0")/.."
CHROME=${CHROME:-"/mnt/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe"}
win(){ if [[ $CHROME == *.exe ]]; then wslpath -w "$1"; else echo "$1"; fi; }
page=$(win "$PWD/store/frames/frame.html"); page="file:///${page//\\//}"
names=(find-family answer mum-home following widgets help pause accessibility)
rm -f store/screenshots/*.png
for i in 1 2 3 4 5 6 7 8; do
  "$CHROME" --headless=new --disable-gpu --hide-scrollbars --allow-file-access-from-files \
    --window-size=1080,1920 --screenshot="$(win "$PWD/store/screenshots/0$i-${names[$((i-1))]}.png")" \
    "$page?$i" >/dev/null 2>&1
done
ls store/screenshots
