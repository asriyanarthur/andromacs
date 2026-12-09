# Независимое ревью T-353 «Occur, clocktable, поиск, версия — буферный контракт» (R-REVIEW-IND)

- **Дата:** 2026-12-09
- **Ревьюер:** независимая сессия (свежий контекст; история реализации сверх
  task-файла не запрашивалась)
- **Объект:** рабочее дерево `main` (код T-353 НЕ закоммичен; по брифу дерево
  содержит только правки T-353). Файлы diff прочитаны целиком:
  `OccurScreen.kt`, `ClocktableScreen.kt`, `SearchScreen.kt`, `AppRoot.kt`
  (проводка killRing), `strings.xml`, `ListBuffer.kt` + `ListBufferTest.kt`,
  instrumented `OccurScreenTest`/`ClocktableScreenTest`/`SearchScreenTest`,
  `.maestro/99_occur.yaml`/`37_drawer_search.yaml`, docs задачи/BACKLOG/timings.
- **Вход:** спека [S-061](../specs/S-061-buffer-lists.md) (FR-2/FR-5/FR-6,
  FR-3/FR-4 в части трёх поверхностей, §7/§8, NFR-1/2, AC-4/AC-6, TC-5),
  контракт [T-353](../tasks/T-353-occur-clocktable-search-version.md)
  (включая «Решения/интерпретации круга 1» — утверждения проверены по коду),
  канон [S-059](../specs/S-059-mark-copy-yank.md) (FR-2/FR-4, §8).
  Контекст-паттерн T-352 — текущие `AgendaScreen.kt`/`OutlineScreen.kt`
  (в рабочем дереве не правлены T-353 = состояние a126627).
- **Метод:** статический разбор файлов целиком + сверка арифметики offset-ов,
  keymap/KeyHost-резолва, Maestro-трассировок. **Ограничение сессии:** shell
  недоступен (permission denied) — `git diff`/`git show a126627`/сборки/тесты
  не запускались; объём diff принят по брифу (перечень файлов задачи),
  сравнение с T-352 — по текущим файлам повестки/outline. Зелёные прогоны
  автора (JVM 18 с; instrumented 84/84 точечно; Maestro 6/6; visual light+dark)
  приняты как факт, ревью ищет то, что тесты не ловят.

## Вердикт (кратко)

**0 blocker / 0 major / 7 minor.** Буферный контракт S-061 на трёх поверхностях
реализован верно: буферы из канонических строк с мемоизацией только на смену
данных (NFR-1), символьные point/mark/регион, `M-w` в общий kill-ring с point
в конце копии в ОБА направления, пустой регион — no-op (S-059 §8), тап→point /
двойной+RET→открытие, кламп+снятие mark при пересборке (§8), спаны 1–2 строки
на keystroke (clocktable — один Text, спаны по всему тексту — санкция FR-5).
FR-6 защищён структурно (panelOwned → PANEL-карта, буквы Unbound — проверено
по `KeyHostController.inject`/`Keymaps`), isearch-reveal T-333 сохранён
(эффект не тронут, ключи без `tableScroll.value`, стражи на месте). Запреты
контракта соблюдены. Offset-ы буфера clocktable и display-текста совпадают
ТОЧНО для LF-текста (включая leading/trailing `\n`) — проверено арифметически,
заявление автора о «расхождении в конце» консервативно.

**К коммиту готово.** Minor'ы — робастность Maestro-тайминга (D-1), stale-захват
в pageCursor (D-2, класс D-4 T-352), пределы видимости каретки/региона
(D-3/D-4/D-7), пустой-но-не-empty буфер clocktable (D-5), пробелы покрытия
(D-6). Рекомендую D-1 и D-6 закрыть вместе с коммитом/на гейте T-354.
Отклонение «версия без миграции на ListBuffer» — **осознанное и обоснованное**
(проверено по коду), флаг для пакетного ревью M83. Наблюдение автора о
повестке/outline (пустой регион копируется) — **подтверждено по коду**,
вне diff T-353, находки F-1/F-2 для пакетного ревью M83/T-354.

---

## Соответствие контракту

- **AC-1 (TC-5).** Поиск: `queryFocus_lettersDoNotMovePoint` — реальный страж
  (клик по `search-input` → фокус → инъекции `N`/`C-f` через реестр →
  panelOwned резолвит их картой PANEL = Unbound → point не двигается;
  ассерты selected на строках 0/1). Clocktable: `motionEnd_scrollsToPointBelowTheFold_andBack`
  (M-> / M-< + scrollFraction) и `nextLine_scrollsTheReportStepwise` (40×C-n)
  ловят отсутствие скролла к point. Occur: `markRegionCopy…` (4 СИМВОЛА «top »,
  ring, mark снят), `reverseRegionCopy_leavesPointAtCopyEnd` (после обратной
  копии point=4 доказывается вторым регионом «b» — страж реально ловит
  «point не переехал»), `emptyRegion_mwIsNoOp`. Версия: паритет T-316
  подтверждён статически (см. «Решения автора»). Выполнено.
