# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-08 (M81 закрыт по dogfood:
> чек-лист T-331 п.1–7 все подтверждены; далее — по слову владельца).

## Сейчас

- **M79 закрыт 2026-12-07 («ок» владельца по dogfood):** клавиатурный слой
  S-058 — [архив](history/milestones/M79.md); ревью —
  [отчёт](reviews/M79-M80-keys-isearch-review.md).
- **M80 открыт:** T-314…T-324 реализованы, AC ждёт; дефект dogfood закрыт
  [T-335](tasks/T-335-yank-narrowed-crash.md) (`done`, dogfood 2026-12-08 «работает»): невидимая
  вставка `C-y` на границе сужения + краш — кадр-гонка layout/текст. Регресс — при закрытии M80.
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
  R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг (R-DEBT): M80.
- **Тестовая база:** unit 1272/0; connected 498 на гейте M81 (классы
  T-335 — см. задачу); Maestro 34/9 (check-90 PASS; остаток — дрейв ДО-M70-флоу).
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M76 | Повестка «Даты» как в org-agenda + просрочка только scheduled/deadline + курсор через сетку | S-055 (T-304), S-031 FR-A6 (T-305), S-053 FR-9 (T-307) | закрыт 2026-12-06 («подтверждаю»; ревью 0 blocker/0 major) — [архив](history/milestones/M76.md) |
| M77 | Моноширинный шрифт во всём интерфейсе | S-056 (T-306) | закрыт 2026-12-06 («подтверждаю»; ревью 0 blocker/1 major — исправлен) — [архив](history/milestones/M77.md) |
| M78 | `C-l` (recenter-top-bottom) в повестке и редакторе | S-057 (T-308, T-309) | закрыт 2026-12-06 («подтверждаю»; ревью 0/0/0) — [архив](history/milestones/M78.md) |
| M79 | Emacs-клавиатура во всех режимах: слой/`M-x`, страницы, isearch, `M-s o` (T-310…T-313) | S-058 | закрыт 2026-12-07 («ок» по dogfood) — [архив](history/milestones/M79.md) |
| M81 | Единый слой ввода: P-006 фаза A (T-325…T-331; dogfood-дефекты → T-333/T-334) | S-060 | закрыт 2026-12-08 (dogfood п.1–7 подтверждены) — [архив](history/milestones/M81.md) |

## Инфраструктура и процесс (текущее)

- **Роли и правила:** docs/15 § «Роли и исполнение» — primary исполнитель по
  умолчанию; субагенты разрешены (2026-12-04), независимое ревью R-REVIEW-IND;
  машинное (пути, RAM, ntfy) — `~/.config/opencode/AGENTS.md` (не коммитится).
- **Гейты и проверки:** docs/15 § «Инфраструктура проверок». Хуки: pre-commit
  (docs-lint) + commit-msg (fixture-guard) + pre-push (`check.sh`) — активны
  (T-296); remote — GitHub по SSH (2026-12-06).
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