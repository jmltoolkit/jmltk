#!/usr/bin/env bash
# Headless Neovim smoke test for the JMLtk language server.
#
# Requirements: a Neovim with the built-in LSP client (>= 0.10), git, and the installed CLI
# distribution (`./gradlew :tools:cli:installDist`). Override NVIM, JMLTK_LSP or OUT.
set -euo pipefail

ROOT=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
LSP=${JMLTK_LSP:-"$ROOT/tools/cli/build/install/jmltk/bin/jmltk-lsp"}
NVIM=${NVIM:-nvim}

if [[ ! -x "$LSP" ]]; then
    echo "missing $LSP; run ./gradlew :tools:cli:installDist first" >&2
    exit 1
fi
if ! command -v "$NVIM" >/dev/null 2>&1 && [[ ! -x "$NVIM" ]]; then
    echo "missing $NVIM (Neovim >= 0.10 with vim.lsp)" >&2
    exit 1
fi
command -v git >/dev/null 2>&1 || {
    echo "missing git" >&2
    exit 1
}

work=$(mktemp -d)
project="$work/project"
mkdir -p "$project"
cp "$ROOT/tools/lsp/screenshots/demo/"*.java "$project/"
cat >"$project/Broken.java" <<'EOF'
class Broken { void m( }
EOF
git -C "$project" init -q
git -C "$project" add .
git -C "$project" -c user.name=smoke -c user.email=smoke@example.com commit -qm demo
cleanup() { rm -rf "$work"; }
trap cleanup EXIT

DEMO_PROJECT="$project" JMLTK_LSP="$LSP" "$NVIM" --headless -u NONE \
    -l "$ROOT/tools/lsp/smoke/nvim-smoke.lua"