- **AC-2 (уроки T-315 ч.2).** Копия в instrumented — во внедряемый `KillRing`
  (`killRing = ring`/`killRing = killRing` в харнессах, ассерты `ring.head()`),
  не в системный буфер. Clocktable — один `Text` (не LazyColumn), скролл по
  высоте строки (`getLineTop/Bottom`, минимальный сдвиг — паттерн reveal).
  Выполнено.
- **AC-3 (зелёные прогоны).** Приняты по task-файлу/реестру таймингов
  (ревьюер не перепроверял — shell недоступен). Maestro 99/37 мигрированы на
  `tapOn`+`pressKey ENTER`, трассировка состояний корректна (разбор ниже);
  101/105/95/97/39a — тапов по строкам occur/поиска/отчёта нет (сверено grep
  по флоу), не тронуты — обоснованно.
- **FR-2/NFR-1 (пересборка только при смене данных).** Occur:
  `remember(snapshot)`; clocktable: `remember(snapshot?.table)`; search:
  `remember(state.results, state.contentResults, state.scope)`
  (`isContentScope = scope != HEADLINES` — производна от scope, ключ полный).
  Keystroke-путь VM/state не трогает → буфер стабилен. `LaunchedEffect(buffer)`
  на всех трёх: clamp point, mark=null, goalColumn=null (§8). Выполнено.
- **FR-3/FR-4.** Движения через `EmacsMotion` по offset-ам; SCROLL_UP/DOWN
  исключены из резолва на всех трёх поверхностях (урок круга 3 T-352 не
  повторён); страницы — `pageCursor` с клампом point (occur/search — колонка
  сохраняется через `offsetOf(target, col)`, строки однострочные — корректно;
  clocktable — начало целиком видимой строки, санкция контракта «как версия»).
  `C-SPC` toggle, пустой буфер inert (`lineCount == 0` guard). RET открывает
  строку под point (`rowOf(point)` клампится, `getOrNull` guard). Двойной тап
  открывает СВОЮ строку — интерпретация автора принята (прецедент повестки
  T-352: onClick при двойном тапе не срабатывает; см. «Решения»).
- **FR-5/NFR-2.** Occur/search: `display = remember(base, pointCol, regionCols,
  pointColor)` — пересобираются 1–2 строки; base (highlightedText) строится
  только при рекомпозиции затронутой строки; строки буфера — ссылки на
  `match.text`/`headline`/`hit.text` (без дублирования). Clocktable:
  `reportText = remember(snapshot.table, findMatches, currentMatch, …, point,
  regionBounds)` — один AnnotatedString отчёта на keystroke, это прямая
  санкция FR-5 («спаны по всему тексту»); порядок слоёв find → region → point
  корректен. Region-спаны строк: пересечение `[max(a,rowStart),
  min(b,rowStart+len))`, `\n`-позиции не рисуются — корректно.
- **FR-6.** `panelOwned = queryFocused || mxSheetOpen`;
  `KeyHostController.inject`: panelOwned → `panelKeymap = Keymaps.mode(PANEL)`
  (родитель root: только C-v/M-v/C-s/C-r/C-g/M-x/префиксы; буквы Unbound).
  Аппаратные буквы при фокусе поля идут в TextField (View-фокус), хост их не
  видит. `panelKeysForward` пересылает только C-s/C-r/C-g. Тап по результату
  возвращает фокус хосту (`requestFocus` в `onTapPoint`), C-g при фокусе поля
  уводит фокус к хосту (`ctrlG_leavesTheQueryField_thenMotionsWork` — реальный
  страж с `assertHostFocused`). Выполнено.
- **AC-6 S-061 (журнал/testTags).** Журнал `ui.<screen>.key` пишет хост
  (`journalCommands=true` по умолчанию); новые обработчики mark/M-w/RET
  вручную не журналируют (дублей нет). Имена команд — `set-mark-command`/
  `kill-ring-save`/`ret` (реестр M-x, прецедент повестки/outline T-352) и
  `EmacsMotion.logName`. testTags строк сохранены: `occur-match-N`,
  `search-result-<file>-<line>`, `search-content-result-<file>-<line>`,
  `clocktable-table`; новые теги — только баннеры
  (`*-mark-modeline`/`*-no-mark`, паттерн outline).
