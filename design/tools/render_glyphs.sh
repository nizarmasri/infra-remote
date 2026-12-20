#!/bin/bash
# Build glyph XMLs + mockup symbols, check path data for Android's parser, render the contact sheet from the XML.
D="$(cd "$(dirname "$0")/.." && pwd)"; C="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
python3 "$D/tools/build_icons.py" || exit 1
python3 "$D/tools/check_paths.py" || exit 1
N=$(ls "$D"/icons/ic_*.xml | wc -l); ROWS=$(( (N + 6) / 7 )); H=$(( 100 + ROWS * 120 ))
"$C" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=2 --window-size=900,$H --screenshot="$D/icons/contact-sheet.png" "file://$D/icons/contact-sheet.html" >/dev/null 2>&1
magick identify -format "%f %wx%h\n" "$D/icons/contact-sheet.png"
