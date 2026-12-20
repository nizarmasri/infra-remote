#!/bin/bash
# Render mockups to PNG with headless Chrome (never opens a window).
# usage: tools/render.sh name[+variant][:light|:both] ...   (no args = PRE variants, then every screen; light for LIGHT list)
# Output: mockups/<name>-dark.png / <name>-light.png at 824x1830 (412x915 @2x)
set -u
D="$(cd "$(dirname "$0")/.." && pwd)"
CHROME="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
W=${W:-412}; H=${H:-915}
LIGHT="empty tv-rich ac add-brand remotes-sheet manage settings pairing tv-sparse generic number-pad edit-remote"
# variants rendered first: some are used beneath sheets/dialogs (tv-rich+idle, manage+base, pairing)
PRE="tv-rich+idle:both manage+base:both pairing:both ac+off tv-rich+three:both"
render() { # name[+variant] theme   (variant is passed as &v=<variant> and appended to the file name)
  local full=$1 t=$2 n=${1%%+*} v="" q=""
  [[ "$full" == *+* ]] && v=${full#*+} && q="&v=$v"
  local out="$D/mockups/$n${v:+-$v}-$t.png"
  [ -n "${SUFFIX:-}" ] && out="${out%.png}$SUFFIX.png"
  "$CHROME" --headless=new --disable-gpu --hide-scrollbars --force-device-scale-factor=2 \
    --window-size=$W,$H --virtual-time-budget=1500 --screenshot="$out" "file://$D/mockups/$n.html?theme=$t$q&w=$W&h=$H" >/dev/null 2>&1
  local dim; dim=$(magick identify -format "%wx%h" "$out" 2>/dev/null)
  echo "$(basename "$out") $dim"
}
if [ $# -eq 0 ]; then
  for a in $PRE; do n=${a%%:*}; if [[ "$a" == *:both ]]; then render "$n" dark; render "$n" light; else render "$n" dark; fi; done
  for f in "$D"/mockups/*.html; do n=$(basename "$f" .html); [ "$n" = index ] && continue
    render "$n" dark
    for l in $LIGHT; do [ "$l" = "$n" ] && render "$n" light; done
  done
else
  for a in "$@"; do n=${a%%:*}; if [[ "$a" == *:light ]]; then render "$n" light; elif [[ "$a" == *:both ]]; then render "$n" dark; render "$n" light; else render "$n" dark; fi; done
fi