- **Запреты.** save-pipeline/ADR-0023 не тронуты; KeyHost/Keymap API (S-060)
  не менялись (биндинги добавлены в `occurKeymap`/`clocktableKeymap`/
  `searchKeymap` через `Keymaps.mode(...).apply` — разрешено S-061 §11);
  isearch-reveal T-333 сохранён (эффект `LaunchedEffect(findOpen, currentMatch,
  findMatches, tableLayout, tableViewportPx, tableScroll.maxValue)` без
  `tableScroll.value` в ключах; стражи `isearchReveal_*` ×3 на месте, включая
  «ручной скролл не перетягивается»). `ListBuffer.kt` изменён в заявленном
  объёме: кламп `lineLength` пустого буфера (`if (lines.isEmpty()) 0 else
  lines[row.coerceIn(...)]`) + JVM-страж `line length of an empty buffer is
  zero for any row` (до фикса — IndexOutOfBounds, страж реальный).
- **AppRoot/strings.** `killRing = container.killRing` проведён в Occur (L923),
  Clocktable (L951), Search (L1043) роуты; баннеры `occur_mark_region`/
  `clocktable_mark_region`/`search_mark_region` = «Mark · регион %1$d»
  (СИМВОЛЫ), `editor_no_mark` переиспользован; новых элементов UI нет.

### Особые точки внимания (запрос ревью) — результаты сверки

1. **Clocktable: offset-ы буфера vs display-текста.** Буфер = `table.lines()`,
   display = `snapshot.table`. Для LF-текста `lines()` + join `\n` round-trip
   точный: leading `\n` → строка 0 пустая (`starts[0]=0`), trailing `\n` →
   хвостовая пустая строка, `buffer.length == table.length` (арифметика:
   `starts[last] + 0` = длина текста). Offset-ы буфера и display совпадают
   ПОЛНОСТЬЮ, не только «до конца» — заявление автора консервативно.
   Единственный потенциальный источник расхождения — `\r\n`/`\r` в table (`lines()`
   схлопывает CRLF и срезает `\r`): org-отчёт приходит JSON-полем из Elisp
   (LF), доказательств CRLF в этом канале нет — фиксирую как наблюдение, не
   дефект. Скролл к point: `buffer.rowOf(point)` → `getLineTop/Bottom`
   (softWrap=false: логическая строка = экранная), `coerceAtMost(lineCount-1)`
   guard; страницы клампят point к первой/последней ЦЕЛИКОМ видимой строке
   (`top >= scrollTop` / `bottom <= viewportBottom`), `offsetOf(l, 0)`.
   Leading `\n`: C-e на строке 0 инертен (Emacs), каретка на `\n` невидима —
   предел D-8 T-352, автором задокументирован, страж `leadingBlankLine`
   реальный (C-n → C-SPC → C-e → M-w = первая строка отчёта; ловит любой
   сдвиг offset-ов буфера относительно display).
2. **Маestro 99/37: трассировка и гонка.** 99: единственный матч, point=0 уже
   на нужной строке; хост в фокусе с входа, тап фокус не уводит — ENTER всегда
   резолвится в `ret` → jump строки 0. Промежуточный ассерт «прыжок» слаб
   (текст «Задача два» виден и на экране occur), но шаг `back` + ожидание
   «совпадений в demo.org» однозначно дизамбигуирует состояние — трассировка
   корректна. 37: единственный результат, point-гонка не влияет (point=0),
   НО отложенный onClick несёт ещё и ВОЗВРАТ ФОКУСА хосту — до его срабатывания
   ENTER при фокусе поля запроса уходит в IME, а не в `ret` (D-1).
3. **Стражи круга 1 — не вакуумные.** `reverseRegionCopy` (occur): второй
   регион «b» после обратной копии доказывает point=4 (при дефекте был бы «t»).
   `emptyRegion_mwIsNoOp` ×3: баннер + `ring.head() == null` (до фикса баннера
   не было — копия шла). `contentScope_copy` (search): инъекции без waitForIdle
   между клавишами — ловят и remember-проекцию, и неверный источник буфера
   (headline вместо hit.text). `queryFocus_lettersDoNotMovePoint`: без
   panelOwned инъекция N резолвилась бы в next-line — ассерты selected падают.
   `leadingBlankLine` — см. п.1. JVM-страж `lineLength` пустого буфера — до
   фикса IndexOutOfBounds. Слабые места покрытия — D-6.
4. **Живые mark/point в copyRegionCommand** — подтверждено на всех трёх
   поверхностях (границы из делегатов state, не из `remember(mark, point)`);
   remember-проекция `regionBounds` осталась только для рендера/баннера —
   корректно. Дефект круга 1 автора исправлен по существу.
5. **Пустой буфер.** Occur/search: `ListBuffer(emptyList())`, движения/марк
   inert, `openAtPoint`/`jumpAtPoint` защищены `getOrNull`. Clocktable:
   `snapshot == null` → emptyList; но blank-table (`""`/`"\n"`) даёт
   `lineCount ≥ 1` при defensive-ветке «отчёт пуст» — D-5.

