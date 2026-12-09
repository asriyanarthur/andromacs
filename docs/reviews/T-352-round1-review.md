# Независимое ревью T-352 «Повестка и outline на буфере — point/mark, тап, спаны» (R-REVIEW-IND)

- **Дата:** 2026-12-09
- **Ревьюер:** независимая сессия (свежий контекст; история реализации сверх
  task-файла не запрашивалась)
- **Объект:** рабочее дерево `main` (код T-352 НЕ закоммичен), `git diff` —
  28 файлов, +2023/−2038; новые файлы `AgendaBufferText.kt`,
  `BufferRowVisuals.kt` (intent-to-add) прочитаны целиком.
- **Вход:** спека [S-061](../specs/S-061-buffer-lists.md) (FR-2…FR-5, FR-7,
  NFR-1/2, §8 — объём T-352), контракт
  [T-352](../tasks/T-352-agenda-outline-buffer.md) (Цель/Файлы/AC/Карта правок/
  решения кругов 1 и 4), контекст — S-059 FR-2/FR-4, S-053 FR-8/FR-9, S-058 FR-3.
- **Метод:** статический разбор diff целиком + текущие файлы для контекста
  (`ListBuffer`, `EmacsMotion`, `Keymap/Keymaps`, `KeyHost`, `PageScroll`,
  `OutlineFaceText.rawRow/rawSlice`, `OutlineViewModel.rows/load`,
  `AgendaLayout.items`, `AgendaDays`). Сборки/тесты не запускались (read-only;
  эмулятор занят visual sanity). Зелёные прогоны автора (outline Robolectric
  84/84, instrumented 138/138, Maestro 9/9, JVM) приняты как факт; ревью ищет
  то, что тесты не ловят.

## Вердикт (кратко)

**0 blocker / 3 major / 7 minor.** Каркас буферной модели реализован верно и
соответствует контракту: проекции offset↔строка сходятся с рендером, ellipsis-
сдвиги outline арифметически корректны в обе стороны (сверено с `rawRow`
`shiftStart`/`shiftEnd`), SCROLL_UP/DOWN корректно исключены из резолва движений
обеих поверхностей, reanchor повестки сохраняет identity (супerset clamp),
запреты контракта (save-pipeline, KeyHost/Keymap API, testTags строк, журнал)
соблюдены, строковые курсоры удалены без остатка. NFR-1 на keystroke-пути
выполнен: буфер не пересобирается ни на повестке (мемоизация VM + remember
экрана), ни на outline (`rows` — StateFlow, стабилен между нажатиями).

**К коммиту готовы после исправления major-дефектов** (все три точечные):
M-w повестки не ставит point в конец копии при обратном выделении (прямое
нарушение S-061 FR-3/S-059 FR-4); заголовки секций повестки не рисуют спаны
point/региона (FR-5); outline дублирует полный split `rawText` на строки
(NFR-2, база 400k). Minor'ы — follow-up / на усмотрение primary, часть —
стражи на гейт T-354.

---

## Соответствие контракту

- **AC-1 (TC-3, символьный регион/M-w/баннер).** Реализовано: `regionBounds`
  `[min,max)` в offset-ах, `regionText()` = `buffer.text(from,to)` из модели
  (не Compose), kill-ring проведён (`AppRoot` → `OutlineRoute` → экран;
  повестка — как раньше), баннеры в символах (`agenda_mark_region`/
  `outline_mark_region`, strings.xml). **Но** point после M-w повестки не
  перемещается в конец копии — дефект D-1 (major). Outline ставит
  `point = bounds.second` — верно для обоих направлений.
- **AC-2 (TC-4, тап/RET/двойной).** Повестка: одиночный тап → `tapPoint`
  (ставит point, снимает mark, закрывает isearch-панель), двойной →
  `handleRowTap` (журнал `ui.agenda.row.open` переехал на двойной — корректно),
  long-press меню не тронут, pending-тап сохранён. Outline: одиночный →
  `setPointAt`, двойной → меню, long-press сужение и pending не тронуты.
  RET повестки открывает строку под point (`openRowAtCursor`, журнал `ret`),
  RET outline — меню строки под point. Заголовки дня/сетки/now — тап→point
  без открытия (§8), заголовки секций — свёртка (§8). Выполнено.
