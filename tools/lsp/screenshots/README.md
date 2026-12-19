# LSP screenshots (Emacs + eglot)

The images in `doc/design/lsp-screenshots/` were captured from a real Emacs session
(terminal Emacs 30.2) connected to the built language server through Eglot on an Xvfb
display. They are regenerated with `scripts/lsp-screenshots.sh`.

| Image | Shows |
|-------|-------|
| `01-editor.png` | `Demo.java` open in `java-mode` under Eglot: line numbers, JML syntax highlighting, mode line with the Eglot/Flymake state. |
| `02-hover.png` | The `textDocument/hover` response for the JML `requires` keyword, rendered into an Emacs buffer. |
| `03-diagnostics.png` | The `textDocument/diagnostic` report for `Diagnostics.java` (two lint findings), rendered into an Emacs buffer. |
| `04-code-actions.png` | The `textDocument/codeAction` response for a contract, rendered into an Emacs buffer. |
| `05-symbols.png` | The `textDocument/documentSymbol` outline (class, fields, methods, contracts, clauses) rendered as an indented tree. |

## How the images are produced

1. Build the CLI distribution:
   ```bash
   ./gradlew :tools:cli:installDist
   ```
2. Install the capture tools (Debian/Ubuntu):
   ```bash
   apt install xvfb xterm emacs imagemagick git
   ```
3. Run the capture:
   ```bash
   scripts/lsp-screenshots.sh
   ```
   The script copies `tools/lsp/screenshots/demo/*.java` into a temporary git project
   (Eglot uses the repository as its project root, and the server creates
   `jmlproject.json` there, not in this repository), starts `Xvfb`, runs
   `xterm` + `emacs -nw -Q -l tools/lsp/screenshots/capture.el`, and copies the PNGs to
   `doc/design/lsp-screenshots/`.

Every tool can be overridden: `XVFB`, `XTERM`, `EMACS`, `IMPORT`, `JMLTK_LSP`,
`DISPLAY_NUM`, `OUT`.

## Notes

- The editor frame is native Emacs + Eglot. The hover, diagnostics, code-action and
  symbol frames show the **actual LSP responses** rendered into Emacs buffers by
  `capture.el`, because Eglot 1.17 does not render code lenses and leaves the hover
  documentation in the echo area. No content is mocked; the rendering is the script's.
- The capture host has no GUI Emacs package, so the session runs as a terminal Emacs
  inside `xterm` on `Xvfb`. On a machine with GUI Emacs, the same `capture.el` can be
  loaded by `emacs-gtk`/`emacs-lucid` instead.
- The server is the installed `jmltk-lsp` launcher from the current checkout, so the
  images track the code in this branch.