---

## Дефекты

| ID | Severity | Описание | Репродьюсер |
|---|---|---|---|
| D-1 | minor | Maestro 37: гонка возврата фокуса — ENTER до отложенного onClick уходит в IME поля запроса | медленный эмулятор / пауза перед ENTER (ниже) |
| D-2 | minor | pageCursor трёх поверхностей: stale-захват buffer после анимации (класс D-4 T-352) | смена данных на середине анимации C-v (ниже) |
| D-3 | minor | Occur/search: point/регион за truncation maxLines=2 невидимы (каретка уезжает в ellipsis-хвост) | длинная строка матча + C-e (ниже) |
| D-4 | minor | Clocktable: каретка невидима при point == table.length (M-> с trailing `\n`) и на пустой строке 0 | M-> на отчёте с trailing `\n` (ниже) |
| D-5 | minor | Clocktable blank-table: mark ставится и движения живут на невидимом буфере (§8 «пустой буфер») | snapshot table="" + C-SPC (ниже) |
| D-6 | minor | Пробелы покрытия: page-тесты не ассертят кламп point; tap→focus поиска без стража; reverse-copy только occur | сценарии ниже |
| D-7 | minor | Clocktable: M-w обратного региона не скроллит к point (конец копии за экраном) | mark внизу, point вверху, M-w (ниже) |

### D-1 (minor). Maestro 37: ENTER может уйти в IME поля запроса до возврата фокуса хосту

- **Файл:** `.maestro/37_drawer_search.yaml:141–152`; механика —
  `SearchScreen.kt` (`onTapPoint` → `requestFocus` хосту внутри ОТЛОЖЕННОГО
  `onClick` combinedClickable, ~300 мс double-tap timeout).
- **Суть:** после `inputText` фокус у поля запроса. `hideKeyboard` гасит IME,
  но фокус поля не снимает. `tapOn ".*second.org.*"` → onClick отложен;
  `pressKey: ENTER` отправляется сразу. Если ENTER приходит ДО onClick,
  аппаратное событие достаётся сфокусированному TextField (IME action), а не
  хосту — `ret` не исполняется, файл не открывается,
  `extendedWaitUntil "Фокус: Второй заголовок"` падает по таймауту. Комментарий
  флоу («point=0 уже на нужной строке, гонка не влияет») закрывает только
  point-составляющую гонки D-7 T-352, но не фокус-составляющую, специфичную
  для поиска. 6/6 PASS означает, что латентность команд Maestro перекрыла
  timeout; на холодном/медленном эмуляторе — источник флейков. Флоу 99 этой
  гонки не имеет (хост в фокусе с входа, поле не участвует).
- **Тест-репродьюсер (E2E, медленное устройство):**

  ```yaml
  # 37: между tapOn и ENTER искусственно удержать фокус поля —
  # на медленном эмуляторе гонка воспроизводится сама; для детерминизма
  # в instrumented-варианте: performClick по строке, БЕЗ waitUntil selected
  # сразу performKeyInput(ENTER) при queryFocused=true → opened == null.
  - tapOn: ".*second.org.*"
  - pressKey: ENTER   # до срабатывания onClick → IME action, не ret
  ```

  Страж-фикс: пауза ≥ double-tap timeout перед ENTER (`waitForAnimationToEnd`
  / sleep ~500 мс) либо ожидание признака постановки point. Миграция
  санкционирована контрактом — дефект только в робастности тайминга.
- **Фикс (предложение, код не правился):** короткая пауза перед `pressKey
  ENTER` в 37 (паттерн рекомендации D-7 T-352).

### D-2 (minor). pageCursor: устаревший buffer после анимации при смене данных (класс D-4 T-352)

- **Файлы:** `OccurScreen.kt:505–524`, `SearchScreen.kt:312–329`,
  `ClocktableScreen.kt:409–450` (`pageCursor`).
- **Суть:** `pageScope.launch { … }` захватывает `buffer` значением текущей
  композиции; `point` читается свежий (делегат state). Если за время анимации
  данные пересобрались (occur — замена снапшота реестром, search — новый
  запрос/батч скана, clocktable — rerun), `LaunchedEffect(buffer)` уже
  клампнул point в НОВЫЙ буфер, а кламп страницы считается по СТАРОЙ проекции:
  `oldBuffer.offsetOf(target, col)` может дать offset за пределами нового
  буфера / на чужой строке. Mark при пересборке снят, потери данных нет;
  самоизлечивается следующим движением (EmacsMotion клампит) или пересборкой.
  Урок D-12/T-352 (повестка применила `rememberUpdatedState`) на новые
  поверхности не перенесён. Clocktable дополнительно захватывает
  `tableViewportPx`/`tableLineHeightPx` на момент вызова (IME-ступени во время
  анимации) — пренебрежимо.