- **AC-3 (AC-6 S-061).** `AgendaCursor` удалён из `AgendaLayout.kt`,
  `ui/list/ListCursor.kt` и `ListCursorTest.kt` удалены; grep по `app/src` —
  живых потребителей нет (остатки — имена тест-классов/комментарии).
  Журнал: повестка — ручной (`journalCommands=false`, `VM.move`/`pageCursor`/
  `openRowAtCursor`/`copyRegionCommand` пишут `ui.agenda.key`
  `command=<logName EmacsMotion> source=hardware|ime`), outline —
  `KeyHost` (`journalCommands=true` по умолчанию, `ui.outline.key`), дублей
  нет. testTags строк (`agenda-row-*`, `outline-row-*`, `outline-body-*`,
  `agenda-day-*`, `agenda-grid-*`, `agenda-now`) сохранены. Выполнено.
- **AC-4 (зелёные прогоны).** Приняты по task-файлу (ревьюер не перепроверял,
  read-only). Замечание по покрытию — D-6 (minor): page-тест повестки при
  миграции потерял часть edge-ассертов S-058 FR-3.
- **Запреты.** save-pipeline/ADR-0023 не тронуты (в diff нет `core/io`);
  KeyHost/Keymap API (S-060) не менялись (`KeyHost.kt`, `Keymap.kt` вне diff;
  `Keymaps.mode/root` не правились — новые биндинги добавлены в
  `agendaKeymap`/`outlineKeymap` поверхностей, как разрешено S-061 §11).
  `ListBuffer.kt` (`:core:editor`, T-351) изменён в объёме, заявленном
  контрактом («Готово»: MotionDocument + lazy text) — необходимо для FR-3,
  не считаю выходом за «Файлы».
- **Решения кругов 1/4 (для ревью).** Reanchor повестки по identity в
  offset-ах — проверен по коду `reanchorPoint`: тот же ключ → то же место
  (колонка клампится), identity → следуем (приоритет той же dueDate),
  исчезла → ordinal-кламп, заголовок → offset-кламп; mark снимается при
  любой пересборке (`reanchored`). Супerset clamp принят (S-053 FR-8
  сохраняется, §8 — fallback). Текст буфера WEEK/LIST без колонки времени и
  хвоста тегов — тап по ним клампится (`tapColumn`), санкционировано.
  Outline: буфер БЕЗ ellipsis, hoisting point/mark/меню, clamp+mark при
  пересборке — реализовано как заявлено; расхождение M-w повестки — D-1.

### Особые точки внимания (запрос ревью) — результаты сверки

1. **SCROLL_UP/DOWN исключены из резолва** — в обеих поверхностях
   (`AgendaScreen.onHostCommand` ~1220, `OutlineScreen.onHostCommand` ~1351):
   фильтр `it != SCROLL_UP && it != SCROLL_DOWN`, страницы идут через
   `when` → `pageCursor` (скролл окна + кламп + журнал). Корректно; дефект
   круга 3 не повторяется. Остальные 10 команд `EmacsMotion` резолвятся,
   `M-<`/`M->` забиндены и журналируются через `VM.move` (повестка) / хост
   (outline).
2. **Ellipsis outline** — сверено с `OutlineFaceText.rawRow` (вставка `…`
   ровно на offset `slice[0].length`, `shiftStart >=`, `shiftEnd >`):
   - прямой сдвиг point `c > ellipsisOffset → +1` — корректен (point на
     стыке `\n` рисуется на `…`, дальше — со сдвигом);
   - обратный сдвиг тапа `displayOffset > ellipsisOffset → −1` — корректен,
     тап по `…` даёт offset конца заголовка;
   - регион `start >= / end >` — в точности повторяет faces/links `rawRow`;
     граничные случаи (регион кончается ровно на стыке, начинается со стыка,
     пересекает стык, конец slice) просчитаны — выхода за `display.length`
     нет (`de ≤ sliceLen+1 = rawRow.length`);
   - многострочный slice: `getOffsetForPosition` мапит 2D-позицию в точный
     символ; wrap и truncate (сдвиг через `boundsInWindow` скроллящегося
     Text) учтены корректно — `textBounds.left` уезжает при горизонтальном
     скролле, `tapWindow − topLeft` даёт текст-локальную координату.
   Арифметических дефектов не найдено. Остаточные визуальные нюансы — D-5.
3. **Reanchor** — см. выше; outline `LaunchedEffect(buffer)`: clamp point,
   mark снять, goalColumn снять, меню исчезнувшей строки закрыть — по §8.
   Нюанс identity меню — D-7.
