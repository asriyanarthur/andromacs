# T-367: occur-edit клавиши/UI — режим OCCUR_EDIT, рендер строки, ввод

- **ID:** T-367
- **Статус:** `done` (2026-12-10, 1 круг; старт по команде владельца
  «пока я проверяю продолжи разработку»; M85 dogfood у владельца —
  R-DEBT 1 из 2, поведения независимы; после T-366 `ad7002a`;
  коммит `11c8ac5`; ревью пакета — T-369)
- **Milestone:** M86
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  FR-1/FR-3/FR-4/FR-8, TC-3/TC-5; [ADR-0026](../adr/0026-occur-edit-batch-apply.md)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin
  (клавиатурный слой/UI); Org-семантика не затрагивается (R-ENGINE).

## Контекст

`OccurScreen.kt` (~1150 стр.): `ListBuffer` + `LazyColumn/itemsIndexed`
(~L815–870), `OccurMatchRow` (~L981+, `highlightedText(match.text,
match.spans, …)`), point/mark hoisted (~L430–431), тап→point (~L465–470),
RET/двойной тап→jump, `occurKeymap()` L1129–1150 (занято: `n`/`p`, `C-n/p`,
`C-f/b`, `C-a/e`, `M-f/b`, `M-<`/`M->`, `C-SPC`/`C-@`, `M-w`, `RET`,
`M-s`=Absorb; **свободны `e`, `C-c`, `C-c C-c`, `C-c C-k`**). Ввод —
`KeyHostView` (`app/.../ui/keys/KeyHostView.kt`): `commitText` L139,
`setComposingText` L146 поглощён (остаётся), `deleteSurroundingText` L148.
Ядро edit-состояния — T-366.

## Описание работы

1. `core/keys`: `KeyMode.OCCUR_EDIT`; read-only OCCUR: `e` →
   `occur-edit-mode`, `C-c C-c` → `occur-mode-goto-occurrence` (прыжок,
   как RET). OCCUR_EDIT: голые символы — self-insert (коммиты и key-события
   без модификаторов), `n`/`p`/`e`/`r` — текст; хорды движений наследуются;
   `C-c C-c` → `occur-cease-edit`, `C-c C-k` → `occur-abort-edit`, `C-g` →
   `keyboard-quit` (режим жив), `RET` — newline-обрезка (FR-2), `DEL` —
   удаление назад внутри строки.
2. UI: строка под point в edit-режиме — отредактированный текст +
   курсор-спан; dirty-индикатор строки; modeline «Occur-Edit» + dirty-счётчик;
   подсказка входа «Editing: C-c C-c применить, C-c C-k отменить»;
   пересборка одной строки (гибрид S-061). Тап в edit-режиме → point внутри
   строки (`TextLayoutResult.getOffsetForPosition`, урок T-315).
   Модель point (ред. F-3 ревью): `OccurEditState` живёт в
   `OccurViewModel` (единственный владелец текстов; поворот экрана —
   правки сохраняются, ред. F-9); в OCCUR_EDIT `ListBuffer` пересобирается
   из отредактированных текстов на каждое изменение текста (исключение
   из S-061 FR-2, снапшот ≤1000 строк); point/mark — offset'ы этого
   буфера, `M-w`/регион копируют отредактированный текст; при укорачивании
   строки mark/point клампятся, offset'ы остальных строк пересчитываются.
   Find-панель в edit-режиме ищет по отображаемому тексту (ред. F-7).
3. Ввод: `commitText`/`deleteSurroundingText` в OCCUR_EDIT маршрутизируются
   в `OccurEditState` (не в командный резолв); `setComposingText` поглощён
   как сегодня (не-цель S-065).
4. Instrumented: расширение `OccurScreenTest` (инъекция `KeyInput`,
   S-060 FR-11) — вход/набор/обрезка newline/no-join/тап/выходы;
   visual sanity light/dark.

## Уточнения контракта (primary, старт 2026-12-10)