- **Тест-репродьюсер (instrumented):**

  ```kotlin
  // Длинный список occur; C-v запускает анимацию страницы.
  performKeyInput(KeyCode.V, ctrl = true)
  // На середине анимации — замена снапшота КОРОТКИМ списком (registry.setOccur).
  composeRule.runOnUiThread { registry.setOccur(shortSnapshot) }
  composeRule.waitForIdle()
  // Страж: point внутри нового буфера (иначе каретки нет нигде).
  assertTrue(point <= newBuffer.length) // СЕЙЧАС может быть КРАСНЫМ
  ```
- **Фикс (предложение):** `rememberUpdatedState` для buffer (паттерн повестки
  T-352) либо перечитывание проекции после анимации.

### D-3 (minor). Occur/search: point и регион за пределами maxLines=2 невидимы

- **Файлы:** `OccurScreen.kt:1035–1042` (`maxLines = 2, overflow = Ellipsis`),
  `SearchScreen.kt:1047–1054`/`926–933`; буфер = ПОЛНАЯ строка
  (`match.text`/`headline`/`hit.text`).
- **Спека:** S-061 FR-5/§7 (каретка-спан, регион-спан).
- **Суть:** display усекается Compose-overflow до 2 визуальных строк, буфер
  несёт полный текст. `C-e`/`C-f`/`M-f` уводят point в усечённый хвост —
  спан рисуется в `AnnotatedString` полного текста, но layout его не
  показывает: каретка невидима, регион через хвост рисуется с «дырой».
  В отличие от outline (T-352), здесь сдвиг offset-ов не нужен (ellipsis
  ЗАМЕЩАЕТ хвост, префикс не сдвигается) — тап и копия арифметически верны
  (`getOffsetForPosition` по усечённому layout даёт offset префикса;
  `buffer.text` копирует полный фрагмент). Это предел рендера «полная строка
  в буфере, 2 строки на экране», не ошибка проекции. UX-нюанс для догфуда
  M83 (длинная строка матча: пользователь не видит, где point).
- **Тест-репродьюсер (instrumented + visual):**

  ```kotlin
  // Матч с текстом длиннее 2 визуальных строк (например 300 символов).
  // C-e → point = конец строки буфера.
  performKeyInput(KeyCode.E, ctrl = true)
  // Ожидание UX: каретка видима. Факт: спан за пределами ellipsis —
  // скриншот-ассерт фона каретки в видимой области падает.
  ```
- **Фикс (предложение, на усмотрение):** раскрывать строку под point до
  полного текста (maxLines по условию) либо клампить видимую проекцию
  каретки к последней видимой позиции (как ellipsis-проекция outline).
  Не блокирует коммит.

### D-4 (minor). Clocktable: каретка невидима на point == table.length и на пустой строке

- **Файл:** `ClocktableScreen.kt:750–756` (`if (point < snapshot.table.length)`
  — спан только внутри текста).
- **Спека:** S-061 FR-5/§7; предел «каретка-спан» (D-8 T-352).
- **Суть:** отчёт org заканчивается `\n` → `buffer.length == table.length`,
  `M->`/`C-e` на хвостовой пустой строке ставят point == length — каретки
  нет. Leading `\n` (строка 0 пустая): point=0 кроет `\n` — невидим (автор
  задокументировал как предел D-8, страж `leadingBlankLine` покрывает
  движения/копию). Различить `C-e` и позицию на последнем символе визуально
  нельзя — общий предел подхода, санкционированного спекой. Фиксирую как
  minor-нюанс UX для visual/dogfood T-354, не регрессию.
- **Тест-репродьюсер (описание шагов):** отчёт с trailing `\n`; `M->`;
  скриншот: каретки нет нигде (point на хвостовой пустой строке). Ожидание
  UX — видимый индикатор позиции (например, спан на последней видимой
  строке или отдельная каретка-полоса).

### D-5 (minor). Clocktable blank-table: mark ставится на «пустом» отчёте

- **Файл:** `ClocktableScreen.kt:315–317` (`table?.lines()`), `382–385`
  (`setMarkCommand` guard `lineCount == 0`), `760–773` (defensive-ветка
  `table.isBlank()` → `clocktable-empty`).
- **Спека:** S-061 §8 («Пустой буфер: point = 0, mark снят, движение — no-op»).
- **Суть:** `"" .lines()` = `[""]` (lineCount 1), `"\n".lines()` = `["", ""]`.
  При blank-таблице экран показывает «отчёт пуст» (Text отчёта нет), но
  буферная модель считает буфер непустым: C-SPC ставит mark=0 и показывает
  баннер «Mark · регион 0» поверх empty-состояния; движения «ходят» по
  невидимому тексту; M-w на whitespace-таблице копирует пробелы. Occur/search
  в аналогичной ситуации строят `emptyList()` и inert — поверхности
  расходятся в трактовке пустого буфера. Edge (org обычно возвращает нулевую
  таблицу, не blank — ветка defensive), потому minor.
