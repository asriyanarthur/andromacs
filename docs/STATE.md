# STATE — текущее состояние проекта

> Обновлять после каждой задачи ([docs/15-agent-workflow.md](15-agent-workflow.md) п.7).
> Этот файл — только **текущее** состояние (≤80 строк, проверяет docs-lint):
> статусные строки и ссылки, без пересказа фактов (п.7б). Milestone M0–M67 —
> [единый архив](history/milestones/README.md) (сводная таблица + один файл на
> milestone); активные задачи — [docs/BACKLOG.md](BACKLOG.md); деплои —
> [реестр](history/deployments.md); environmental-падения —
> [docs/testing-flaky.md](testing-flaky.md).
> Дата последнего обновления: 2026-12-09 (T-352 закрыт коммитом `a126627`; M82 ждёт dogfood).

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
  Дальше: M83 (S-061) — T-351/T-352 закрыты ([T-352](tasks/T-352-agenda-outline-buffer.md) коммит `a126627`: ревью 0/3/7, фиксы круга 5; 1348/0 JVM, 85/85 Robolectric, 140/140 instrumented, Maestro 11/11); далее [T-353](tasks/T-353-occur-clocktable-search-version.md), гейт T-354; M84 (S-062).
- **P-008 закрыт кодом, M82 ждёт dogfood** («ок» 2026-12-09): T-347…T-350
  закрыты, гейт/деплой `52e633f` (T-349); спека
  [S-063](specs/S-063-emacs-always-on.md), [ADR-0024](adr/0024-emacs-mandatory-and-always-on.md).
  OQ-048/OQ-055 — единый слой ввода (P-006); OQ-053/OQ-054 реализованы;
  реестр — [OPEN-QUESTIONS](OPEN-QUESTIONS.md).
- **Процесс (T-296, T-318…T-320):** быстрый режим убран (T-320) — тесты
  задачи обязательны, полный гейт — на пакет и по запросу; R-REVIEW-IND;
  субагенты разрешены; маршрутизация — R-DELEG/R-ESC/R-VARIANT/R-CTX/
  R-PRE-REV/R-ARCH (модели — `.opencode/`). Долг (R-DEBT): погашен (M80 закрыт).
- **P-007 закрыт 2026-12-09:** JVM 26 с, connected ~5 мин, Maestro 43/43
  ~19 мин (шардинг ×2, host-GPU); ревью 0/2/12 — M-1/M-2 закрыты ([отчёт](reviews/P-007-test-speedup-review.md));
  деплой — [реестр](history/deployments.md); m-12 принят владельцем.
  T-343: Robolectric — канон (79 JVM, connected 2 IME-теста; 506 → 427).
- **Последний деплой:** [реестр](history/deployments.md).

## Milestones (последние 5; ранние — в архиве)

Детали каждого milestone — в [едином архиве](history/milestones/README.md)
(сводная таблица M0–M67 + один milestone — один файл).

| Milestone | Суть | Спека/ADR | Статус |
|---|---|---|---|
| M78 | `C-l` (recenter-top-bottom) в повестке и редакторе | S-057 (T-308, T-309) | закрыт 2026-12-06 («подтверждаю»; ревью 0/0/0) — [архив](history/milestones/M78.md) |
| M79 | Emacs-клавиатура во всех режимах: слой/`M-x`, страницы, isearch, `M-s o` (T-310…T-313) | S-058 | закрыт 2026-12-07 («ок» по dogfood) — [архив](history/milestones/M79.md) |
| M80 | mark/region, kill-ring, `M-w`/`C-y`/`M-y` по Emacs (T-314…T-324; дефект dogfood → T-335) | S-059 | закрыт 2026-12-08 («работает»/«подтверждаю»; гейт T-336) — [архив](history/milestones/M80.md) |
| M81 | Единый слой ввода: P-006 фаза A (T-325…T-331; dogfood-дефекты → T-333/T-334) | S-060 | закрыт 2026-12-08 (dogfood п.1–7 подтверждены) — [архив](history/milestones/M81.md) |
| M82 | Emacs всегда включён + автоперезапуск (P-008, T-347…T-350) | S-063 | гейт/деплой 2026-12-09 (`52e633f`); **AC ожидается** (dogfood T-349) |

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