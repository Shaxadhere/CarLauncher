#!/bin/sh
# render.sh name w h : svg -> transparent png
"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome" --headless=new --disable-gpu --hide-scrollbars --user-data-dir="${TMPDIR:-/tmp}/carlauncher-chrome" --default-background-color=00000000 --window-size=$2,$3 --screenshot="$PWD/$1.png" "file://$PWD/$1.html" 2>/dev/null
