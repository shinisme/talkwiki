#!/bin/bash
# tests/evidence.sh가 저장한 앱 응답 HTML($OUT/*.html)을 화면 PNG로 (헤드리스 Chrome)
#   OUT=/tmp/talkwiki_evidence DEST=docs/images/evidence bash tests/render_evidence.sh
set -eu
OUT=${OUT:-/tmp/talkwiki_evidence}
DEST=${DEST:-docs/images/evidence}
CHROME=${CHROME:-"/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"}
mkdir -p "$DEST"
for f in "$OUT"/*.html; do
  n=$(basename "$f" .html)
  "$CHROME" --headless=new --disable-gpu --hide-scrollbars --window-size=1280,860 --virtual-time-budget=6000 \
    --screenshot="$PWD/$DEST/$n.png" "file://$f" >/dev/null 2>&1
  echo "$DEST/$n.png"
done
