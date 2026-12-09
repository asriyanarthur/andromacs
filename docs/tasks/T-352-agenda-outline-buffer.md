# T-352: Повестка и outline на буфере — point/mark, тап, спаны

- **ID:** T-352
- **Статус:** `in-progress` (круг 2: instrumented-миграция повестки завершена, 134/136 зелёные; 2 page-теста — дефекты миграции круга 1; outline/Maestro впереди — см. «Точка возобновления»)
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

0. **2 page-теста — дефекты миграции круга 1 (НЕ флаки, воспроизводятся):**
   - **`AgendaCursorFocusTest.page_ctrlV_scrollsTheWindow_altVBack_andPointStaysVisible`**:
     ассерт журнала `scroll-up-command` падает — журнал пуст. Диагностика (временная,
     снята): `point=55 clampedLine=2 names=[perf.emacs.call, perf.emacs.call]` —
     в журнале НЕТ `ui.agenda.key` вообще, point не уехал на страницу (clampedLine=2).
     При этом `page_withoutPoint_scrollsTheWindow_andInventsNoPoint` (тот же класс,
     C-v, point=0) ПРОХОДИТ (скролл есть). Журнальный код `pageCursor` идентичен
     pre-T-352 (синхронно до launch). Гипотезы: изоляция AppLog между тестами /
     фокус хоста при 80 строках+IME / упрощённый тест круга 1 потерял setup старого
     (старый тест был ~140 строк с 60 страницами, новый ~50). Сверить со старым
     `git show HEAD:...AgendaCursorFocusTest.kt` (стр. 858–995).
   - **`KeysReviewReproTest.d12_agenda_page_listReloadedDuringThePageAnimation_clampsAgainstTheNewList`**:
     `line=109` вместо `10`. Причина: harness хранит point как OFFSET и НЕ reanchor-ит
     его при перезагрузке списка (вставка 30 overdue сверху) — offset указывает на
     чужую строку нового буфера. Старый harness хранил `cursorKey` (стабильный ключ),
     поэтому переживал reload. Фикс: harness должен reanchor point по identity записи
     при смене groups (как `AgendaViewModel.reanchorPoint`, стр. 769), либо тест
     перевести на реальную VM. `pageCursor` читает currentPoint после анимации —
     кламп идёт по устаревшему offset.
   - Прогон затронутых instrumented (R-INSTR) после фикса: `AgendaScreenTest`,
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