4. **ListBuffer** — `text by lazy` (синхронизирован), `length` арифметический
   (не форсит text), `MotionDocument`-методы клампят индексы; `EmacsMotion`
   на пустом буфере инертен (ранний return). Граничные индексы
   (`lineStartOffset(≥lineCount) → length`, `positionOf` `\n` → конец строки)
   корректны. Наблюдение вне diff: `lineLength` на пустом буфере бросает
   IndexOutOfBounds (код T-351; пути T-352 его не достигают — см. «Наблюдения»).
5. **Hoisting outline** — `remember`-ключи корректны: `rows` —
   `viewModel.rows.collectAsState()` (StateFlow, стабилен на keystroke),
   `bufferRawLines = remember(bufferRawText)`, `rowSlices = remember(rows,
   bufferRawLines)`, `buffer/rowStartOffsets = remember(rowSlices)` —
   пересборка только при смене данных/фолдинга (NFR-1 ✓). `KeyHost` держит
   `onCommand` через `rememberUpdatedState` — устаревшего захвата
   `onHostCommand` нет. Меню закрывается при исчезновении строки (но см. D-7).
6. **Maestro** — миграция `tapOn` + `pressKey ENTER` санкционирована планом;
   pending/long-press/occur/заголовки секций (75/85) не тронуты — сверено по
   diff всех 5 флоу. Тайминг-риск — D-4.

---

## Дефекты

### D-1 (major). Повестка: M-w не ставит point в конец копии при обратном выделении

- **Файл:** `app/.../feature/agenda/AgendaScreen.kt:1016–1031`
  (`copyRegionCommand`); контраст — `OutlineScreen.kt:1300–1315`
  (`point = bounds.second`).
- **Спека:** S-061 FR-3 («`M-w` … снимает mark, point — в конец копии
  (S-059 FR-4)»); S-059 FR-4 («оставляет point на конце копии»).
- **Суть:** `copyRegionCommand` повестки копирует текст, пушит ring, снимает
  mark и журналирует — но point НЕ двигает. При прямом выделении
  (mark < point) point уже конец копии — поведение верно; при обратном
  (mark > point: `C-SPC`, движение назад, `M-w`) конец копии = mark, а point
  остаётся на начале. Требование FR нарушено в штатном Emacs-сценарии;
  поверхности расходятся (outline реализован по спеке). Контракт (решения
  круга 4) сам оценивает это как «расхождение минорное, проверить в ревью
  пакета» —
  независимая классификация: **major**, т.к. это прямое нарушение явного FR
  в достижимом сценарии, а не edge; фикс тривиален. Тесты не ловят:
  `SharedKillRingFlowTest`/`AgendaScreenTest` идут только прямо,
  `AgendaMarkRegionTest.regionIsNormalized…` проверяет границы, но не point
  после копии.
- **Тест-репродьюсер (JVM, `AgendaMarkRegionTest`):**

  ```kotlin
  @Test
  fun killRingSave_reverseSelection_leavesPointAtCopyEnd() = runTest(mainDispatcher) {
      val viewModel = viewModel(groups(entry(1, "Alpha"), entry(5, "Beta"), entry(9, "Gamma")))
      viewModel.refresh(); advanceUntilIdle()
      val lines = viewModel.rowLines()
      // Обратное выделение: mark на третьей строке, point уезжает на первую.
      viewModel.setPoint(viewModel.buf().offsetOf(lines[2], 0))
      viewModel.setMark()
      val mark = viewModel.state.value.mark!!
      viewModel.setPoint(viewModel.buf().offsetOf(lines[0], 0))
      // M-w через экранный путь (regionText + onClearMark + onSetPoint):
      val text = viewModel.regionText()
      assertNotNull(text)
      viewModel.clearMark()
      // S-059 FR-4 / S-061 FR-3: point — конец копии = max(mark, point).
      assertEquals(mark, viewModel.state.value.point) // СЕЙЧАС КРАСНЫЙ: point = начало
  }
  ```

  Instrumented-вариант: `setRegionContent` (3 строки), `pressKeyWithModifier
  (Key.N)` ×2 → `C-SPC` → `Key.P` ×2 → `M-w`; ассерт
  `stateOf().point == rowOffset(s, 2)`. Сейчас красный.
- **Фикс (предложение, код не правился):** в `copyRegionCommand` после
  `onClearMark()` — `onSetPoint(maxOf(mark, point))` (границы снять до
  очистки mark), либо зеркалировать outline: вычислить bounds, скопировать,
  `onSetPoint(bounds.second)`.

### D-2 (major). Повестка: заголовки секций не рисуют спаны point/региона (FR-5)

