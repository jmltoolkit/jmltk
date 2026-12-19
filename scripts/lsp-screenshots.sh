#!/usr/bin/env bash
# Capture Emacs + eglot screenshots of the JMLtk language server on a virtual X display.
#
# Requirements: Xvfb, xterm, Emacs >= 29 (bundled Eglot), ImageMagick (`import`), git,
# and the installed CLI distribution (`./gradlew :tools:cli:installDist`).
#
# Every tool can be overridden: XVFB, XTERM, EMACS, IMPORT, JMLTK_LSP, DISPLAY_NUM, OUT.
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
OUT=${OUT:-"$ROOT/doc/design/lsp-screenshots"}
LSP=${JMLTK_LSP:-"$ROOT/tools/cli/build/install/jmltk/bin/jmltk-lsp"}
XVFB=${XVFB:-Xvfb}
XTERM=${XTERM:-xterm}
EMACS=${EMACS:-emacs}
IMPORT=${IMPORT:-import}
DISPLAY_NUM=${DISPLAY_NUM:-:99}

if [[ ! -x "$LSP" ]]; then
    echo "missing $LSP; run ./gradlew :tools:cli:installDist first" >&2
    exit 1
fi
for tool in "$XVFB" "$XTERM" "$EMACS" "$IMPORT"; do
    if ! command -v "$tool" >/dev/null 2>&1 && [[ ! -x "$tool" ]]; then
        echo "missing $tool" >&2
        exit 1
    fi
done
command -v git >/dev/null 2>&1 || {
    echo "missing git (Eglot needs a project root)" >&2
    exit 1
}

work=$(mktemp -d)
project="$work/project"
shots="$work/shots"
mkdir -p "$project" "$shots"
cp "$ROOT/tools/lsp/screenshots/demo/"*.java "$project/"
git -C "$project" init -q
git -C "$project" add .
git -C "$project" -c user.name=screenshots -c user.email=screenshots@example.com commit -qm demo

"$XVFB" "$DISPLAY_NUM" -screen 0 1400x900x24 -nolisten tcp >"$work/xvfb.log" 2>&1 &
xvfb_pid=$!
cleanup() {
    kill "$xvfb_pid" 2>/dev/null || true
    rm -rf "$work"
}
trap cleanup EXIT
sleep 2

DISPLAY="$DISPLAY_NUM" "$XTERM" -geometry 160x50 -fa "DejaVu Sans Mono" -fs 12 \
    -bg "#101010" -fg "#d4d4d4" \
    -e env DISPLAY="$DISPLAY_NUM" JMLTK_LSP="$LSP" DEMO="$project/Demo.java" \
        SHOT_DIR="$shots" IMPORT="$IMPORT" \
        "$EMACS" -nw -Q -l "$ROOT/tools/lsp/screenshots/capture.el"

mkdir -p "$OUT"
cp "$shots"/*.png "$OUT"/
echo "screenshots written to $OUT"