1. **Self-insert hook:** `KeyHostController.onUnboundInput: ((KeyInput) -> Unit)?`
   (аддитивно, default null — прочие поверхности не затронуты): вызывается на
   `Resolution.Unbound` ВНЕ активного префикса и вне panelOwned. Экран ставит
   hook только в OCCUR_EDIT: key-события без модификаторов →
   `Layouts.charFor(key, shift)` (новая чистая функция `:core:keys`) → вставка.
   **Целый коммит:** нормализатор дробит коммит посимвольно — обрезка `\n`
   (FR-2) на посимвольном пути вставила бы хвост после newline; поэтому
   `KeyHostView.onRawCommit` + `KeyHostController.onCommitText` перехватывают
   ЦЕЛОЙ коммит (одна операция `insert`, ядро обрезает по первый `\n`/`\r`).
   Перехват гасится окном модификаторов (хорды ЙЦУКЕН — прежний путь),
   активным префиксом и panelOwned. `performImeText` тест-хелпер переведён на
   путь `commitText` (`offerImeCommit`) — вне edit поведение прежне.
   Ctrl/Alt/Meta — команды, не текст; «undefined key» префикса текст не
   вставляет. Аппаратный Caps Lock в key-событиях не учитывается (metaState
   CAPS не входит в `Mods`); UK-коммиты несут регистр сами — наблюдение,
   не блокер.
2. **Карта OCCUR_EDIT:** родитель — `Keymaps.root` (НЕ occurKeymap: голые
   `n`/`p` не должны наследоваться как движения); движения-хорды, `C-SPC`/`C-@`,
   `M-w` продублированы явно; `M-s` — Absorb (паритет read-only occur).
   `ENTER` → `newline` (вставка `\n` → обрезка ядром = no-op, FR-2),
   `BACKSPACE` → `delete-backward-char` (имена — whitelist фундаментальных
   команд, паттерн EditorKeys; паритет-страж T-368 их учитывает).
   Прочие хорды (`C-k`/`C-y`/`C-w`/`M-d`/`C-/`/Delete…) не биндятся → Unbound
   (ред. F-7). Self-insert не журналируется (паритет редактора: набор текста
   не пишет `ui.*.key`); командные клавиши журналит KeyHost как прежде.
3. **cease-edit — seam T-368:** `OccurViewModel.ceaseEdit()` в T-367 возвращает
   `false` (apply не подключён), режим ЖИВ, подсказка «Применение правок пока
   не доступно» — правки не теряются молча. T-368 заменяет тело на apply+выход
   (FR-5). Abort (`C-c C-k`) реализован полностью (FR-6: отброс+выход+журнал
   `ui.occur.edit_abort discarded=N`).
4. **testTags (уточнение §7 S-065):** `occur-edit-indicator` — modeline
   «Occur-Edit · N» (статическая строка под count/stale, не overlay — не
   конфликтует с region-modeline); `occur-edit-row-<line>` — маркер dirty
   «●» в строке (есть только у dirty-строк в edit-режиме); `occur-edit-hint` —
   подсказка входа, `occur-edit-message` — сообщения (abort/seam/пустой
   снапшот), авто-скрытие 3 с (паттерн noMarkBanner). `occur-match-<line>`
   сохранён.
5. **Point/mark:** point экрана — offset пересобранного буфера; edit-операции
   синхронизируют `OccurEditState.withPoint(line, col)` ДО операции и кладут
   point из состояния ПОСЛЕ (синхронно, урок T-353 «серия клавиш обгоняет
   рекомпозицию»); mark внутри изменённой строки клампится к её концу, в
   остальных — пересчитывается `offsetOf` под сдвиги. **Ред. ревью M86
   (находки 4, 7, 10):** mark в редактируемой строке держится за текстом
   (`occurMarkColumnAfterEdit`: правка до него сдвигает, накрывшая — в начало
   изменения); при выходе из режима point клампится к строке edit-сессии;
   спаны подсветки dirty-строки считаются по отредактированному тексту.
   **Круг 2 (N3–N6):** точка edit-сессии хранится парой (row, col)
   (`rememberSaveable`, поворот), кламп при выходе идёт по ней, а не по
   offset'у; движения экрана округляют point до границы кодпоинта (вперёд —
   за суррогатную пару, прочие — перед ней); диапазон правки для mark —
   точный (обе операции правят в point), не выведенный из префикса/суффикса. Операции читают живой
   буфер из `editState.texts` (не композиционный remember). Поворот: point
   восстанавливается из VM-состояния эффектом; mark — сбрасывается (правки
   сохраняются, F-9; регион между поворотами не гарантирован).
6. **Lifecycle FR-7:** уход с экрана — `DisposableEffect` в `OccurRoute` с
   проверкой `Activity.isChangingConfigurations` (поворот/uimode — правки живы,
   VM activity-scoped); новый запуск occur/kill слота — коллектор
   `registry.occur` в VM сравнивает идентичность снапшота со снапшотом входа.
7. **Двойной тап в edit-режиме инертен** (паритет RET: RET в edit — обрезка
   newline, не прыжок; прыжок ушёл бы с экрана и отбросил правки FR-7).
   Одиночный тап ставит point внутри строки (урок T-315, `tapColumn`).
