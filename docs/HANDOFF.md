# HANDOFF — точка возобновления (2026-12-10; M85: T-361 спайк + T-362 mc-ядро закрыты, T-363 клавиши in-progress; M86 готов к старту после M85)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md), спеку [S-064](specs/S-064-multiple-cursors.md),
> контракт [T-362](tasks/T-362-mc-core-fanout.md).
> **Старт реализации — команда владельца 2026-12-10 «приступай к реализации,
> в любом удобном порядке»**; порядок M85→M86 (предложение primary).
> Входные ревью постановок закрыты правками docs (`27be751`):
> S-064/ADR-0025 — 0/5/9 ([отчёт](reviews/S-064-ADR-0025-spec-review.md)),
> S-065/ADR-0026 — 0/6/5 ([отчёт](reviews/S-065-ADR-0026-spec-review.md)).
> **T-361 закрыт 2026-12-10** («закрывай как ок», 2 круга): OQ-S064-1…3
> подтверждены — UK латиница key-события CTRL|SHIFT, ЙЦУКЕН коммиты в окне
> Ctrl (заглавный `'Ю'` → shift-вариант), fan-out/эхо/префиксы ок;
> Caps Lock на UK — no-op (принято). Отчёт — [T-361](tasks/T-361-mc-spike.md)
> (в main); спайк-код — ветка `spike/t-361-mc` (`b0186e7`, справочник,
> НЕ вливается); APK спайка — [реестр](history/deployments.md).
> **T-362 (mc-ядро) закрыт 2026-12-10** (`a5ba522`): MultiCursorState,
> replaceRanges (один проход), маркирующие алгоритмы, TC-1…TC-3
> (:core:editor 416/0). **T-363 клавишный слой готов** (`f370617`):
> двухступенчатый chordFor, KeyMode.MC, биндинги EDITOR/MC, тесты
> (AC-1/3/4). **Остаток T-363 (AC-2: реестр M-x + паритет) лендится
> атомарно с T-364** — coupling реестр↔диспетчер (тест MxCommandsTest
> требует диспетчер для каждой команды реестра). Константы MC_* и строки
> mx_desc_mc_* уже есть. **Текущая задача — T-364 (UI/IME/VM)**:
> MultiCursorState в VM, реестр+диспетчеры mc, point из VM (находка 3),
> синхронный схлоп selection (находка 4), фолбэк M-4 (находка 5),
> модификаторы после префикса (находка 1), оконный контроллер, рендер
> fake-курсов, modeline mc:N, instrumented EditorMultiCursorTest.
> Дерево main чистое (после handoff-коммита).
> **M84 (S-062) закрыт 2026-12-10** — dogfood п.1–7 подтверждён («все работает,
> закрывай задачу»); п.1 дефект (клавиатура после s/d-picker) → T-360 исправлен.
> Финальная сборка `fa76846` (код `6bb03cb` T-360) в папке тестирования
> (sha256 d42bd9558a195ac7…, 49 828 993 Б) — [реестр](history/deployments.md).
> Гейт M84 (T-357): connected 470/0, Maestro 44/44, check-90 PASS; T-360:
> connected 136/0, Maestro 00,81 2/2, ревью 0/0/2 minor закрыты.
> **R-DEBT = 0.** M82/M83/M84 закрыты 2026-12-10. Активных задач нет.

## Где мы

- **M84 (S-062) — keymap повестки:** `s`/`d` = org-agenda-schedule/deadline
  (планирование строки под point через существующий picker + save-pipeline),
  `RET` = org-agenda-open, `C-u RET` = org-narrow-to-subtree на point;
  M-x org-agenda-* исполняются сразу на point; pending-row команды без клавиш
  помечены `mxOnly`; паритет — полный перебор аккордов keymap с whitelist
  движений; журнал клавиша/M-x идентичен; справка «Клавиши повестки».
- **T-359 (дефект гейта, предсуществующий):** Rust-сканер читал только первый
  planning-ключ строки — DEADLINE поверх SCHEDULED терялся моделью. Фикс
  `parse_planning_all`; найдено авторским прогоном флоу 81 ДО гейта.
- **Решения primary 2026-12-10 (владелец делегировал, спать):** конфликт
  записи = поведение S-051 (refresh+журнал, без диалога) — ред. спеки FR-1,
  OQ-S062-2 (диалог — отдельная спека по решению владельца); occur-edit —
  отложен (отдельная спека после M84, P-006 §9.2).
- **Отложено (решение владельца после dogfood M84):** m-1 ревью (журнал
  отказа `ui.agenda.edit id=org-schedule/deadline` вместо вызванной
  org-agenda-* — amend контракта onSetPlanning); m-2(б) (баннер pending
  переживает C-u RET — паритет с меню); T-2 (асимметрия границ чтения/записи
  на malformed planning-строках — отдельная задача).
- Прежние отложенные M83 (ellipsis-класс D-3/D-4/D-8, drawer-семантика п.37,
  mark-навигация наблюдение 7) — без жалоб, остаются наблюдениями.
- **M85 (multiple-cursors, P-009/S-064/ADR-0025) — в работе:** ревью
  постановки 0/5/9 закрыто правками (`27be751`); T-361 спайк закрыт
  владельцем 2026-12-10 (2 круга, OQ-S064-1…3 подтверждены) — код на
  ветке `spike/t-361-mc`, отчёт в main. T-362 (ядро) in-progress.
  Контракты T-362…T-364 уточнены по находкам ревью/спайка
  (двухступенчатый chordFor, коллизии курсоров, фолбэк IME-diff,
  оконный контроллер, point VM).
