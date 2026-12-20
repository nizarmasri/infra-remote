#!/bin/bash
# Render launcher icon previews + Play Store icon (headless Chrome).
D="$(cd "$(dirname "$0")/.." && pwd)"; C="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
python3 "$D/tools/build_icon.py" || exit 1
"$C" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=2 --window-size=1200,760 --screenshot="$D/icon/previews.png" "file://$D/icon/previews.html" >/dev/null 2>&1
"$C" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=1 --window-size=512,512 --screenshot="$D/icon/infra-store-512.png" "file://$D/icon/store.html" >/dev/null 2>&1
magick identify -format "%f %wx%h\n" "$D/icon/previews.png" "$D/icon/infra-store-512.png"
