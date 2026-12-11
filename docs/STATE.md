# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-12 (M86 и T-376…T-380 закрыты; P-012 переписан как editor-only с немедленным удалением Outline, P-011/T-381…T-382 отменены; код не начат).

## Сейчас

- **M84 закрыт 2026-12-10 (dogfood п.1–7, «все работает, закрывай задачу»):** S-062, T-355/T-356 + T-359 + дефект dogfood [T-360](tasks/T-360-agenda-picker-keyboard-restore.md); гейт — [T-357](tasks/T-357-m84-gate.md), [архив](history/milestones/M84.md).
- **M79 закрыт 2026-12-07 («ок»):** S-058 — [архив](history/milestones/M79.md), [ревью](reviews/M79-M80-keys-isearch-review.md).
- **M80 закрыт 2026-12-08 («работает»/«подтверждаю»):** mark/kill-ring S-059 (T-314…T-324)
  + дефект dogfood [T-335](tasks/T-335-yank-narrowed-crash.md) — [архив](history/milestones/M80.md); гейт [T-336](tasks/T-336-m80-gate.md).
- **M81 закрыт 2026-12-08 (dogfood п.1–7 все подтверждены):** единый слой
  ввода S-060 (P-006 фаза A) — [архив](history/milestones/M81.md); дефекты
  T-333/T-334 закрыты, ревью — [пакет](reviews/M81-S-060-input-layer-review.md),
  [дельты](reviews/T-333-T-334-round3-review.md).
- **M83 закрыт 2026-12-10 (dogfood п.1–7, «принимаю оба, закрывай»):** S-061,
  T-351…T-354; гейт/деплой `87146e4` ([T-354](tasks/T-354-m83-gate.md)) — [архив](history/milestones/M83.md).
- **M82 закрыт 2026-12-10 (dogfood п.1–7 все подтверждены):** P-008, T-347…T-350 + T-358;
  гейт/деплой `52e633f` (T-349) — [архив](history/milestones/M82.md); спека [S-063](specs/S-063-emacs-always-on.md), [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md).
- **Процесс (T-296, T-318…T-320):** быстрый режим убран (T-320) — тесты
  задачи обязательны, полный гейт — на пакет и по запросу; R-REVIEW-IND;
  субагенты разрешены; маршрутизация — R-DELEG/R-ESC/R-VARIANT/R-CTX/
  R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг (R-DEBT): 0.
- **P-007 закрыт 2026-12-09:** JVM 26 с, connected ~5 мин, Maestro 43/43 ~19 мин
  (шардинг ×2); ревью 0/2/12 — M-1/M-2 закрыты ([отчёт](reviews/P-007-test-speedup-review.md));
  T-343: Robolectric — канон (79 JVM, connected 2 IME-теста; 506 → 427).
- **M85 закрыт 2026-12-10 (dogfood п.1–7 подтверждён, «сработало, оба пункта»/«все работает»):** multiple-cursors S-064/ADR-0025, T-361…T-365 + дефекты dogfood T-370 (`C-x C-s`)/T-371 (выделения)/T-372 (тач)/T-373 (сужение EGV, пост-закрытие, «принимаю») — [архив](history/milestones/M85.md); гейт [T-365](tasks/T-365-m85-gate.md) (486/0, Maestro 45/45, перф 1.2), ревью 0/7/8 закрыты (`40ca4ff`); T-373 — 4 круга ревью PASS ([отчёт](reviews/T-373-narrowed-yank-boundary-review.md)). R-DEBT = 0.
- **M86 (S-065 occur-edit) — ЗАКРЫТ 2026-12-11 (dogfood п.1–7 «принимаю догфуд»):** T-366…T-369
  ([гейт T-369](tasks/T-369-m86-gate.md): connected 541/541, Maestro 46/46 флоу; ревью 2 круга
  [0/2/12 → 0/1/5](reviews/M86-S-065-review.md), закрыты), деплой — [реестр](history/deployments.md); [архив](history/milestones/M86.md). R-DEBT = 0.
