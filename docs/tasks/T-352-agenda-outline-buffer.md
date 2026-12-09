# T-352: Повестка и outline на буфере — point/mark, тап, спаны

- **ID:** T-352
- **Статус:** `in-progress` (круг 1: буфер повестки готов, JVM зелёные; instrumented/outline/Maestro впереди — см. «Точка возобновления»)
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-2…FR-5, FR-7
- **Движок (R-ENGINE):** `нативно`

## Цель

Повестка и outline используют `ListBuffer` (T-351): символьный point/mark,
регион и `M-w` по тексту, тап ставит point, открытие — RET/двойной тап;
строковые курсоры этих поверхностей удалены.

## Файлы

- `app/.../feature/agenda/AgendaViewModel.kt`, `AgendaScreen.kt`, `AgendaLayout.kt`
  (AgendaCursor — удалить после миграции), `AgendaRowText.kt` (проекция строк);
- `app/.../feature/outline/OutlineViewModel.kt`, `OutlineScreen.kt`;
- `app/.../ui/list/ListCursor.kt` — удалить, если потребителей не осталось;
- тесты: JVM议程/outline VM + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс (миграция на хук инъекции);
- запрещено: save-pipeline, KeyHost/Keymap API (S-060), testTags строк, журнал.

## AC

- AC-1 (TC-3): символьный регион и `M-w` копии фрагмента в общий kill-ring;
  баннер региона — в символах.
- AC-2 (TC-4): одиночный тап ставит point (не открывает), двойной/RET открывает.
- AC-3 (AC-6 S-061): `AgendaCursor`/`ListCursor` не используются повесткой/outline;
  журнал и testTags сохранены.
- AC-4: затронутые unit/instrumented зелёные; Maestro повестки/outline точечно.

## Карта правок (разведка 2026-12-09)

- Повестка: `AgendaViewModel.kt` — `cursorKey/markKey` (~108–113), движение
  (~596–624), `setCursor/clearCursor` (~636–646), mark/region/regionText
  (~648–715), `rowTexts/rowTextOf` (~723–745); `AgendaLayout.kt` — items/types
  (~23–110), `AgendaCursor` (~423–530, удалить после миграции);
  `AgendaScreen.kt` — `inRegion/onHostCommand` (~1189–1246), рендер строк
  (~1411–1429), `AgendaRowShell` (~2004–2057, спаны point/региона сюда);
  тексты строк — `AgendaRowText.row` / `AgendaWeekText.row` (чистые JVM).
- Outline: `OutlineScreen.kt` — LazyColumn (~1727–1736), теги строк (~2042),
  KeyHost (~1363); курсора строк сейчас нет.
- Буфер: `ListBuffer` (`:core/editor`, T-351 готов). Тексты заголовков
  дней/секций/сетки extracting в чистые билдеры — часть задачи.
- **Жесты-исключения:** тап по заголовку секции = свёртка (S-023, флоу 75/85) —
  сохранить; свайпы/long-press меню не трогать (P-006 §8).
- **Maestro-миграция:** одиночный тап по строке больше не открывает → флоу,
  тапающие строки повестки/outline, переводить на двойной тап/RET. Список
  снять в начале задачи: `grep -n 'tapOn' .maestro/*.yaml` по текстам строк
  (известные: 80 «Задача из прошлого», 35/36 outline-строки; заголовки
  секций 75/85 НЕ трогать). Точечный прогон затронутых флоу обязателен.
- **Тесты:** JVM VM-тесты курсора/региона + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс; копия региона в instrumented —
  внедряемый колбэк, не системный буфер (урок T-315 ч.2).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
.maestro/run.sh --only 00,<флоу повестки/outline> --keep-emulator --device emulator-5554
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
| 2026-12-09 | **Круг 1 (primary, qwen4max): буферная модель повестки реализована, JVM зелёные.** См. «Точка возобновления» ниже. Instrumented-миграция повестки частично, outline/Maestro не начаты. Круги: 1 (не завершён). |

## Точка возобновления (2026-12-09, круг 1 — НЕ завершён)

> Дерево: `main` + JVM компилируются и зелёные; **androidTest НЕ компилируется**
> (миграция instrumented не завершена). НЕ коммитить КОД до зелёного androidTest.
> Handoff-документы зафиксированы отдельным docs-коммитом; код T-352 — в рабочем
> дереве (не закоммичен), продолжать в том же каталоге.

### Готово и проверено ✅

- **`core/editor/.../ListBuffer.kt`**: реализует `MotionDocument` (переиспользует
  `EmacsMotion` S-047); `text` — `by lazy`, `length` — арифметический getter
  (NFR-1 для outline 400k). `:core:editor:test` зелёный.
