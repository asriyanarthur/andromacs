# T-352: Повестка и outline на буфере — point/mark, тап, спаны

- **ID:** T-352
- **Статус:** `in-progress` (круг 3: 2 page-дефекта ИСПРАВЛЕНЫ — C-v/M-v больше не резолвятся как движения, harness d12 reanchor-ит point; повестка зелёная; outline/Maestro впереди — см. «Точка возобновления»)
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
| 2026-12-09 | **Круг 2 (primary, qwen4max): instrumented-миграция повестки ЗАВЕРШЕНА, androidTest компилируется, 134/136 зелёные.** Мигрированы `AgendaScreenTest` (курсор/регион/recenter/ime/week + `itemTap`→doubleClick + `mxHeadingCommand`→waitUntil), `AgendaFocusRestorationTest`, `KeysReviewReproTest` (harness/lineOf/d13), `SharedKillRingFlowTest` (символьный регион: +1 `n` на каждый ассерт строки). ОСТАЛИСЬ 2 page-теста (дефекты миграции круга 1, см. ниже). Outline/Maestro не начаты. Круги: 2 (не завершён; причина доп. круга — дефект). |
| 2026-12-09 | **Круг 3 (primary, qwen4max): 2 page-дефекта ИСПРАВЛЕНЫ, повестка 136/136 зелёная.** Корень: ветка резолва движений в `AgendaScreen.onHostCommand` перехватывала C-v/M-v как `EmacsMotion.SCROLL_UP/DOWN` ( point на pageLines=1), минуя `pageCursor` (скролл окна + кламп + журнал, S-058 FR-3) — реальный дефект, не флаки. Фикс main: исключить SCROLL_UP/DOWN из резолва движений. Фикс теста d12: harness reanchor-ит point по identity при reload (зеркало VM). `page_ctrlV…` усилен стражем «страница ≥ половины окна» + «M-v сохраняет point». Прогон: точечно 2/2, полный R-INSTR 5 классов **136/136** (2 м 04 с), JVM `:app`+`:core:editor` зелёные (15 с). Outline/Maestro не начаты. Круги: 3 (не завершён; причина доп. круга — дефект). |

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

### Готово в круге 2 ✅ (instrumented-миграция повестки)

- **`AgendaScreenTest.kt`** мигрирован ПОЛНОСТЬЮ: курсор/регион/recenter/ime/week
  тесты → offset-модель (`onMove`/`pointRowKey`/`movePoint`/`rowOffset`);
  `setRegionContent` — символьный регион (mark=point, `buffer.text(from,to)`),
  modeline-ассерт считает СИМВОЛЫ (`rowOffset(s,2)-rowOffset(s,0)`), копия M-w —
  `buffer.text(rowOffset0,rowOffset1)`. **`itemTap_opensFileWithoutFocus` →
  `performTouchInput { doubleClick() }`** (одиночный тап больше не открывает).
  **`mxHeadingCommand_usesPendingRowAndRunsOnRowTap` → `waitUntil { cycled != null }`**
  перед ассертом: `combinedClickable` с `onDoubleClick` ОТКЛАДЫВАЕТ `onClick` на
  double-tap timeout — `runOnIdle` проверял слишком рано (урок: тап-тесты с
  `performClick`+мгновенным ассертом ломаются, нужен `waitUntil`/doubleClick).
  Семантика `n/p`: point стартует на первой строке задачи (`firstRowPoint`),
  `n` идёт по строкам буфера ВКЛЮЧАЯ заголовки — число `n` в тестах уменьшено на 1
  там, где раньше первый `n` ставил курсор с null.
- **`AgendaFocusRestorationTest.kt`**, **`KeysReviewReproTest.kt`** (harness
  `applyMark`=mark=point, `bufferOf`/`pointRowKey`/`lineOf(state)`, `rowTextsOf`=
  буфер, `regionText`, убраны `AgendaCursor`/`ListCursor`/`regionRows`),
  **`SharedKillRingFlowTest.kt`** (символьный регион `[mark,point)`: +1 `n` на
  каждый ассерт строки — 2 строки=2×n, 3 строки=3×n до конца последней) мигрированы.
- androidTest КОМПИЛИРУЕТСЯ. Прогон 5 классов: **134/136 зелёные**.

### Осталось ⏳ (порядок)