- **Предложения:** [P-012](proposals/P-012-unified-file-buffer.md) — `proposed`, **editor-only: Outline удаляется первым implementation-этапом без fallback**, затем fix-forward; один редактируемый Org-буфер, folding/narrowing и структурные команды в редакторе; локальные правки dirty + общий undo + явный save приняты 2026-12-11. [P-011](proposals/P-011-outline-immediate-point.md) / [T-381](tasks/T-381-outline-immediate-point.md)…[T-382](tasks/T-382-outline-point-latency-gate.md) — `cancelled`, реализации не было. Спека/ADR/задачи P-012 — после `accepted`, код — по отдельной команде. Активных milestone/задач нет, R-DEBT = 0.
- **P-010 / [T-380](tasks/T-380-outline-status-line.md) — ЗАКРЫТЫ 2026-12-11 («принимаю»):** [пропозал](proposals/P-010-outline-editor-chrome.md) освободил верх outline от TopAppBar/action row; статус, ⌨/✎/⤢, сужение и mark — в нижней mode line. S-043/S-036/S-020/S-019 обновлены; реализация, независимое ревью и dogfood подтверждены. Последний деплой — [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M86 | occur-edit: правка строк `*Occur*` с переносом в источник (T-366…T-369) | S-065/ADR-0026 | закрыт 2026-12-11 (dogfood п.1–7, «принимаю догфуд») — [архив](history/milestones/M86.md) |
| M85 | Multiple-cursors: курсоры на строках/вхождениях (S-064, T-361…T-365 + T-370/T-371/T-372) | S-064/ADR-0025 | закрыт 2026-12-10 (dogfood п.1–7, «сработало, оба пункта»/«все работает») — [архив](history/milestones/M85.md) |
| M84 | Keymap повестки: командный паритет org-agenda (S-062, T-355/T-356 + T-359 + T-360) | S-062 | закрыт 2026-12-10 (dogfood п.1–7, «все работает, закрывай задачу») — [архив](history/milestones/M84.md) |
| M83 | Буферные списки: символьный point/mark на всех поверхностях (S-061, T-351…T-354) | S-061 | закрыт 2026-12-10 (dogfood п.1–7, «принимаю оба, закрывай») — [архив](history/milestones/M83.md) |
| M82 | Emacs всегда включён + автоперезапуск (P-008, T-347…T-350, T-358) | S-063 | закрыт 2026-12-10 (dogfood п.1–7 все подтверждены) — [архив](history/milestones/M82.md) |

## Инфраструктура и процесс (текущее)

- **Роли и правила:** docs/15 § «Роли и исполнение» — primary исполнитель по
  умолчанию; субагенты разрешены (2026-12-04), независимое ревью R-REVIEW-IND;
  машинное (пути, RAM, ntfy) — `~/.config/opencode/AGENTS.md` (не коммитится).
- **Гейты и проверки:** docs/15 § «Инфраструктура проверок»; эмулятор —
  `scripts/avd.sh` (headless, T-337). Хуки pre-commit (docs-lint) +
  commit-msg (fixture-guard) + pre-push (`check.sh`) активны (T-296).
- **Окружение:** `scripts/env.sh` — автодетект JDK/SDK/adb; visual sanity —
  `scripts/visual-sanity.sh` (артефакты light/dark + hierarchy).
- **Перф-базы:** канон — эмулятор (OQ-018 закрыт); цифры —
  [docs/11-performance.md](11-performance.md) § «Гейт-базы»; разброс —
  [testing-flaky.md](testing-flaky.md) п.11. Эталонный замер владельца
  (`home.org`, outline.load 38 мс) — docs/11 § «Замер на реальном устройстве».

## Открытые хвосты (честно)

- **GPLv3:** юридический разбор Emacs-дистрибутива — до публичного релиза (поправка ADR-0018).
- **Release-сборка не подписана** — выпускается только debug.
- **Бэкап/CI:** remote GitHub есть (SSH, 2026-12-06); CI — «пока не надо» (владелец, 2026-12-09).
- Полный список: [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- E2E-флоу независимы по фикстурам: `run.sh` делает reseed seed-папки перед каждым флоу (T-215); `large-edit.org` — исключение (check-90 после сьюта).