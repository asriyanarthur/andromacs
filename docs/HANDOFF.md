# HANDOFF — точка возобновления (2026-12-10; M85 ЗАКРЫТ — dogfood п.1–7 + T-370/T-371/T-372 подтверждены, R-DEBT 0; T-373 дефект сужения/yank — root-cause подтверждён, фикс следующей сессией; M86: далее T-368; контур остановлен в конце блока)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md),
> [BACKLOG.md](BACKLOG.md). **Приоритет — [T-373](tasks/T-373-narrowed-yank-boundary.md)**
> (дефект сужения/yank, root-cause подтверждён, фикс не реализован): читать
> task-файл → репродьюсер `EditorNarrowedYankTest` (red, В РАБОЧЕМ ДЕРЕВЕ,
> не закоммичен) → R-ARCH бриф по байтовой границе сужения → реализация.
> Параллельно/далее — M86 [T-368](tasks/T-368-occur-edit-apply.md) (спека
> [S-065](specs/S-065-occur-edit-mode.md)).
> **M85 ЗАКРЫТ 2026-12-10** — [архив](history/milestones/M85.md) (отчёт
> пакета R-MODEL). Dogfood п.1–7 подтверждён («сработало, оба пункта»/«все
> работает»); дефекты dogfood T-370 (`C-x C-s`, `5c47119`), T-371 (выделения
> с клавиатуры, `19d2a38`), T-372 (тач-выделение при mark, `b4243ee`) —
> исправлены и подтверждены. R-DEBT = 0. Последний деплой M85 — `b4243ee`
> (sha `cf2015d4…`), [реестр](history/deployments.md).
> **T-373 (новый дефект владельца, 2026-12-10, вне milestone):** «открываем
> суженную задачу, копируем что-нибудь и вставляем в последний символ в
> задаче → следующая задача попадает в видимую часть». Root-cause
> ПОДТВЕРЖДЁН репродьюсером (red): сужение построчное, вставка БЕЗ `\n` на
> point-max (= начало строки следующей задачи) сливается с ней,
> `shiftNarrowingForMxEdit` (T-335 D-1) растит сужение на ЦЕЛУЮ слитую строку
> → следующая задача видна. Вставка С `\n` — корректна. Канон Emacs —
> байтовый EGV-маркер (конец = конец вставки, следующая задача за ним).
> **Фикс — модельное изменение S-017 (M/L, рекомендуется R-ARCH):**
> байтовая граница конца сужения + поддержание сквозь правки
> (shiftNarrowingForMxEdit / onTextChanged→replaceWindowEdit / view /
> pointMax). Дизайн и риски — в task-файле T-373 § Точка возобновления.
> Репродьюсер в рабочем дереве (не коммитить red без фикса, R-HANDOFF/T-352).
> Контур (эмулятор/демоны) остановлен в конце рабочего блока 2026-12-10
> (RAM-политика AGENTS.md); холодный старт — `scripts/avd.sh start`.
> Краш-лог владельца (Dec 7–8, getHorizontalPosition) — исторический,
> класс T-335 (кламп layout'а уже в коде); новых крашей в сессии нет
> (подтверждено журналом diagnostics 2026-12-10).
> **M86: T-367 закрыт** (`11c8ac5`): режим OCCUR_EDIT, self-insert
> (hook + целый коммит), OccurEditState в VM, modeline/dirty, lifecycle;
> 60/60 instrumented, мутации 3/3, visual light/dark + F-9.
> **Следующее — T-368 (apply/write-path):** seam готов —
> `OccurViewModel.ceaseEdit()` = false (режим жив, подсказка); имена команд
> OCCUR_CMD_* в OccurScreen.kt; ядро T-366 `planApply`/`rescanMatches`;
> instrumented-кейс `editMode_ceaseSeamKeepsModeAndEdits` переписать под
> apply. Деплой M86-продуктовый — на гейте T-369.
> **T-366 (ядро) закрыт** (`ad7002a`, 1 круг): `OccurEditState` +
> `OccurEditApply.planApply`/`rescanMatches` (`core/editor`), зависимость
> core:editor→core:parser (main); 38 unit, мутационный контроль 3 мутации.
> **M85 (multiple-cursors) — гейт зелёный, деплой выполнен, dogfood
> ожидается** (чек-лист P-009 §7 в T-365 § Dogfood, 7 пунктов). Ревью пакета
> M85 — **0 blocker / 7 major / 8 minor**
> ([отчёт](reviews/M85-S-064-review.md), диапазон `7b56dee..167d885`);
> все major + 6 minor закрыты фикс-кругом `40ca4ff` (репродьюсеры
> red→green), m-3 отклонён с обоснованием (Emacs current-column в
> point-max = len(last)), m-5/m-1 — амандменты спеки S-064.
> Гейт: check.sh SUCCESS; connected-shard **486/0**; Maestro **45/45**
> (новый флоу 110 TC-7; ретраи 99/101 — п.34, 100/39c — D-3 харнесс);
> check-90 FAIL=0; перф 100 курсоров/407k оконный — **фактор 1.2**
> (298 мс/коммит vs 241 одиночный, ANR нет); visual home+mc light/dark
> (`build/visual-sanity/20261210-164229/`, `mc-t365/`).
> Деплой — [реестр](history/deployments.md) (`55c728b`, код `40ca4ff`/
> `deaa4bd`, sha `e81205e5…`). Дерево main чистое (после handoff-коммита).
> **Следующее:** подтверждение владельца по dogfood → закрытие M85
> (архив M85, STATE/BACKLOG, отчёт пакета R-MODEL) → **M86 (T-366…T-369,
> occur-edit S-065/ADR-0026)** — готов к старту. **R-DEBT = 0**
> (M85 не подтверждён — 1 из 2 допустимых).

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
- **M85 (multiple-cursors, P-009/S-064/ADR-0025) — в работе:** T-361 спайк,
  T-362 ядро, T-363 клавиши+реестр, T-364 UI/IME/VM закрыты 2026-12-10
  (`167d885`); остался T-365 (ревью пакета → гейт → деплой → dogfood).
  Контракты T-362…T-364 уточнены по находкам ревью/спайка; аддитивное ядро
  T-364 (`replaceLastYank`, `remapOffset`) — амандмент контракта T-364.
- **M86 (occur-edit, S-065/ADR-0026) — в работе:** ревью постановки 0/6/5
  закрыто правками (`27be751`); **T-366 ядро закрыт 2026-12-10**
  (`ad7002a`): `OccurEditState` (тексты по абсолютному номеру, point,
  dirty, newline-обрезка `\n`/`\r`, no-join, revert), `planApply`
  (guard all-or-nothing по snapshot-тексту; носитель цели — EditorBuffer,
  один проход replaceRanges; Refused LINE_CHANGED/LINE_MISSING),
  `rescanMatches` (spans по dirty-строкам, переставшие совпадать
  остаются). Контракт T-366 уточнён при старте (EditorBuffer вместо
  голого targetLines — байтовая сохранность). Далее **T-367**
  (клавиши/UI/ввод), T-368 (apply/write-path), T-369 (гейт). Эталон —
  Emacs 31.1 `replace.el` (проверен по локальному бандлу).

## Следующие шаги (порядок)

1. **T-373 (дефект сужения/yank) — приоритет следующей сессии (ПОДГОТОВКА):**
   root-cause подтверждён репродьюсером (red, в рабочем дереве). Читать
   [T-373](tasks/T-373-narrowed-yank-boundary.md) § Точка возобновления →
   **готовый R-ARCH-бриф** (§ R-ARCH-бриф) → запустить субагента `architect`
   (read-only) → рекомендация/ADR-амандмент S-017 → реализация → регресс
   T-334/T-335 + editor → мутационный контроль → деплой. M85 закрыт
   (T-372 подтверждён «все работает»).
2. **T-368 (apply/write-path)** — следующая задача M86 (можно параллельно
   с T-373, поведения независимы): резолв цели (буфер/файл/недоступен),
   stale-токен → guard T-366 → CAS, отказ all-or-nothing + refresh + журнал,
   метаданные снапшота, undo-пакет, M-x-команды + паритет-страж; cease-seam и
   OCCUR_CMD_* готовы (T-367).
3. T-369 (гейт M86 + деплой + dogfood).
4. Отложенные (по запросу): OQ-S062-2, m-1/m-2(б)/T-2 ревью M84; наблюдения
   M83. Наблюдение 3 спайка (C-n+mark не расширяет регион) — закрыто T-371
   (якорь движений от курсора), подтверждено владельцем.
5. Инфраструктурные хвосты: GPLv3-разбор (до публичного релиза), подпись
   release-сборки; CI — «пока не надо» (владелец).

## Подводные камни (проверено этой сессией)

- **T-372 тач-выделение при mark (3 фактора):** (1) очередь эхо IME (T-371
  D-C) поглощает пользовательскую тач-выборку, совпавшую с недавней
  программной (mark-регион/курсор пути) — тач на поле обязан чистить очередь
  (`awaitFirstDown`), программные записи наполняют её заново. (2) Compose
  BasicTextField НЕ стреляет `onValueChange` при неизменившемся диапазоне
  (long-press слова, уже выделенного регионом) — mark снимается на ЖЕСТЕ
  (тап/long-press, drag≤touchSlop) в Initial-pass observer, не через поле;
  скролл/fling (drag>slop) mark не трогает. (3) whole-file/narrowed
  `reportSelection` молчал (`if (!windowed) return`) — выборка не доходила до
  VM: mark переживал тач, mc-master не двигался (FR-6); репортить
  `onSelectionChanged(origin+start, origin+end)` при composition==null.
  Мутационная проверяемость: observer-onClearMark маскирует D-B в тестах
  mark-cleared — нужен mc-тап (fan-out от позиции тапа), чтобы D-B был red.
- **T-371 якорь движений с mark:** поле держит РЕГИОН, и
  `fieldValue.selection.start` — сторона mark, не курсор; движения обязаны
  якориться от стороны курсора (markState: mark==start → endExclusive).
  Симптом «застревает на первом шаге» = якорь от mark. Оконный publishPoint:
  region-запрос НЕ перезаписывать collapsed (StateFlow сливает значения).
  Эхо IME с mark: чередование collapsed/region требует очереди последних
  программных выборок, одного stale-слота мало.
- **T-367 live-состояние для обработчиков:** композиционная проекция
  (`collectAsState`/`rememberUpdatedState`) отстаёт при серии клавиш без
  рекомпозиции — вторая правка читала устаревшие тексты и теряла первую.
  Обработчики читают VM напрямую (`editStateLive = { viewModel.editState.value }`);
  проекция — только для рендера/эффектов.
- **T-367 обрезка newline — на ЦЕЛОМ коммите:** нормализатор дробит коммит
  посимвольно, `\n`→ENTER, но хвост после newline продолжил бы вставляться;
  перехват `KeyHostView.onRawCommit` вне окна модификаторов/префикса/панели.
- **T-367 диалог occur в instrumented:** живёт в outline/editor-маршрутах,
  не на экране *Occur* — замена снапшота в тестах через `registry.setOccur`
  (паттерн newOccurSnapshot_recomputesFind…), не `runOccur` с occur-экрана.
- **M85 dogfood п.7:** `C-x C-s` не связан (S-047 §3 фаза 2) — save кнопкой
  `editor-save`/M-x `save-buffer`; в mc режим переживает save (run-once).
- **occur-edit ядро (T-366):** guard planApply сверяет цель с
  SNAPSHOT-текстом, не с отредактированным (иначе повторный apply молча
  проходит); носитель цели — `EditorBuffer` (разделители/BOM), голый
  `List<String>` байтовую сохранность не выражает. `core:editor` теперь
  зависит от `core:parser` в main (OccurMatch/ContentSearch) — при правках
  графа модулей учитывать. Insert обрезается и по `\r` (иначе
  replaceRanges нормализует его в разделитель и ломает строки).

- **Колонка маркировки в point-max** (D-1): `point - lineStart` даёт
  len+1 при финальном newline (фантомной строки в Emacs нет); канон —
  clamp к длине строки (`pointColumn`). Тот же off-by-one жив в
  вертикальном движении EmacsMotion (S-047, предсуществующий) —
  наблюдение, отдельная задача по запросу владельца.
- **Регион для перф/визуала в оконном режиме:** plain DPAD снимает mark
  (S-059 onSelectionChanged), C-n клампится концом окна — регион
  edit-lines за окном ими не построить; mark-all по буферу с ровно N
  вхождениями — детерминированный путь (перф-проба EditorMultiCursorPerfTest).
- **Двойной hideKeyboard в флоу** (D-3): на тихом эмуляторе M81
  rebind-raise IME после закрытия палитры попадает в окно проверки
  Maestro → «Couldn't hide»; под нагрузкой шардов не успевал. Канон:
  Back #1 — hideKeyboard (ассерт), Back #2 — pressKey BACK без ассерта;
  IME гасится drawer'ом (п.21) или повторным hide при открытом IME.
- **performCyrillicChord в редакторе — no-op** (`view == null`, T-330):
  коммит-путь с окном модификаторов в instrumented — composeKeyInput
  CtrlLeft down/up + performTextInput (прецедент ClocktableScreenTest).
- **EXPECTED_TOTAL connected = raw @Test** (486): assume-skip
  rust-пробы входит в OK-счёт без точки; «дельта raw/прогон» прошлых
  гейтов — артефакт сверки raw на более позднем коммите, не потери.
- **mc remap в тестах:** point следует за СВОЕЙ правкой и сдвигается более

- **mc remap в тестах:** point следует за СВОЕЙ правкой и сдвигается более
  ранними правками fan-out (master 3 + fake 0, вставка X → master 5, fake 1;
  не 4). Ожидания считать через все edits конец→начало; JVM-проба
  (EditorViewModelMcLargeBufferTest) ловит расхождение байт-в-байт.
- **transient-mark:** self-insert/C-j по АКТИВНОМУ mark-региону заменяет
  регион (канон delete-selection); сценарий §4.3 — сначала правка (mark'и
  сняты), потом C-j вставляет. Ожидание «C-j сразу после mark-all вставляет»
  — неверно.
- **modeline при сужении:** строка статуса кликабельна (semantics merge) —
  `editor-mc-modeline`/`editor-mark-modeline` читать `useUnmergedTree = true`.
- **visual mc на эмуляторе:** `adb shell input keycombination` (C-2 = 113 9,
  C-n = 113 42, C-S-c = 113 59 31, M-< = 57 59 55); `cmd uimode night yes/no`
  пересоздаёт activity → mc-выход по dispose — перед dark-снимком вход
  повторить. Артефакты: `build/visual-sanity/mc-t364/`.
- **Полнота connected выросла:** +10 instrumented mc (2 класса) — полный
  сьют 470 → 480; EXPECTED_TOTAL в `scripts/connected-shard.sh` обновить
  на гейте T-365 (паттерн T-354: страж полноты сверять по @Test).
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
  (полнота **486** = raw @Test; EXPECTED_TOTAL в скрипте) + Maestro
  шардингом ×2 (45 флоу, включая 110 TC-7).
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