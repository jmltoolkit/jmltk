# Tools Modules Review — Plan Index

Master findings spec: [`../tools-review.md`](../tools-review.md).

One implementation plan per reviewed module:

| Module | Plan | Depends on |
|---|---|---|
| `utils` | [utils-impl.md](utils-impl.md) | — (Task 1 required by redux Task 3) |
| `build-helpers` | [build-helpers-impl.md](build-helpers-impl.md) | — |
| `smt` | [smt-impl.md](smt-impl.md) | — (Tasks 1–4 feed wd and vcg expression work) |
| `wd` | [wd-impl.md](wd-impl.md) | smt Tasks 1–4 |
| `vcg` | [vcg-impl.md](vcg-impl.md) | smt Tasks 1–4 |
| `cli` | [cli-impl.md](cli-impl.md) | jmlstub Tasks 1–2 (stubby semantics); coordinate JML-key golden updates with cli E2E fixtures |
| `jmlstub` | [jmlstub-impl.md](jmlstub-impl.md) | — |
| `jml2java` | [jml2java-impl.md](jml2java-impl.md) | — |
| `lint` | [lint-impl.md](lint-impl.md) | — |
| `redux` | [redux-impl.md](redux-impl.md) | utils Task 1 |
| `stat` | [stat-impl.md](stat-impl.md) | cli Task 1 (parser config ownership) |
| `prettyprinting` | [prettyprinting-impl.md](prettyprinting-impl.md) | — |
| `lsp` | [lsp-impl.md](lsp-impl.md) | — |
| `web` | [web-impl.md](web-impl.md) | — |
| `xpath` | [xpath-impl.md](xpath-impl.md) | — (optional CLI wiring after Task 2) |

## Suggested execution order

1. **Foundation:** `utils`, `build-helpers`, `smt`.
2. **Core tools correctness:** `cli`, `jmlstub`, `jml2java`, `lint`, `redux`, `stat`, `wd`, `vcg`.
3. **Surfaces and remaining tools:** `prettyprinting`, `lsp`, `web`, `xpath`.

Each module plan is self-contained: every task lists files, interfaces, failing test, verification
command, and commit message. Coordinate shared fixes explicitly named in Global Constraints when
implementing in parallel worktrees; otherwise implement module-by-module sequentially.