- **Файл:** `app/.../feature/agenda/AgendaScreen.kt:1395–1401` (ветка
  `SectionHeader` в `itemsIndexed`) и `1913–1954` (`AgendaSectionHeader` —
  нет параметров `pointCol`/`regionCols`).
- **Спека:** S-061 FR-5 («Point и регион рисуются спанами внутри строки»),
  FR-2 (буфер включает заголовки секций); контракт: «n/p ходят по строкам
  буфера ВКЛЮЧАЯ заголовки».
- **Суть:** строка буфера заголовка секции — `"▾ Сегодня (N)"`
  (`AgendaBufferText.lines`), point попадает на неё обычным `n`/`p` (переход
  с последней строки секции на заголовок следующей). Но ветка
  `SectionHeader` не получает `pointColFor(line)`/`regionColsFor(line)` и
  `AgendaSectionHeader` не рисует спаны: каретка на заголовке секции
  невидима, регион через несколько секций рисуется с «дырой» на заголовке.
  Все остальные типы строк (день/сетка/now/задача) спаны получили.
  Дополнительно: display заголовка собран из трёх элементов (шеврон
  фикс-ширины 18.dp + Spacer 4.dp + `"$title ($count)"`) и не совпадает с
  канонической строкой буфера — при добавлении спанов нужна проекция
  колонки (как ellipsis в outline), простой перенос `withPointRegionSpans`
  на один Text не сработает без изменения разметки.
- **Тест-репродьюсер (instrumented/Robolectric, WEEK-вид):**

  ```kotlin
  // Повестка WEEK: секции TODAY (2 строки) и THIS_WEEK (1 строка).
  // mark на первой строке TODAY, point — на заголовке THIS_WEEK.
  val stateOf = setRegionContent(AgendaGroups(
      today = listOf(entry("Row 0", 0), entry("Row 1", 1)),
      thisWeek = listOf(entry("Row 2", 2, due = today.plusDays(3))),
  ))
  pressKeyWithModifier(Key.Spacebar, ctrl = true) // mark в point (строка 0)
  repeat(3) { pressKeyWithModifier(Key.N) }       // point: row1 → заголовок THIS_WEEK
  // FR-5: регион рисуется на ВСЕХ строках буфера, включая заголовок секции.
  composeRule.onNodeWithTag("agenda-section-this_week")
      .assertIsDisplayed()
  // Страж: узел заголовка несёт region-семантику (как agenda-row-* shell)
  // ИЛИ скриншот-ассерт фона фрагмента. Сейчас: у заголовка нет ни
  // contentDescription="region", ни спана — КРАСНЫЙ.
  ```

  Более простой статический репродьюсер: `pointColFor(lineOfSectionHeader)`
  возвращает колонку, но ветка рендера её не потребляет (grep
  `AgendaSectionHeader(` — вызов без point/region аргументов).
- **Фикс (предложение):** передать `pointCol`/`regionCols` в
  `AgendaSectionHeader`, рисовать спаны в Text `"$title ($count)"` со сдвигом
  на длину префикса `"▾ "` (2 символа), шеврон оставить отдельным элементом;
  либо привести display к канонической строке буфера одним Text.

### D-3 (major, NFR-2). Outline: полный split `rawText` на строки выполняется дважды (база 400k)

- **Файлы:** `app/.../feature/outline/OutlineScreen.kt:1210`
  (`bufferRawLines = remember(bufferRawText) { bufferRawText?.lines() … }`)
  и `OutlineScreen.kt:1818` (`OutlineContent: rawLines = remember(rawText)
  { rawText.lines() }`).
- **Спека:** S-061 NFR-2 («буфер хранит строки один раз (проекция из
  канонического текста)»), NFR-1 (открытие 400k в прежнем бюджете).
- **Суть:** буфер строится из `bufferRawLines` (экран), а рендер строк — из
  `rawLines` (OutlineContent), и оба — независимые полные `String.lines()`
  одного и того же `rawText`. `String.lines()` создаёт новые String-объекты
  (не view), поэтому в памяти живут ДВЕ полные копии всех строк файла; на
  базе 400k строк это десятки МБ дублирования, появившиеся именно в T-352
  (раньше split был один — в OutlineContent), плюс второй O(lines)-проход
  на пути к первому кадру. Keystroke-путь не затронут (оба remember
  стабильны), но NFR-2 «строки один раз» нарушен по существу: проекция
  буфера должна переиспользовать канонический split, а не плодить второй.
  Строки в `ListBuffer`/`rowSlices` — ссылки на `bufferRawLines` (не копии),
  единственная лишняя копия — `rawLines` OutlineContent.
