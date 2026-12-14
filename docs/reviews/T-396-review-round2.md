# T-396 — независимое ревью (круг 2, дельта)

Дата: 2026-12-14.

**Вердикт: PASS — blocker: 0, major: 0, minor: 0.**

## Статусы находок круга 1

- **D-1 — fixed.** All `Merge …`, `Revert …`, `fixup! …`, and `squash! …` subjects now set `SKIP_FORMAT` instead of returning early, so they skip only the format check and continue through the shared task-guard and fixture-guard paths in `.githooks/commit-msg`.
- **D-2 — fixed.** The staged-path collection now uses `--diff-filter=ACDMR`, so deletion-only code changes are included in task-guard classification.
- **D-3 — fixed.** The code classifier now recognizes `.githooks/`, `gradlew`, `gradlew.bat`, other `.bat` files, and `.properties`; in particular, edits to the guard itself require a task/spec reference or `No-Task:`.
- **D-4 — fixed.** `scripts/docs-lint.sh` now states that it is part of `scripts/check.sh`, and `scripts/install-hooks.sh` now describes commit-msg as Conventional Commits plus task-guard plus fixture-guard.
- **D-5 — fixed.** `scripts/task-close.sh` validates the APK, computes its size and SHA-256, and checks for a hashing utility before counting, rewriting, or removing the BACKLOG row; the deployment echo correctly uses `${APK_SHA}…`.

## Новые находки

Нет.

## Обоснование вердикта

Дельта из двух указанных коммитов точно закрывает все находки круга 1. Служебные subject-формы больше не создают ранний выход: их отличает только `SKIP_FORMAT`, после чего общий путь классифицирует staged-изменения и выполняет task-guard, а затем fixture-guard. Включение удаления (`D`) в diff-filter и расширение классификатора инфраструктурного кода устраняют оба оставшихся обхода. Описания вспомогательных скриптов соответствуют фактическому гейту. В `task-close.sh` проверка `--apk`, определение размера и хеша перенесены до любой мутации BACKLOG, а строка реестра содержит корректное расширение `${APK_SHA}…`; новых обходов, нарушений нормальных путей, докс-противоречий или неатомарных сценариев, внесённых этой дельтой, не обнаружено.