- **`feature/agenda/AgendaBufferText.kt`** (НОВЫЙ): `lines(items, state, locale,
  sectionTitleOf)` — строка буфера на каждый `AgendaLayoutItem` (заголовки
  дней/секций/сетка/now + строки задач); `rowText(row, state)`; `rowLineIndices`;
  `shouldFollow(prevLine, curLine, prevRowOrdinal, curRowOrdinal)` — правило
  автоскролла T-307 в проекции offset→строка; `defaultSectionTitle` (ru-константы).
- **`AgendaViewModel.kt`**: `AgendaUiState.cursorKey/markKey` → `point: Int = 0` /
  `mark: Int? = null`. Кэш layout+буфера (`LayoutKey`, пересборка только при смене
  данных/раскладки). `move(command: EmacsMotion.Command, source, pageLines)`;
  `setPoint(offset)`; `setMark/clearMark/markActive`; `regionBounds(): Pair<Int,Int>?`;
  `regionText(): String?` (без faces); `rowTexts(): List<String>` (без faces);
  `cursorEntryOf` через проекцию; `placePointForTodo(source)`; `layoutOf/bufferOf/
  rowLineIndicesOf` (публичные, мемоизированные). Reanchor по identity записи в
  offset-ах (`reanchorPoint`), mark снимается при пересборке. Конструктор:
  `locale`, `sectionTitleOf` (factory тоже).
- **`AgendaScreen.kt`**: буфер строится в экране (remember) + VM (кэш) — идентичны
  по построению. Спаны point/региона внутри строк (`withPointRegionSpans`);
  `AgendaRowShell` — одиночный тап ставит point (`tapColumn` через
  `TextLayoutResult.getOffsetForPosition`, пассивный захват позиции Initial-pass +
  window-координаты), двойной открывает, long-press меню; заголовки дня/сетки/now —
  тап→point (`detectTapGestures`), секции — свёртка. Баннер региона в символах
  (`agenda_mark_region` = «Mark · регион %1$d»). Keymap: `C-f/b`=forward/backward-char,
  `n/p/C-n/C-p`=next/previous-line, `C-a/e`, `M-f/b`; `f/b`=неделя. `onHostCommand`
  резолвит движения по `EmacsMotion.Command.logName`. Колбэки экрана:
  `onMove(Command, String)`, `onSetPoint(Int)`, `regionText: () -> String?`,
  `rowTexts: () -> List<String>`; УДАЛЕНЫ `onCursorMove/onCursorTo/regionRows`.
  Автоскролл: `previousPoint`/`previousLayout` + `shouldFollow`. Страницы —
  `pageCursor` клампит point к видимой строке (колонка сохраняется).
- **УДАЛЕНЫ**: `AgendaCursor` (из `AgendaLayout.kt`), `ui/list/ListCursor.kt`,
  `ListCursorTest.kt`.
- **JVM-тесты мигрированы и зелёные** (`:app:testDebugUnitTest` + `:core:editor:test`
  = 0 падений): `AgendaViewModelTest`, `AgendaCursorContractTest`,
  `AgendaMarkRegionTest`, `AgendaKeymapTest`, `AgendaLayoutTest`.
- **`AgendaCursorFocusTest.kt`** (instrumented) мигрирован полностью (буферный
  харнесс: `bufferOf/pointRowKey/firstRowPoint/movePoint/cursoredState`).

### Осталось ⏳ (порядок)

1. **`AgendaScreenTest.kt`** (~50 ссылок на старый API): хелперы уже добавлены
   (`bufferOf/pointRowKey/firstRowPoint/rowOffset/movePoint/stateOnRow`),
   `setCursorContent` мигрирован, 4 RET-состояния → `stateOnRow(1)`. ДОМИГРИРОВАТЬ:
   `cursor_nThenP` (ассерты `stateOf().cursorKey` → `pointRowKey`),
   `cursor_hardwareKeysAreBlockedWhileTheFileDrawerIsOpen`, `week_fThenB`,
   `imeLettersBecomeCommandsAndNeverReachTheField`, `imeRussianLayoutLettersCommandLikeLatin`,
   `cursor_tCyclesTodo…`, `setRegionContent` (mark/point offset-ы, `regionBounds`,
   без `ListCursor`), recenter-тесты (×2). Паттерн: `onCursorMove`→`onMove`,
   `state.cursorKey`→`pointRowKey(state)`, `assertNull(cursorKey)`→`assertEquals(0, point)`.