- **Тест-репродьюсер (замер, гейт T-354; статически факт доказуем по коду):**

  ```text
  1. Открыть outline базы 400k (docs/11) на сборке ДО T-352 и ПОСЛЕ.
  2. Снять Java-heap после первого кадра:
     adb shell am dumpheap <pid> /data/local/tmp/o.hprof
     (или Debug.getMemoryStat("summary.java-heap") в тест-харнессе).
  3. Ожидание NFR-2: прирост heap ≈ один split + массивы ссылок буфера.
     Факт: прирост ≈ ДВА split (строки bufferRawLines + строки rawLines).
  ```

  JVM-страж (дёшево, без эмулятора): тест, что `OutlineContent` получает
  `rawLines` из того же списка, что и буфер (после фикса — параметр вместо
  повторного `remember(rawText){rawText.lines()}`); до фикса статически
  видно два вызова `.lines()` одного `rawText` в одном экране.
- **Фикс (предложение):** пробросить `bufferRawLines` в `OutlineContent`
  как `rawLines` (убрать второй `remember(rawText)`); slices строк и буфера
  тогда ссылаются на одни и те же String — «строки один раз».
- **Оговорка:** если замер T-354 покажет, что бюджеты docs/11 выдержаны с
  запасом, severity можно пересмотреть до minor; но дублирование устраняется
  одной строкой и должно быть устранено до гейта.

### D-4 (minor). Outline `pageCursor`: устаревшие buffer/rowStartOffsets после анимации (класс D-12)

- **Файл:** `app/.../feature/outline/OutlineScreen.kt:1326–1343`
  (`pageCursor`).
- **Спека/контракт:** S-058 FR-3; урок D-12 (список/point читаются на момент
  конца анимации) — повестка применила его через `rememberUpdatedState`
  (`currentBuffer`/`currentPoint`, `AgendaScreen.kt:1156–1163`), outline — нет.
- **Суть:** `pageScope.launch { … }` захватывает `buffer`/`rowStartOffsets`
  значениями текущей композиции. `point` читается свежий (делегат state),
  но если за время анимации данные пересобрались (mirror-sync/reload —
  outline перезагружается автоматически), кламп считается по СТАРОЙ
  проекции: `rowStartOffsets[target] + col` может указывать за пределы нового
  буфера или на чужую строку. `LaunchedEffect(buffer)` к этому моменту уже
  отработал (clamp при пересборке), повторного clamp нет — point остаётся
  невалидным/смещённым до следующего движения (EmacsMotion клампит) или
  пересборки. Каретка невидима, регион при этом снят (mark=null при
  пересборке) — потери данных нет, самоизлечивается.
- **Тест-репродьюсер (Robolectric/instrumented):**

  ```kotlin
  // Длинный outline; C-v запускает анимацию страницы.
  performKeyInput(KeyCode.V, ctrl = true)
  // На середине анимации — reload с КОРОТКИМ rawText (mirror-sync).
  harness.reload(shortRawText)
  composeRule.waitForIdle()
  // Страж: point внутри нового буфера (иначе каретки нет нигде).
  assertTrue(harness.point() <= harness.bufferLength()) // СЕЙЧАС может быть КРАСНЫМ
  ```
- **Фикс (предложение):** `rememberUpdatedState` для buffer/rowStartOffsets
  (паттерн повестки) либо перечитывать их после анимации из актуального
  состояния экрана.

### D-5 (minor). Outline `pageCursor`: «колонка сохраняется» спроецирована неверно для многострочных slices

- **Файл:** `app/.../feature/outline/OutlineScreen.kt:1336–1340`.
- **Контракт:** «point клампится к видимой строке (колонка сохраняется)»
  (S-058 FR-3 в проекции).
- **Суть:** `col = buffer.positionOf(point).col` — колонка внутри ЛОГИЧЕСКОЙ
  строки буфера, но применяется как offset от начала всего slice:
  `rowStartOffsets[target] + minOf(col, sliceLengthOf(target))`. Для
  многострочного slice (заголовок + planning + body) point, стоявший на
  3-й строке slice колонка 2, после прижатия оказывается на 0-й строке
  целевого slice колонка 2 — прыжок на заголовок вместо сохранения позиции.
  У повестки тот же код корректен, т.к. её строка буфера однострочна.
  Валидный offset, не crash; только неточная проекция.