- **Тест-репродьюсер (instrumented):**

  ```kotlin
  composeRule.setContent {
      AndromacsTheme { ClocktableScreen(
          snapshot = ClocktableSnapshot("home.org", "today", table = ""),
          onClose = {}, killRing = ring) }
  }
  composeRule.onNodeWithTag("clocktable-empty").assertIsDisplayed()
  performKeyInput(KeyCode.SPACE, ctrl = true)
  composeRule.waitForIdle()
  // §8: пустой буфер — mark не ставится.
  composeRule.onNodeWithTag("clocktable-mark-modeline").assertDoesNotExist() // СЕЙЧАС КРАСНЫЙ
  ```
- **Фикс (предложение):** строить буфер как `emptyList()` при
  `table.isNullOrBlank()` (либо guard `buffer.length == 0` в mark/движениях).

### D-6 (minor). Пробелы покрытия: кламп point страницами, tap→focus, reverse-copy

- **Файлы:** `OccurScreenTest.occurCtrlV…` (770–828),
  `ClocktableScreenTest.ctrlV…` (502–544), `SearchScreenTest.ctrlV…`
  (250–295); `SearchScreenTest.resultTap…` (335–351);
  `OccurScreenTest.motionKeys…` (1443–1463).
- **Суть:** не дефект кода — дефект покрытия.
  1. Page-тесты всех трёх поверхностей ассертят ТОЛЬКО скролл окна; кламп
     point к видимой строке (контракт: «страницы клампят point», S-058 FR-3)
     не проверяется ни одним ассертом (код клампа есть, но регрессию не
     поймает). Прецедент D-9 T-352.
  2. Поиск: возврат фокуса хосту по тапу (`onTapPoint` → `requestFocus`) —
     ключевой элемент FR-6 и предусловие ENTER — не ассертится
     (`assertHostFocused` есть только в C-g-тесте).
  3. `reverseRegionCopy` — только occur; search/clocktable делят тот же код
     копии, но обратного стража нет (emptyRegion ×3 есть).
  4. Occur `motionKeys…`: комментарий обещает «C-e — конец строки, C-a —
     начало», но C-a не нажимается, а эффект C-e не ассертится (проверяется
     только баннер M-w без mark).
- **Тест-репродьюсер (сценарии):**

  ```kotlin
  // 1. Occur: 60 строк, point=0; C-v ×2 (первая строка уехала).
  // Страж: selected у ПЕРВОЙ ВИДИМОЙ строки (кламп вниз), колонка сохранена.
  composeRule.onNodeWithTag("occur-match-1").assertIsNotSelected()
  // + ассерт selected на строке из visibleItemsInfo.first().
  // Clocktable: M-> (point в конце), C-v у конца инертен; M-v ×k —
  // скролл к point вверх; страж: point == начало последней ЦЕЛИКОМ видимой
  // строки (через копию C-SPC+C-a+M-w первой видимой строки после M-v).
  // 2. Поиск: performClick по строке → waitUntil selected →
  // composeRule.assertHostFocused("search-key-host").
  // 3. Search/clocktable: зеркало occur reverseRegionCopy.
  ```

### D-7 (minor). Clocktable: M-w не скроллит к point, когда конец копии за экраном

- **Файл:** `ClocktableScreen.kt:388–406` (`copyRegionCommand` — нет
  `scrollPointIntoView()` после `point = bounds.second`).
- **Спека:** S-059 FR-4 (point в конце копии) + S-061 FR-5 (скролл к point).
- **Суть:** обратный регион (mark ниже point, конец копии = mark за нижней
  кромкой): после M-w point переезжает в конец копии, но окно не следует —
  каретка оказывается за экраном до следующего движения. Прямой регион
  обычно виден (движения скроллят), потому edge. Emacs окно тоже не
  принудительно скроллит на kill-ring-save, но FR-5 требует «скролл к point»
  как поведение поверхности; минимальный сдвиг после копии был бы
  согласован с movePoint. Minor, на усмотрение primary.
- **Тест-репродьюсер (описание шагов):** длинный отчёт; `M->` (point и окно
  внизу), `C-SPC` (mark внизу), `M-<` (point=0, окно вверху), `M-w` →
  point = mark (низ, за экраном). Скриншот: каретки нет в видимой области;
  ожидание — окно доскроллировано к концу копии.

---

## Решения/интерпретации автора — вердикт по коду

