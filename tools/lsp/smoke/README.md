# Headless language-server smoke tests

`nvim-smoke.lua` drives the installed `jmltk-lsp` through a real Neovim LSP client (`vim.lsp`)
with no display server. It exercises the paths a user actually hits:

| Check | Client path |
|-------|-------------|
| `initialize` | `vim.lsp.start` with the temporary project as `root_dir` |
| hover | `vim.lsp.buf.hover()`; asserts the floating window contains the `requires` documentation |
| diagnostics | opens a buffer with a syntax error; waits for the server's pushed `publishDiagnostics` to reach `vim.diagnostic.get` |
| document symbols | `vim.lsp.buf.document_symbol()`; asserts the location list contains `push` and `Clause requires` |
| code actions | `vim.lsp.buf.code_action()`; replaces the picker and asserts the server offers actions for a contract |

The test uses the demo sources from `tools/lsp/screenshots/demo/` and creates `Broken.java` for
the parse-error case. It runs in a temporary git project, so the server's generated
`jmlproject.json` never touches this repository.

## Run

```bash
./gradlew :tools:cli:installDist
scripts/lsp-client-smoke.sh
```

Requirements: Neovim >= 0.10 (built-in `vim.lsp`) and `git`. Override the tools with
`NVIM=/path/to/nvim` and `JMLTK_LSP=/path/to/jmltk-lsp`.

## Why a real client

The in-process LSP tests construct the services directly. This smoke test starts the shipped
launcher and lets Neovim send its own `initialize`, `didOpen`, `hover`, `documentSymbol` and
`codeAction` requests, and consume the server's notifications. It is the check that caught the
`--stdio` launcher exiting immediately after `initialize` (the launcher used common-pool daemon
threads); the fix is pinned separately by `tools/cli/shell-tests/lsp/stdio-server.txt`.
