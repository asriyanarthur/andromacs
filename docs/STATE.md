# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-08 (принят пакет P-007 «ускорение
> тестов, этап 2»: задачи T-338…T-344, исполнение по §6 предложения).

## Сейчас

- **M79 закрыт 2026-12-07 («ок» по dogfood):** S-058 — [архив](history/milestones/M79.md),
  [ревью](reviews/M79-M80-keys-isearch-review.md).
- **M80 закрыт 2026-12-08 («работает»/«подтверждаю»):** mark/kill-ring S-059
  (T-314…T-324) + дефект dogfood [T-335](tasks/T-335-yank-narrowed-crash.md) —
  [архив](history/milestones/M80.md); гейт [T-336](tasks/T-336-m80-gate.md).
- **M81 закрыт 2026-12-08 (dogfood п.1–7 все подтверждены):** единый слой
  ввода S-060 (P-006 фаза A) — [архив](history/milestones/M81.md); дефекты
  dogfood закрыты [T-333](tasks/T-333-clocktable-isearch-reveal.md)
  (isearch clocktable) и [T-334](tasks/T-334-editor-motion-windowed.md)
  (C-n/C-p через пустые строки); ревью —
  [пакет](reviews/M81-S-060-input-layer-review.md), [дельты](reviews/T-333-T-334-round3-review.md).
  Дальше по слову владельца: флоу-патчи (дрейв 9 ДО-M70-флоу,
  [T-331](tasks/T-331-m81-gate.md)) и спеки фаз B/C (S-061/S-062).
- **Решения без кода:** [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md)
  — Emacs обязателен (спека/task-файлы не написаны; OQ-049…OQ-052 —
  [реестр](OPEN-QUESTIONS.md)). Решено 2026-12-07: OQ-048/OQ-055 — единый
  слой ввода делаем (P-006); OQ-053/OQ-054 — реализованы (T-321/T-322).
- **Процесс (T-296, T-318…T-320):** быстрый режим убран (T-320) — тесты
  задачи обязательны, полный гейт — на пакет и по запросу; R-REVIEW-IND;
  субагенты разрешены; маршрутизация — R-DELEG/R-ESC/R-VARIANT/R-CTX/
  R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг (R-DEBT): погашен (M80 закрыт).
- **P-007 принят 2026-12-08 (все 6 пунктов):** этап 2 — T-338…T-344
  ([BACKLOG](BACKLOG.md)); закрыты T-338 (JVM 44→26 с), T-339 (**Maestro 43/43**),
  T-343 (Robolectric ×10–14, граница IME) + дефект T-345; T-340/T-341 ждут тихого контура; [тайминги](testing-timings.md).
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M77 | Моноширинный шрифт во всём интерфейсе | S-056 (T-306) | закрыт 2026-12-06 («подтверждаю»; ревью 0 blocker/1 major — исправлен) — [архив](history/milestones/M77.md) |
| M78 | `C-l` (recenter-top-bottom) в повестке и редакторе | S-057 (T-308, T-309) | закрыт 2026-12-06 («подтверждаю»; ревью 0/0/0) — [архив](history/milestones/M78.md) |
| M79 | Emacs-клавиатура во всех режимах: слой/`M-x`, страницы, isearch, `M-s o` (T-310…T-313) | S-058 | закрыт 2026-12-07 («ок» по dogfood) — [архив](history/milestones/M79.md) |
| M80 | mark/region, kill-ring, `M-w`/`C-y`/`M-y` по Emacs (T-314…T-324; дефект dogfood → T-335) | S-059 | закрыт 2026-12-08 («работает»/«подтверждаю»; гейт T-336) — [архив](history/milestones/M80.md) |
| M81 | Единый слой ввода: P-006 фаза A (T-325…T-331; dogfood-дефекты → T-333/T-334) | S-060 | закрыт 2026-12-08 (dogfood п.1–7 подтверждены) — [архив](history/milestones/M81.md) |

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
- **Бэкап/CI:** remote GitHub есть (SSH, 2026-12-06); CI не настроен.
- Полный список: [docs/OPEN-QUESTIONS.md](OPEN-QUESTIONS.md).

## Текущие решения, которые можно отменить позже (temporary)

- `targetSdk/compileSdk = 36`, `minSdk = 26` — см. ADR-0008.
- Фикстуры дублируются: канон в `test-fixtures/org/`, JVM-тесты читают их через `andromacs.fixtures.dir` (без копий) — пересмотреть при появлении instrumented-тестов.
- DI вручную; Dagger/Hilt — только с ADR, когда возникнет боль (OQ-009).
- E2E-флоу независимы по фикстурам: `run.sh` делает reseed seed-папки перед каждым флоу (T-215); `large-edit.org` — исключение (check-90 после сьюта).