- **Тест-репродьюсер (JVM + экран):**

  ```kotlin
  // Slice целевой строки: ["* HEAD", "  body1", "  body2"] (len 8+7+7+2=24).
  // point на "  body2" колонка 2 → buffer col = 2, local offset = 18.
  // После pageCursor(down) с прижатием к этой строке:
  val local = point - rowStartOffsets[target]
  // Ожидание (сохранение позиции): local соответствует той же строке slice.
  // Факт: local = min(2, 24) = 2 → строка "* HEAD", колонка 2. КРАСНЫЙ.
  ```
- **Фикс (предложение):** сохранять local-offset в slice
  (`minOf(point - rowStartOffsets[src], sliceLengthOf(target))`) либо
  строку+колонку через `positionOf`/`offsetOf` внутри slice.

### D-6 (minor). Повестка: locale буфера VM фиксируется при создании и не входит в LayoutKey — расхождение с экраном после смены конфигурации

- **Файлы:** `app/.../feature/agenda/AgendaViewModel.kt` (конструктор
  `locale`, `LayoutKey` без locale), `AgendaScreen.kt` (`AgendaRoute`:
  `bufferLocale = LocalConfiguration.current.locales[0]` → factory; экран:
  `remember(…, bufferLocale, sectionTitles)`).
- **Спека:** S-061 FR-2 (буфер поверхности = канонический текст строк;
  рендер и навигация не должны расходиться).
- **Суть:** VM переживает смену конфигурации (ViewModelStore), factory
  вызывается один раз — `locale`/`sectionTitleOf` остаются от первой
  композиции. Экран после смены locale пересобирает свой буфер (ключ
  `bufferLocale`), VM — нет (`LayoutKey` не содержит locale, и параметры
  конструктора не обновляются). Заголовки дней locale-зависимы
  (`AgendaDays.header/weekHeader`, `EEEE, d MMMM yyyy`): при en→ru (или
  наоборот) длины строк расходятся → offset-ы VM и экрана разные: `M-w`
  копирует фрагмент со старыми заголовками, каретка/тап-проекция экрана
  живут в другом буфере, чем движения VM. Сценарий редкий (смена языка
  устройства при живом VM), потому minor, но это тихое расхождение
  «рендер ↔ навигация», которое контракт запрещает по смыслу FR-2.
- **Тест-репродьюсер (JVM):**

  ```kotlin
  val vm = viewModel(rows, locale = Locale("ru"))
  vm.refresh(); advanceUntilIdle()
  val state = vm.state.value
  val screenBuffer = ListBuffer(AgendaBufferText.lines(
      AgendaLayout.items(state), state, Locale.ENGLISH, ::defaultSectionTitle))
  // После «смены конфигурации» экран строит EN-буфер, VM остаётся RU:
  assertNotEquals(vm.bufferOf(state).length, screenBuffer.length) // факт расхождения
  // Движение VM ведёт point по offset-ам RU-буфера, экран рисует EN —
  // pointColFor(vm.state.point) указывает не на тот символ.
  ```
- **Фикс (предложение):** включить locale в `LayoutKey` и обновлять
  locale/заголовки VM при смене конфигурации (либо строить буфер в одном
  месте и передавать в VM/экран).

### D-7 (minor). Maestro `tapOn` + `pressKey ENTER`: гонка с отложенным onClick (double-tap timeout)

- **Файлы:** `.maestro/35_outline_narrow_tap.yaml`, `39_outline_todo_cycle.yaml`,
  `80_agenda_edit_refresh.yaml`, `98_id_create.yaml`, `fold_persist.yaml`.
- **Суть:** `combinedClickable` с `onDoubleClick` откладывает `onClick`
  (постановку point) на double-tap timeout (~300 мс). Maestro `pressKey:
  ENTER` отправляется сразу после `tapOn` и может прийти ДО постановки
  point: RET откроет меню/файл строки под СТАРЫМ point (на входе — 0, первая
  строка). Флоу 35/98 это поймали бы (эффект привязан к конкретной строке),
  39 — частично; 9/9 зелёные означают, что тайминг сложился (латентность
  команд Maestro перекрыла double-tap timeout), но на холодном/медленном
  эмуляторе это
  источник флейков. Compose-тесты защищены `waitUntil`/`doubleClick`,
  Maestro-флоу — ничем.