0. **2 page-теста — ИСПРАВЛЕНЫ кругом 3 (корневой дефект миграции, НЕ флаки):**
   - **Корень (общий для обоих):** `EmacsMotion.Command` содержит `SCROLL_UP`
     («scroll-up-command») / `SCROLL_DOWN` («scroll-down-command») — в РЕДАКТОРЕ
     страницы двигают point на `pageLines` (S-047). Миграция добавила в начало
     `AgendaScreen.onHostCommand` ветку резолва движений
     `EmacsMotion.Command.entries.firstOrNull { it.logName == name }` — она
     ПЕРЕХВАТЫВАЛА C-v/M-v как движения → `onMove` (point на `pageLines=1`), МИМУЯ
     `pageCursor` (скролл ОКНА + кламп point + журнал, S-058 FR-3). В реальном
     приложении C-v/M-v повестки двигали бы point на 1 строку вместо страницы.
     Диагностика (logcat `T352DIAG`, снята): `onHostCommand name=scroll-up-command
     keysBlocked=false` есть, `pageCursor enter` НЕТ → ветка движений съедает команду.
   - **Фикс (main, `AgendaScreen.onHostCommand`):** исключить `SCROLL_UP`/`SCROLL_DOWN`
     из резолва движений (`it != SCROLL_UP && it != SCROLL_DOWN`) — они принадлежат
     повестке через `when` → `pageCursor`. Остальные движения (next-line/forward-char/…)
     rezолвятся как прежде.
   - **`page_ctrlV…`**: тест усилен регрессионным стражем «страница не короче половины
     окна» (`clampedLine >= (visibleBefore-2)/2`) + «M-v: point остаётся, пока строка
     видна» (`assertEquals(beforeBack, state.point)`) — ловит именно этот дефект.
   - **`d12…`**: harness `KeysReviewReproTest` хранил point как OFFSET и не reanchor-ил
     при reload. Фикс (тест): `AgendaHarness.update` теперь reanchor-ит point по identity
     записи + снимает mark (зеркало `AgendaViewModel.reanchored`); добавлен хелпер
     `reanchorPoint(previous, next)` (полная копия логики VM: тот же ключ → то же место;
     identity → следуем; исчезла → ordinal-кламп; заголовок → offset-кламп).
   - **Проверено:** точечный прогон обоих — 2/2 зелёные. Полный R-INSTR затронутых
     классов — см. историю круга 3. **Урок для OUTLINE:** его `onHostCommand` (план п.4)
     тоже НЕ должен резолвить SCROLL_UP/DOWN как движения — у outline свой `pageCursor`
     (OutlineScreen ~1194); повторить исключение, иначе тот же дефект.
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

### ПЛАН OUTLINE (разведка круга 2 — НЕ реализовано)

> Карта кода проверена кругом 2. Строка outline — МНОГОСТРОЧНЫЙ raw-slice
> (заголовок + planning + drawers + body + таблицы), не одна строка как в повестке.
> Буфер = flatten raw-slices видимых строк. Это главный источник сложности.

**Карта кода (`app/.../feature/outline/OutlineScreen.kt`):**
- Публичный `OutlineScreen` (стр. 696) → внутренний `OutlineContent` (стр. 1550)
  рендерит. В `OutlineContent`: `rawLines = remember(rawText){rawText.lines()}`
  (1607), `focusedLine` (1612), `findComputation`/`matchesByRow` (1623–1666),
  LazyColumn (1727) `itemsIndexed(rows, key=startLine)` → `OutlineRow` (1743).
- `OutlineRow` (1964): `slice = OutlineFaceText.rawSlice(rawLines, headline)` (2001);
  `collapsedEllipsis = isCollapsed && entry.hasChildren` (2003); `rawRow =
  OutlineFaceText.rawRow(slice, …, collapsedEllipsis, …)` (2014–2037); локальный
  `refileMenuOpen` (1995); `combinedClickable(onClick = { pending!=null ?
  onPendingTap(entry) : refileMenuOpen=true }, onLongClick = { onToggleFocus })`
  (2047–2069); Text `outline-body-<startLine>` (2137), row `outline-row-<startLine>`
  (2042); truncate-режим — `horizontalScroll(rowScrollState)` (2097) + Initial-pass
  драг (2105). Меню — DropdownMenu (2159+).
- `OutlineFaceText.rawSlice` = `rawLines.subList(startLine, min(firstChild.startLine,
  endLine))` (многострочный). `rawRow`: `base = slice.joinToString("\n")`; при
  collapsedEllipsis вставляет `…` на offset `slice[0].length`, сдвиг faces/links/
  highlights +1 после offset. **Текст буфера — БЕЗ ellipsis** (`base`).
- `outlineKeymap(occurAvailable)` (2800) = `Keymaps.mode(OUTLINE)` + absorb M-s.
  `onHostCommand` (1185): MX/isearch/keyboard-quit/scroll-up-down/occur. Движений/
  mark/kill-ring/ret НЕТ — добавить.