- **M86 (occur-edit, S-065/ADR-0026) — готов к старту после M85:** ревью
  постановки 0/6/5 закрыто правками (`27be751`): штатный fingerprint-CAS
  вместо «CAS по sourceRevision», stale-токен до guard, состояние после
  отказа, метаданные после успеха, undo-пакет; контракты T-366…T-369
  уточнены. Эталон — Emacs 31.1 `replace.el` (проверен по локальному бандлу).

## Следующие шаги (порядок)

1. **T-364 (UI/IME/VM, in-progress) + остаток T-363 (AC-2) атомарно:**
   реестр forEditor (8 mc-команд) + диспетчеры runEditorCommand +
   паритет-стражи (keymap↔registry, registry↔dispatcher); MultiCursorState
   в VM, fan-out исполнение, point из VM (находка 3), синхронный схлоп
   selection (находка 4), фолбэк M-4 (находка 5), модификаторы после
   префикса (находка 1), оконный контроллер, рендер fake-курсов, modeline
   mc:N; instrumented EditorMultiCursorTest. Закрыть T-363 после AC-2.
2. **T-365** — гейт M85 (Maestro-флоу, перф 100 курсоров/400k, visual,
   полный гейт, деплой, dogfood). Затем M86 (T-366…T-369).
3. **M86 (T-366…T-369)** — после M85; вход T-366 (ревью S-065/ADR-0026)
   выполнен, находки F-1…F-11 закрыты правками contracts.
4. Отложенные (по запросу): OQ-S062-2, m-1/m-2(б)/T-2 ревью M84; наблюдения
   M83; наблюдение 3 спайка (C-n+mark не расширяет регион) — кандидат в
   отдельный дефект, сообщить владельцу.
5. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец).

## Подводные камни (проверено этой сессией)

- **Maestro умеет буквы повестки через `inputText`** (IME-коммит в
  KeyHostView.commitText → Keymap, T-328): `pressKey` букв по-прежнему нельзя
  (OQ-S053-4), но inputText — штатный путь простых клавиатур; флоу 81 это
  использует. C-u/аппаратные хорды — только instrumented.
- **Tap по item палитры в scratch-флоу — по тексту ОПИСАНИЯ** (уникален), не
  по id (testTag item в unmerged-дереве, Maestro его не видит) и не по id-тексту
  (совпадает с текстом поля ввода — тап уходит в поле).
- **Planning-строка с двумя ключами** — канон Org и write-пути PlanningEdit;
  парсер обязан читать все ключи (T-359). Регрессия видна как «запись успешна,
  повестка не изменилась» + `perf.index.file deadline=N` не растёт.
- **Отложенный onClick тапа (~300 мс):** между tapOn и буквой — ассерт строки
  (латентность Maestro); паттерн tap→ENTER флоу 80 эмпирически зелёный.
- **Мутационный контроль паритет-стражей:** пересечение `names ∩ registry`
  вакуумно для новых имён — классифицируй whitelist'ом движений (M-1 ревью).
- Прежние уроки (Maestro-шарды параллельно, --only включает 00, uimode-тоггл
  ломает adb-навигацию → scratch zz-флоу, waitUntil(Selected) не waitForIdle,
  мутационный контроль репродьюсеров) — в [testing-flaky.md](testing-flaky.md)
  и историях T-352/T-353/T-354.

## Машинные заметки

- `. scripts/env.sh` перед Gradle/adb/эмулятором. Эмулятор — только
  `scripts/avd.sh start` (headless); второй AVD — `AVD=andromacs_test2`.
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test
  :core:emacs:test :core:parser:test`; Rust: `(cd rust/org-parser && cargo test)`.
- Полный гейт — `scripts/check.sh` + `scripts/connected-shard.sh`
  (полнота **470**, EXPECTED_TOTAL в скрипте) + Maestro шардингом ×2 (44 флоу).
- Instrumented точечно: `-Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`;
  тесты редактора — 6 классов, ключи только `pressKey` (OQ-056).
- Деплой (R-DEPLOY): сборка ПОСЛЕ коммита → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md) + dogfood-чек-лист в task-файле.
- Конец рабочего блока: `scripts/avd.sh stop` (оба AVD), `adb kill-server`,
  `./gradlew --stop` + kill демонов по jps (RAM-политика AGENTS.md).
- Отчётность: таблица последнего хода `scripts/turn-report.sh` (полная история
  `--history` — по запросу владельца); ntfy-пуш — строго последний tool-call
  хода (`~/.config/opencode/ntfy-attn.sh`).
- Эталон поведения P-009 — исходники magnars/multiple-cursors.el (master,
  сняты 2026-12-10): README, `mc-edit-lines.el`, `mc-mark-more.el`,
  `multiple-cursors-core.el`; копия во временной папке
  `/private/var/folders/ff/wygk2lmj7_j30q0d0l4qbd6w0000gn/T/opencode/mc-src/`
  (может быть очищена — перечитать с GitHub raw). Ключевые факты уже в §1
  пропозала; код пакета НЕ копировать (GPL, §8 P-009).