- **Тест-репродьюсер (E2E, воспроизводится на медленном устройстве):**

  ```yaml
  # 98_id_create: тап по «Заголовок один» (НЕ первая строка) + мгновенный ENTER.
  - tapOn: { text: ".*Заголовок один.*", index: 0 }
  - pressKey: ENTER
  - tapOn: "Свойства…"
  # При гонке: «Свойства» первой строки (без :ID: другого заголовка) —
  # ассерт UUID падает. Страж: добавить перед ENTER паузу ≥ double-tap
  # timeout (например `- waitForAnimationToEnd` / sleep 500ms) либо
  # проверять point-эффект (selected-семантику Maestro не умеет — пауза).
  ```
- **Фикс (предложение):** короткая пауза перед `pressKey ENTER` в
  мигрированных флоу (или `extendedWaitUntil` на признак постановки point,
  если такой появится в semantics). Миграция как таковая санкционирована
  контрактом — дефект только в робастности тайминга.

### D-8 (minor). Каретка на конце строки рисуется поверх последнего символа; на пустой строке каретки нет

- **Файл:** `app/.../ui/list/BufferRowVisuals.kt:41–46`
  (`withPointRegionSpans`: `col.coerceIn(0, text.length - 1)`, guard
  `text.length > 0`).
- **Спека:** S-061 FR-5/§7 (каретка-спан).
- **Суть:** point на offset конца строки (`C-e`, `\n`-позиция) и point на
  последнем символе рисуются одинаково — последний символ; различить `C-e`
  и `C-f` на последнем символе визуально нельзя. На пустой строке буфера
  (пустые строки внутри outline-slice реальны) point не рисуется вообще.
  Подход «каретка-спан» санкционирован спекой, это его предел; фиксирую как
  minor-нюанс UX для visual sanity / догфуда M83.
- **Тест-репродьюсер (JVM):**

  ```kotlin
  val empty = withPointRegionSpans(AnnotatedString(""), 0, null, c, c)
  assertEquals(0, empty.spanStyles.size) // point на пустой строке невидим
  val end = withPointRegionSpans(AnnotatedString("ab"), 2, null, c, c)
  val onLast = withPointRegionSpans(AnnotatedString("ab"), 1, null, c, c)
  assertEquals(end.spanStyles, onLast.spanStyles) // конец == последний символ
  ```

### D-9 (minor). Page-тест повестки потерял edge-ассерты S-058 FR-3 при миграции

- **Файл:** `app/src/androidTest/.../AgendaCursorFocusTest.kt`,
  `page_ctrlV_scrollsTheWindow_altVBack_andPointStaysVisible`.
- **Суть:** контракт (круг 3) заявляет «тест усилен стражем», и страж
  «страница ≥ половины окна» + «M-v сохраняет point» действительно добавлен.
  Но одновременно УДАЛЕНЫ: «строка перед курсором за экраном» (кламп не
  «слишком рано»), блок конца списка (60 страниц, point не прыгает к
  последней строке, страница у края инертна), «M-v с конца — point на
  месте», «курсор в одной из двух последних видимых строк» (кламп вверх к
  ЦЕЛИКОМ видимой). Поведение `PageScroll` не менялось, но регрессионная
  защита этих краёв S-058 FR-3 теперь отсутствует (новый тест делает один
  C-v и один M-v в середине списка). `page_withoutPoint…` также больше не
  ассертит point (имя теста обещает «andInventsNoPoint»).
- **Тест-репродьюсер:** не дефект кода — дефект покрытия. Восстановить
  удалённые блоки в offset-семантике (point вместо cursorKey): конец списка
  — `repeat(60) { C-v }`, ассерт `point` не прыгает на `buffer.length` и
  остаётся видимым; M-v у начала — кламп к последней ЦЕЛИКОМ видимой строке.

### D-10 (minor). Outline: hoisted-меню привязано к startLine, а не к identity строки

- **Файл:** `app/.../feature/outline/OutlineScreen.kt:1240–1247`
  (`LaunchedEffect(buffer)`: `rows.none { it.headline.startLine ==
  menuRowLine }`) и `2002` (`menuOpen = menuRowLine == entry.headline.startLine`).
- **Суть:** при пересборке меню закрывается только если НИ ОДНА строка не
  имеет прежнего startLine. Если строка с меню исчезла, но её номер заняла
  ДРУГАЯ строка (вставка/удаление строк выше при reload), меню остаётся
  «открытым» и отрисуется на чужой строке. Edge (меню открыто в момент
  внешней правки файла), потому minor.