- **Тесты:** androidTest `OutlineScreenTest.kt` = только 2 IME-теста (org-query,
  occur) — тапов строк НЕТ, не трогать. Канон тапов — JVM-Robolectric
  `app/src/testDebug/.../OutlineScreenRobolectricTest.kt` (2428 строк). Меню-тапы
  `outline-row-*.performClick()` на стр. **427, 435, 459, 631, 640, 1241, 1307,
  1489, 1898, 1926, 1951** → `performTouchInput { doubleClick() }` (импорт
  `androidx.compose.ui.test.doubleClick`). Swipe/longClick (493, 1359, 1426, 1451,
  1479, 1486, 1569) НЕ трогать. Pending-тапы (где `pendingCommandId` задан) —
  одиночный тап СОХРАНИТЬ (проверить контекст каждого performClick).

**Референс-паттерны повестки (переиспользовать):** `withPointRegionSpans(text,
pointCol, regionCols, pointColor, regionColor)` (AgendaScreen 2328); `tapColumn(
tapPos, shellOrigin, textBounds, layout, lineLength)` (2356); `AgendaRowShell`
(2060): пассивный Initial-pass `awaitFirstDown`→tapPos + `onGloballyPositioned`→
shellOrigin + `combinedClickable(onClick/onDoubleClick/onLongClick)`.

**Шаги реализации:**
1. **Буфер** в `OutlineContent`: `remember(rows, rawLines, folding) { ListBuffer(
   rows.flatMap { OutlineFaceText.rawSlice(rawLines, it.headline) }) }` + проекция
   row↔offset: кумулятивные размеры slices → `rowStartOffset[i]`, `rowOf(offset)`,
   `localOffset = offset - rowStartOffset[i]`. Пересборка только при смене данных/
   фолдинга (NFR-1).
2. **point/mark hoisted в экране** (`remember`/`mutableIntStateOf`), reanchor при
   смене rows/folding: clamp point, mark снять (S-061 §8). Начальный point=0.
3. **outlineKeymap**: добавить движения (n/p/C-n/C-p/C-f/C-b/C-a/C-e/M-f/M-b/
   M-< /M->), `set-mark-command` (C-SPC), `kill-ring-save` (M-w), `ret` (ENTER) —
   зеркало `agendaKeymap` (2509).
4. **onHostCommand**: резолв движений по `EmacsMotion.Command.logName` → move point
   (**ИСКЛЮЧИТЬ `SCROLL_UP`/`SCROLL_DOWN`** — страницы outline катят окно через свой
   `pageCursor` ~1194, как повестка; иначе дефект круга 3 повторится: C-v двигает point
   на 1 вместо страницы, журнал пуст);
   set-mark → mark=point (повторный снимает); kill-ring-save → `buffer.text(min,max)`
   → clipboard + `killRing?.push`, mark снять, point в конец копии (S-059 FR-4);
   ret → открыть меню строки под point; C-g → снять mark. **Добавить `killRing:
   KillRing?` параметр** в OutlineScreen/OutlineContent (роут передаёт
   `container.killRing`, как повестка).
5. **OutlineRow**: одиночный тап → point (тап→offset: пассивный захват позиции +
   `TextLayoutResult.getOffsetForPosition` → display-offset → ОБРАТНЫЙ сдвиг
   ellipsis (`> slice[0].length` → −1) → `+ rowStartOffset[i]` → onSetPoint).
   Двойной тап → меню. Long-press → сужение (не трогать). Pending → команда
   (не трогать). **Меню hoisted** (`menuRowLine: Int?` в экране) — чтобы RET
   открывал меню строки под point; double-tap ставит его же. Спаны point/региона:
   buffer-offset → local slice → ПРЯМОЙ сдвиг ellipsis (+1 после `slice[0].length`)
   → paint на rawRow. **truncate-режим**: тап x += `rowScrollState.value`.
6. **Баннер региона** (символы) `outline-mark-modeline` + no-mark `outline-no-mark`
   (строки в strings.xml, паттерн повестки `agenda_mark_region`/`editor_no_mark`).
7. **Тесты Robolectric**: мигрировать ~11 меню-тапов → doubleClick; добавить
   tap→point (одиночный НЕ открывает меню), double→меню, RET→меню, C-SPC+движение+
   M-w → символьный фрагмент в **внедрённый killRing** (не системный буфер — урок
   T-315 ч.2), баннер в символах.

**Риски:** многострочный тап→offset в wrap/truncate; сдвиг ellipsis в обе стороны;
кумулятивная проекция row↔offset; hoisting меню для RET; killRing-проводка.
Перф NFR-1 (outline 400k): буфер строить один раз на данные, спаны — 1–2 строки
на keystroke, не пересобирать список.