8. **Find-панель (ред. F-7):** корпус в edit-режиме — отображаемые
   (отредактированные) тексты; режим жив, фокус панели забирает буквы.

## Acceptance criteria

- AC-1: TC-3 — резолв режима (self-insert голых, `n`/`p`/`e` текст, хорды,
  `C-c C-c`/`C-c C-k`/`C-g`, read-only `e`/`C-c C-c`); существующие режимы
  не затронуты (тесты зелёные без правок ожиданий).
- AC-2: TC-5 — сценарии S-065 §4 (шаги ввода/рендера) на эмуляторе через
  инъекцию; dirty-индикатор и modeline видны; testTags `occur-*` сохранены.
- AC-3: пересобирается одна строка, не список (проверка по коду/тесту);
  visual light/dark читаемы.
- AC-4: read-only occur вне edit-режима ведёт себя прежне (кроме новых
  `e`/`C-c C-c`); `ListBuffer` immutable.

## Definition of done

AC выполнены; unit + connected затронутых классов (R-INSTR); visual sanity
до коммита; docs обновлены; коммит Conventional; ревью пакета — T-369.

## Dogfood-чек-лист

Не применимо (продуктовый dogfood — T-369).

## Необходимые тесты

- unit `:core:keys`: `LayoutsCharForTest` (charFor, 5 тестов);
- unit `:app`: `OccurEditKeysTest` (TC-3 резолв + selfInsertChar + 2 мутации,
  14 тестов), `OccurViewModelTest`-расширение (enter/update/abort/cease-seam/
  lifecycle, 12 новых), `KeyHostControllerUnboundTest` (hooks, 9 тестов,
  Robolectric);
- instrumented: `OccurScreenTest`-расширение (18 новых edit-кейсов, всего
  60/60), `EditorMultiCursorTest` (регресс + репродьюсер коммит-пути C-c C-<
  для dogfood M85 п.3 — коммит `e47414d`), `KeyHostTest`, `AgendaScreenTest`,
  `AgendaCursorFocusTest`, `AgendaFocusRestorationTest`, `KeysReviewReproTest`
  (R-INSTR, затронутый IME-путь).

## Результат (2026-12-10, круг 1)

- Реализация полная (контракт + уточнения 1–8): KeyMode.OCCUR_EDIT,
  occurEditKeymap (root-родитель), read-only `e`/`C-c C-c`; self-insert
  hook + перехват целого коммита; OccurEditState в VM (enter/update/abort/
  cease-seam/discard); lifecycle (DisposableEffect + isChangingConfigurations,
  коллектор идентичности снапшота); рендер (modeline/dirty-маркер/подсказка/
  сообщения), find по отображаемому тексту, M-w по отредактированному,
  тап→point, двойной тап инертен в edit.
- **Гонка серии клавиш (найдено instrumented, круг 1):** композиционная
  проекция editState отстаёт — вторая правка теряла первую; фикс —
  `editStateLive` (прямое чтение VM) для обработчиков.
- check.sh SUCCESS; JVM затронутые зелёные; connected: OccurScreenTest
  **60/60**, EditorMultiCursorTest/KeyHostTest/agenda-классы/KeysReviewRepro
  зелёные; Maestro точечный 00,99,101 — PASS (read-only occur без регресса).
- **Мутационный контроль (3 мутации, red→green):** (1) ctrl-фильтр
  selfInsertChar отключён → 2 JVM-теста red; (2) перехват целого коммита
  отключён → editMode_newlineTruncated red (хвост после \n вставлялся);
  (3) пересчёт mark отключён → editMode_markClamps red. Восстановлено,
  OccurScreenTest 60/60 green.
- **Visual light/dark PASS** (`build/visual-sanity/occur-edit-t367/`):
  modeline «Occur-Edit · 1», dirty-маркер «●», курсор-спан читаемы в обеих
  темах; uimode-тоггл (пересоздание activity) правки СОХРАНИЛ (F-9) —
  иерархия dark содержит «Occur-Edit · 1» и «XYZ». Одноразовый zz-флоу
  (IME-коммиты 'e'/'XYZ' через KeyHostView) удалён после прогона.
- Деплой — на гейте T-369 (паттерн M85; APK владельца для M85-dogfood
  не перезаписывается).

### Самопроверка AC