1. **Версия без правок (отклонение от буквы FR-2).** ПРИНЯТО как осознанное и
   обоснованное. Проверено: `VersionCursor` (offset point/mark, `setMark`
   toggle, `regionText` → null при пустом регионе — канон §8, `afterCopy` →
   point=end, mark снят), `ListMotionDocument(text.lines(), text.endsWith("\n"))`
   (trailing `\n` — семантика редактора; `ListBuffer.endsWithNewline = false`
   жёстко, миграция потеряла бы финальный `\n`), визуальные C-n/C-p
   (`visualLineOf`/`verticalTarget`, паритет T-273 — EmacsMotion над
   ListBuffer логический, перенос сломал бы санкционированное поведение),
   тап→point, M-w → clipboard+ring, C-g. Контракт S-061 по СУЩЕСТВУ выполнен;
   AC-1 «версия — регион и M-w» покрыт `VersionViewScreenTest`/
   `VersionCursorTest` (прогон автора принят). Расхождение с буквой FR-2
   («каждая поверхность строит ListBuffer») — флаг F-3 для пакетного ревью
   M83 (выровнять формулировку спеки или зафиксировать исключение), не дефект
   объёма T-353 (контракт задачи прямо предусматривает «проверку паритета»).
2. **Текст буфера occur = match.text, номер вне буфера.** Подтверждено
   (тап по номеру: `tapWindow.x < textBounds.left` → 0). Санкционировано.
3. **Буфер поиска = отображаемый список, смена scope пересобирает.**
   Подтверждено (ключи remember, `isContentScope` производна от scope;
   позиция «файл·строка» вне буфера, тап по ней → конец строки).
4. **Clocktable: буфер = table.lines(), display = table; reveal не тронут.**
   Подтверждено и УСИЛЕНО: offset-ы совпадают точно для LF-текста (см.
   «Особые точки» п.1); страницы клампят к целиком видимой строке (начало
   строки — санкция контракта).
5. **FR-6 структурная защита + C-g уводит фокус.** Подтверждено по
   `KeyHostController.inject`/PANEL-карте; комментарий T-310 теперь
   соответствует коду. Нюанс: при активном mark первый C-g снимает mark и
   фокус поля остаётся (второй C-g уводит) — порядок Emacs-семантики
   (деактивация mark — приоритет), наблюдение для догфуда, не дефект.
6. **copyRegionCommand — живые mark/point.** Подтверждено ×3; remember-
   проекция только для рендера. Дефект круга 1 исправлен по существу,
   стражи реальные.
7. **Двойной тап открывает СВОЮ строку.** Принято: onClick при двойном тапе
   не срабатывает, point может быть на другой строке; открытие tapped-строки
   соответствует намерению пользователя и прецеденту повестки T-352
   (`handleRowTap` своей строки). Отклонение от буквы FR-4 («строку под
   point») задокументировано в контракте — приемлемая интерпретация.
8. **Деплой/полный гейт на T-354.** Соответствует плану спеки §12 и
   прецеденту T-352; точечные проверки круга 1 — по контракту.

---

## Наблюдения (вне классификации дефектов)

1. **CRLF в clocktable-таблице** — единственный потенциальный источник
   расхождения offset-ов буфера/display (`lines()` срезает `\r`). Канал:
   JSON-поле `table` из Elisp (LF); доказательств CRLF нет. Если движок
   когда-либо отдаст CRLF, спаны/копия поедут построчно — стоит добавить
   нормализацию или JVM-страж «buffer.text == table» на гейте T-354.
2. **Поиск: тап→фокус хосту не гасит IME поля** — клавиатура может остаться
   поднятой после тапа по результату (host.requestFocus без hideKeyboard);
   движения работают, UX-нюанс для догфуда.
3. **Clocktable C-g не закрывает mx-палитру** (occur: `else -> mxSheetOpen =
   false`; clocktable: ветки нет). При открытой палитре хост без фокуса,
   C-g через инъекцию инертен; Back палитру закрывает. Расхождение
   поверхностей, вероятно наследие прежнего обработчика — на усмотрение
   primary/пакетного ревью.
4. **Point/mark не переживают jump-and-back** (hoisted `remember` экрана,
   паттерн outline T-352, санкционировано контрактом): возврат из прыжка
   occur сбрасывает point в 0. Отличие от повестки (VM-модель) известно.
5. **NFR-1/NFR-2 подтверждены статически** (мемоизация буферов, ссылки на
   канонические строки, спаны 1–2 строк; clocktable — один AnnotatedString
   по санкции FR-5). Замеры до/после — обязательны на гейте T-354
   (канон OQ-018), особенно occur-снапшот ≤1000 строк и поиск.
6. **Слабые substring-ассерты баннеров** («4» совпало бы и с «14») —
   компенсированы точными ассертами ring.head(); на гейте можно усилить
   `assertTextEquals` полным текстом баннера.