- **Тест-репродьюсер (Robolectric):**

  ```kotlin
  // Открыть меню строки startLine=10 (doubleClick outline-row-10).
  // Reload rawText, где выше вставлена строка: прежняя строка теперь 12,
  // а startLine=10 занимает другой заголовок.
  harness.reload(rawTextWithInsertedLine)
  composeRule.waitForIdle()
  // Ожидание: меню закрыто (строка-владелец исчезла).
  composeRule.onNodeWithTag("outline-focus-10").assertDoesNotExist() // СЕЙЧАС: отображается
  ```
- **Фикс (предложение):** хранить identity владельца меню (filePath+startLine
  до пересборки / headline-ключ) и закрывать при её исчезновении, либо
  закрывать меню при любой смене buffer, если строка сменила позицию.

---

## Наблюдения (вне классификации дефектов)

1. **`ListBuffer.lineLength` на пустом буфере** (`lines[0.coerceIn(0,0)]` →
   IndexOutOfBounds) — код T-351, вне diff T-352; пути T-352 его не достигают
   (все вызовы защищены непустым буфером/видимыми строками). Рекомендация
   T-353/T-354: клампить или вернуть 0, раз FR-1 требует покрытия пустого
   буфера.
2. **Harness `KeysReviewReproTest.onMove` не зеркалит goalColumn VM**
   (`EmacsMotion.move(..., goalColumn = null)` всегда) — вертикальные
   движения в harness идут без goal-колонки, VM — с ней. Тест-онли
   расхождение; тесты колонку через n/p не ассертят, но при усилении
   покрытия (D-9) harness стоит синхронизировать.
3. **Outline point/mark не переживают выход с экрана и reload** (hoisted
   `remember`, при Loading буфер пуст → clamp в 0). Санкционировано решением
   круга 4 (hoisting в экран, не VM) и §8 (clamp); фиксирую как известное
   отличие от повестки (VM-модель переживает reload по identity).
4. **`goalColumn` VM повестки не сбрасывается при пересборке буфера**
   (только `setPoint` и горизонтальные движения) — после reload следующий
   `n`/`p` использует старую goal-колонку. Косметика Emacs-семантики.
5. **Outline `movePoint` автоскролл** (`animateScrollToItem(rowIndex)`)
   ставит НАЧАЛО строки к верху viewport; для высокого slice point на
   глубокой строке тела может остаться за экраном. Внутристрочный скролл
   спекой для outline не требуется (в отличие от clocktable, T-353);
   проверить на догфуде M83.
6. **`tapColumn` вне textBounds по вертикали** (тап по паддингу/дивайдеру
   ниже текста) возвращает `lineLength` (конец всего slice), а не ближайший
   символ — для многострочного outline тап под последней визуальной строкой
   уводит point в конец slice. Кламп-семантика санкционирована контрактом
   для времени/тегов повестки; для outline — нюанс UX, не дефект FR.
7. **Перф NFR-1 keystroke** — подтверждено статически: повестка —
   `ensureCache` hit на движениях (point/mark вне LayoutKey), экранный
   буфер remember стабилен; outline — `rows` StateFlow стабилен,
   `remember(rowSlices)` не пересобирается на point/mark; спаны
   (`display = remember(rawRow/rowText, pointCol, regionCols, …)`)
   пересобирают AnnotatedString только 1–2 строк. Видимые строки
   рекомпонуются (параметры-списки `highlights` нестабильны) — это обычный
   Compose-путь без scanner/AnnotatedString-работы, бюджет не нарушает.
   Замеры до/после — обязательны на гейте T-354 (особенно с учётом D-3).

---

## Итоговая сводка

| Severity | Count | ID |
|---|---|---|
| blocker | 0 | — |
| major | 3 | D-1 (M-w point, повестка), D-2 (спаны заголовков секций), D-3 (NFR-2 двойной split 400k) |
| minor | 7 | D-4 (stale pageCursor outline), D-5 (колонка pageCursor многострочная), D-6 (locale VM), D-7 (Maestro гонка ENTER), D-8 (каретка конец/пустая строка), D-9 (покрытие page-теста), D-10 (меню startLine identity) |

**Рекомендация:** D-1/D-2 исправить до коммита T-352 (точечные правки +
репродьюсеры выше); D-3 устранить до гейта T-354 (одна строка проводки +
замер памяти/таймингов на базе 400k). Minor'ы — follow-up по усмотрению
primary; D-7 и D-9 рекомендую закрыть вместе с коммитом (робастность E2E и
регрессионная защита S-058 FR-3). Запреты контракта соблюдены, AC-1…AC-3
выполнены с оговоркой D-1; архитектура буферной модели (проекция, ellipsis,
reanchor, SCROLL_UP/DOWN) дефектов не показала.