- **AC-1:** OccurEditKeysTest (резолв OCCUR_EDIT/read-only, selfInsertChar,
  2 мутации); существующие режимы — EditorMcKeysTest/Editor+AgendaKeymapParity/
  KeymapRegistryNamesTest зелёные БЕЗ правок ожиданий; KeyHostTest/agenda
  instrumented зелёные (IME-путь не затронут).
- **AC-2:** OccurScreenTest 18 новых edit-кейсов (вход/набор IME+hardware/
  обрезка/no-join/движения/abort/C-g/cease-seam/find по отредактированному/
  M-w/тап/двойной тап/read-only прыжок/undefined-префикс/новый occur/уход/
  кламп mark/ЙЦУКЕН-коммиты); testTags occur-* сохранены (42 прежних теста
  зелёные), новые — occur-edit-indicator/occur-edit-row-<line>/
  occur-edit-hint/occur-edit-message.
- **AC-3:** пересборка одной строки — base-remember строки по rowText
  (D-3 паттерн), буфер — remember по структурному равенству текстов;
  visual light/dark читаемы (артефакты выше).
- **AC-4:** read-only occur прежне (прежние тесты без правок ожиданий);
  ListBuffer/OccurScan/OccurSnapshot не изменены (git diff только
  контрактные файлы + аддитивные hooks).

## Риски

- Голые буквы раньше были командами (`n`/`p`) → режим строгий: вне
  OCCUR_EDIT поведение прежнее (тесты-регрессы).
- IME-эхо на KeyHostView → маршрутизация коммитов только в edit-режиме,
  журнал сырых событий — спайк-паттерн T-325 при необходимости.

## Зависимости

- От: T-366; на: T-368.

## Оценка сложности

L (1,5–2 дня)

## Затронутые файлы

- `core/keys/src/main/java/com/example/andromacs/core/keys/Keymap.kt` (KeyMode)
- `core/keys/src/main/java/com/example/andromacs/core/keys/Layouts.kt` (charFor — уточнение 1)
- `core/keys/src/main/java/com/example/andromacs/core/keys/KeyNormalizer.kt` (currentMods — уточнение 1)
- `app/src/main/java/com/example/andromacs/ui/keys/KeyHost.kt` (onUnboundInput/onCommitText — уточнение 1)
- `app/src/main/java/com/example/andromacs/ui/keys/KeyHostView.kt` (onRawCommit — уточнение 1)
- `app/src/androidTest/java/com/example/andromacs/ui/keys/ScreenKeyTestSupport.kt` (performImeText — уточнение 1)
- `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/occur/OccurViewModel.kt`
  (OccurEditState-владелец, пересборка ListBuffer)
- `app/src/main/res/values/strings.xml` (строки edit-режима)
- `app/src/androidTest/java/com/example/andromacs/feature/occur/OccurScreenTest.kt`
- unit-тесты `:core:keys`, `:app`

## Точка возобновления

Задача закрыта 2026-12-10 (круг 1, коммит `11c8ac5`). Следующая — **T-368**
(apply/write-path): seam готов — `OccurViewModel.ceaseEdit()` возвращает
false (режим жив, подсказка «Применение правок пока не доступно»); T-368
заменяет тело на apply+выход (резолв цели/stale-токен/guard T-366
`planApply`/`rescanMatches`), добавляет M-x-команды
(`occur-edit-mode`/`occur-cease-edit`/`occur-abort-edit`/
`occur-mode-goto-occurrence` — имена-константы OCCUR_CMD_* в OccurScreen.kt)
и паритет-страж (whitelist «newline»/«delete-backward-char»).
Instrumented-кейс `editMode_ceaseSeamKeepsModeAndEdits` T-368 перепишет под
apply. Контракт — [T-368](T-368-occur-edit-apply.md).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
| 2026-12-10 | Контракт уточнён по ревью постановки S-065 (F-3/F-7/F-9): OccurEditState в OccurViewModel, пересборка ListBuffer из отредактированных текстов, point/mark-модель, find-панель по отображаемому тексту, поворот |
| 2026-12-10 | Круг 1 (primary, qwen4-max): старт по «пока я проверяю продолжи разработку»; уточнения контракта 1–8 (self-insert hook + перехват целого коммита, root-родитель карты, cease-seam T-368, testTags, point/mark-синхронизация, lifecycle, двойной тап инертен, find-корпус); реализация + тесты (JVM +40, instrumented +18); найдена и исправлена гонка серии клавиш (editStateLive); мутационный контроль 3 мутации red→green; check.sh SUCCESS; connected 60/60 + 5 классов; visual light/dark + uimode-тоггл F-9; Maestro 00/99/101 PASS; коммит `11c8ac5`; статус done |