7. **Ограничение метода:** shell в сессии ревьюера запрещён — `git diff`
   не снимался, тесты не прогонялись; объём diff принят по брифу, файлы
   прочитаны целиком. Повестка/outline в рабочем дереве = состояние a126627
   (T-353 их не правит) — находки F-1/F-2 ниже проверены по этому коду.

---

## Находки ВНЕ diff T-353 (для пакетного ревью M83 / T-354)

### F-1. Повестка и outline копируют пустой регион (против S-059 §8) — наблюдение автора ПОДТВЕРЖДЕНО

- **Код (состояние a126627, T-352):** `OutlineScreen.copyRegionCommand`
  (L1315–1328): `bounds = regionBounds` non-null при mark == point →
  `buffer.text(x, x)` = `""` → `clipboard.setText("")`, mark снимается.
  `AgendaScreen.copyRegionCommand` (L1023–1042) + `AgendaViewModel.regionText`
  (L749–752): при mark == point возвращает `""` (не null) → тот же путь.
- **Канон:** S-059 §8 («Выделение пустое (mark == point) — no-op»);
  `VersionCursor.regionText` → null (канон версии), `KillRing.push("")` —
   no-op (ring защищён), но СИСТЕМНЫЙ буфер затирается пустотой и mark
  деактивируется — пользователь теряет прежнее содержимое clipboard.
- **Классификация (предложение пакетному ревью):** major — прямое нарушение
  явного edge-канона в штатном сценарии (C-SPC, M-w без движения), обе
  поверхности; фикс тривиален (null/no-op при пустом регионе, паттерн T-353).
- **Репродьюсер (instrumented, повестка):** C-SPC → M-w без движения;
  ассерт: clipboard не изменён (прежний текст), баннер «Mark is not set»,
  mark снят? — по канону no-op: mark остаётся. Сейчас: clipboard = "".
- **Вне объёма T-353** (R-DISCIPLINE): автор не правил T-352-код — верно.

### F-2. Outline: copyRegionCommand читает remember-проекцию regionBounds (stale при серии клавиш)

- **Код:** `OutlineScreen.kt:1316` (`val bounds = regionBounds` —
  `remember(mark, point)`), контраст — живое чтение в T-353 ×3 и повестка
  (VM state). Тот же дефект, что автор нашёл и исправил в своём круге 1
  (2 падения instrumented): серия быстрых клавиш/инъекций обгоняет
  рекомпозицию → копия по устаревшим границам (или её отсутствие).
  Стражи outline идут с waitForIdle между клавишами — не ловят.
- **Классификация (предложение):** major-кандидат (реально достижимо
  аппаратным autorepeat; потеря копии), решает пакетное ревью.
- **Репродьюсер:** зеркало occur `reverseRegionCopy`/`contentScope_copy`
  без waitForIdle между инъекциями на outline — до фикса красный.

### F-3. Версия: отклонение от буквы FR-2 — выровнять формулировку спеки

- Миграция на ListBuffer обоснованно не делается (trailing `\n` + визуальные
  строки T-273, см. «Решения» п.1). Пакетному ревью M83: зафиксировать
  исключение в S-061 FR-2 (или amend), чтобы AC-6/FR-2 не читались как
  требование миграции версии. Дефектом T-353 не считаю.

---

## Итоговая сводка

| Severity | Count | ID |
|---|---|---|
| blocker | 0 | — |
| major | 0 | — |
| minor | 7 | D-1 (Maestro 37 фокус-гонка ENTER), D-2 (stale pageCursor ×3), D-3 (ellipsis-хвост невидим), D-4 (каретка point==length/пустая строка), D-5 (blank-table mark), D-6 (покрытие: page-кламп/tap-focus/reverse), D-7 (M-w без скролла к концу копии) |

**Вердикт по AC задачи:** AC-1 — выполнен (стражи TC-5 реальные, версия —
паритет T-316 подтверждён); AC-2 — выполнен (внедряемый ring, clocktable —
один Text); AC-3 — выполнен с оговоркой (зелёные прогоны приняты по
task-файлу, ревьюер не перепроверял; Maestro-робастность — D-1).

**Рекомендация:** к коммиту T-353 готово (0 blocker/major). D-1 (пауза перед
ENTER в 37) и D-6 (стражи клампа point страницами + tap→focus) рекомендую
закрыть вместе с коммитом/на гейте T-354; D-2 — точечный фикс
rememberUpdatedState по желанию primary (класс известен, самоизлечивается);
D-3/D-4/D-5/D-7 — UX/edge, на усмотрение primary и догфуда M83. Находки
F-1/F-2 (повестка/outline, вне diff) передать в пакетное ревью M83/T-354 —
F-1 подтверждён по коду a126627, классификация предложена. Отклонение
«версия без ListBuffer» принять, спеку выровнять (F-3).