2. **`KeysReviewReproTest.kt`** (~20 ссылок): харнесс `applyMark`/`regionRowsOf`/
   `rowTextsOf` (стр. ~545–611) → offset-модель; `onCursorMove`→`onMove`,
   `onCursorTo`→`onSetPoint`, `regionRows` убрать; `lineOf(cursorKey)` → проекция
   point→строка; ассерты `markKey`/`cursorKey` → `mark`/`pointRowKey`. Убрать импорты
   `AgendaCursor`/`ListCursor`.
3. **`AgendaFocusRestorationTest.kt`** (4 ссылки, стр. ~204–213): `cursorKey`/
   `onCursorMove`/`AgendaCursor.move` → point/onMove.
4. **`SharedKillRingFlowTest.kt`**: проверить баннер `agenda-mark-modeline`
   (ассертит только displayed — вероятно ок, но копия региона теперь символьная).
5. Прогон затронутых instrumented (R-INSTR): `AgendaScreenTest`,
   `AgendaCursorFocusTest`, `AgendaFocusRestorationTest`, `KeysReviewReproTest`,
   `SharedKillRingFlowTest`. Visual sanity. Коммит только зелёным.
6. **Outline** (main + `OutlineScreenRobolectricTest` ~12 тап-тестов): буфер из
   flatten raw-slices видимых строк (`OutlineFaceText.rawSlice`, БЕЗ ellipsis в
   тексте буфера; сдвиг «…» +1 на `slice[0].length` для свёрнутых строк учитывать
   в тап→offset и спанах). point/mark hoisted (VM или экран). `outlineKeymap`:
   добавить движения + set-mark-command/kill-ring-save/ret. Одиночный тап→point,
   двойной→меню строки (`refileMenuOpen`), long-press→сужение (не трогать),
   pending-тап→команда (не трогать). Спаны point/региона в `rawRow`. `M-w`→kill-ring.
   Баннер региона (AC-2). Убрать `ListCursor`-потребителей (их нет — outline не
   использовал курсор).
7. **Maestro**: одиночный тап строк → doubleTapOn/RET. Флоу: `80` (повестка
   «Задача из прошлого»), `35`/`39`/`fold_persist`/`98` (outline-строки → меню).
   Pending-тапы (`39a`, `98` после pending-команды) — одиночный тап СОХРАНИТЬ.
   Заголовки секций `75`/`85` НЕ трогать. `doubleTapOn` в репо ещё нет (новый
   синтаксис). Точечный прогон `--only 00,<затронутые>`.
8. Независимое ревью пакета M83 (R-REVIEW-IND) перед закрытием.

### Паттерны миграции тестов (установлены в круге 1)

- Буферные хелперы (см. `AgendaCursorFocusTest`/`AgendaScreenTest`):
  `bufferOf(state) = ListBuffer(AgendaBufferText.lines(AgendaLayout.items(state), state))`;
  `pointRowKey(state)` = ключ item на `buffer.rowOf(point)`;
  `firstRowPoint(state)` = offset первой строки задачи; `rowOffset(state, startLine)`;
  `movePoint(state, cmd) = EmacsMotion.move(bufferOf(state), state.point, cmd).offset`.
- Stateless-экран НЕ ставит point сам (это делает VM): в тестах начальное состояние
  `point = firstRowPoint(base)` / `stateOnRow(N)`, иначе point=0 на заголовке.
- Колбэки: `onMove = { cmd, _ -> state = state.copy(point = movePoint(state, cmd)) }`;
  `onSetPoint = { offset -> state = state.copy(point = offset) }` (тап/поиск/страница).
- Семантика: `n/p` ходят по строкам буфера (ВКЛЮЧАЯ заголовки), `C-f/b` — по символам.
  Начальный point (VM) — первая строка задачи. Reanchor по identity сохранён
  (S-053 FR-8), mark снимается при пересборке (S-061 §8).

### Решения/интерпретации круга 1 (для ревью)

- Reanchor по identity записи в offset-ах СОХРАНЁН (публичное поведение S-053 FR-8),
  хотя edge §8 спеки говорит «clamp»: это супerset (clamp — fallback при исчезновении
  записи). Mark снимается при пересборке — строго по §8.
- Текст буфера строки WEEK/LIST = `AgendaRowText.row(...).text` (БЕЗ колонки времени
  и хвоста тегов — как прежний `regionText`/isearch-корпус). Тап по колонке времени/
  тегам клампится в начало/конец строки.
- `regionText`/`rowTexts` больше не принимают faces (текст буфера palette-independent).
