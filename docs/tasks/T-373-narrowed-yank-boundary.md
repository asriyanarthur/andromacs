# T-373: вставка в конце суженной задачи показывает следующую задачу

- **ID:** T-373
- **Статус:** `done` — закрыт 2026-12-10 (dogfood подтверждён владельцем:
  «принимаю»; ревью круга 4 PASS 0/0/0). Архив — [M85](../history/milestones/M85.md)
  (дефект dogfood пост-закрытия M85).
- **Milestone:** дефект сужения/yank (S-059/S-017/S-029; родственно T-335 D-1/D-2)
- **Связь со спецификацией:** [S-017](../specs/S-017-narrowing-in-editor.md) FR-3/FR-4
  (границы сужения при правках), [S-059](../specs/S-059-mark-copy-yank.md)
  FR-5 (yank), [S-029](../specs/S-029-windowed-editor.md) (окно)
- **Обоснование выбора движка:** `не применимо` — границы сужения/окна при
  правке; Org-семантика не затрагивается (R-ENGINE).

## Контекст

Владелец (2026-12-10): «открываем суженную задачу, копируем что-нибудь и
вставляем в последний символ в задаче → следующая задача попадает в видимую
часть». Алгоритм: сужение к задаче → копирование → вставка в конце задачи.

**Гипотеза:** сужение — построчный диапазон `[startLine, endExclusive)`.
Вставка в point-max сужения (offset = `lineStartOffset(endExclusive)` = начало
строки СЛЕДУЮЩЕЙ задачи) физически сливает вставленный текст со строкой
следующей задачи (если вставка не заканчивается `\n`).
`shiftNarrowingForMxEdit` (граничная ветка `editedLine == endExclusive`,
T-335) расширяет сужение до `editedEndLineExclusive = lineOf(after-1)+1` —
ЦЕЛОЙ слитой строки, включая исходный текст следующей задачи → она видна.
Канон Emacs: сужение байтовое (BEGV/EGV), EGV после вставки = конец
вставленного текста, следующая задача за EGV — не видна. Построчная модель
не выражает частичную строку.

## Описание работы

1. Репродьюсер (instrumented): сужение к задаче, копирование, вставка в конце
   (point-max / последний символ) → следующая задача НЕ видна (whole-file и
   оконный режим; вставка с `\n` и без).
2. Фикс по подтверждённому root-cause: граница сужения после вставки на
   point-max не должна включать исходный текст следующей задачи.
3. Регресс T-335/T-334 (сужение/окно при правках) и editor-классов.

## Acceptance criteria

- AC-1: репродьюсер зелёный — вставка в конце суженной задачи не показывает
  следующую задачу (сужение/видимая часть не включает её исходный текст).
- AC-2: регресс сужения/окна (EditorWindowedNarrowedTest, T-335-кейсы) и
  editor-классов зелёный; JVM editor + check.sh. **Амандмент 2026-12-10
  (R-CONTRACT, по R-ARCH §4.7):** два JVM-кейса T-335 D-1
  (`EditorViewModelMarkTest`: `yank at the narrowing end boundary stays
  visible…`, `single-line yank…`) закрепляют ДЕФЕКТ — ассертят видимость
  слитой строки ЦЕЛИКОМ (`rowC* C`/`rowA* C`). Их ожидания уточняются:
  вставленный текст виден, исходный текст следующей задачи — НЕТ
  (канон Emacs EGV); буфер/байты вне правки и undo-ассерты не меняются.
  Остальные ожидания — без правок.
- AC-3: Maestro точечный (00,50,97,90) PASS.
- AC-4: мутационный контроль: откат фикса → репродьюсер red (m1); плюс
  m2 (write partial через replaceWindowEdit → потеря хвоста), m3 (снапшот
  без endOffset → undo), m4 (remember-ключ без endOffset → stale-срез),
  m6 (пропуск маркера в оконном typing) — по плану R-ARCH §5.

## Definition of done

AC выполнены; docs обновлены; коммит Conventional; деплой итерационный;
ревью — по усмотрению primary (S-фикс) / пакет.

## Dogfood-чек-лист

1. Сужение к задаче → копирование текста → вставка в конце задачи —
   следующая задача НЕ появляется в видимой части.
2. Вставка с завершающим `\n` и без — обе не показывают следующую задачу.
3. Большой файл (оконный режим): то же.
4. Регресс: правки внутри сужения (Enter/набор) — сужение следует правкам,
   границы не «съезжают» на соседние задачи.

## Необходимые тесты

- instrumented репродьюсер (новый класс);
- регресс EditorWindowedNarrowedTest/EditorMarkKillRingTest/editor-классы;
- JVM `:app` editor; Maestro 00,50,97,90.

## Риски

- Фикс границы не должен сломать T-335 (вставка на point-max принадлежит
  сужению — Emacs BEGV/EGV) и T-334 (ходьба C-n/C-p по сужению).

## Контракт реализации (ред. 2026-12-10, R-ARCH вариант A-гибрид)

R-ARCH выполнен (субагент `architect`, отчёт в сессии 2026-12-10):
рекомендация — **A-гибрид**: `endOffset: Int?` поверх построчной модели,
два режима, partial-write через существующий `EditorBuffer.replaceRanges`
(S-064/ADR-0025). Варианты B (байтовая первичная модель) и C1–C4 отклонены
с обоснованием (широкий refactor / невидимая вставка / «чинка» буфера /
потеря single-source-of-truth / blast-radius typing T-103).

**Координаты:** `endOffset` — абсолютный LF-offset пространства
`editableText()` (UTF-16 code units, CRLF нормализован), НЕ UTF-8-байты
(паритет point/selection/RangeEdit, ADR-0025). Имя `endOffset` (не
`endByteOffset`).

**Модель:**
- `EditorNarrowingState.endOffset: Int? = null`; null = конец по строке
  `lineStartOffset(endExclusive)` — ВСЕ прежние пути байт-в-байт прежние
  (вся новая логика под guard `!= null` либо создаёт partial только на
  граничном merge). Инвариант non-null:
  `lineStartOffset(endExclusive−1) < endOffset < lineStartOffset(endExclusive)`
  и `endOffset < documentLength`.
- Эффективный конец `E = endOffset ?: lineStartOffset(endExclusive)`;
  `pointMax = E` в `movePoint`/`movePointTo`/`mcBounds`. EmacsMotion НЕ
  менять — кламп `[pointMin, pointMax]` уже корректен для mid-line E
  (проверено: C-e/C-n/vertical/word клампятся).
- Маркер-правила (Emacs insertion-type t), правка `[from,to)→repl` в
  координатах СТАРОГО буфера, `Δ = lenLF(repl) − (to−from)`:
  `to ≤ E → E+=Δ`; чистая вставка в E → `E = from+lenLF(repl)`;
  `from ≥ E → без изм.`; пересечение E — defensive `E = from+lenLF(repl)`
  (входы partial-режима клампятся к `[B,E]`).
- Канонизация после сдвига: E на начале строки k → `window=(start,k)`,
  `endOffset=null`; E внутри строки k → `window=(start,k+1)`,
  `endOffset=E`; E == documentLength → `window=(start,lineCount)`, null.
- `lenLF` = длина после нормализации `\r\n`/`\r` → `\n`. Субфикс
  координатной консистентности (латентный CRLF-баг, отмечен R-ARCH §4.6):
  `after`/курсор в replaceRange/mxInsertText и `searchFrom` в
  applyReplacement считаются в LF-длине.

**Пути правок (поддержание маркера):**
1. `replaceRange` (yank/M-y), `mxInsertText`, `applyReplacement` — точный
   span `(from,to,lenLF)` новым опциональным параметром `applyMxEdit`;
   маркер обновляется ПОСЛЕ построчного `shiftNarrowingForMxEdit`
   (построчная логика D-1/D-2/N-1 не меняется). В partial-режиме входы
   клампятся к `[B,E]`; в null-режиме клампинг НЕ добавляется (нулевое
   изменение поведения).
2. `applyMxEdit` без span (planning/TODO/clock/ID): маркер трогаем ТОЛЬКО
   если уже partial; `editedLine < endExclusive−1 → E += байтовая дельта
   буфера`; правка на/после последней строки E не двигает (defensive).
   Merged-строка не начинается с `*` → headline-команды её не таргетируют
   (принятый компромисс, R-ARCH §4.5).
3. `onTextChanged` (typing whole-file/narrowed): partial →
   `replaceRanges(RangeEdit(B, E, text))` (невидимый хвост НЕ входит в
   write-диапазон — сохраняется движком дословно), `E' = B + lenLF(text)`,
   канонизация. Null → прежний `replaceWindowEdit` (T-103: разделитель
   сохраняется, слияния нет).
4. `onWindowTextChanged` (typing оконный): partial и `E ≥ конца
   editWindow` → прежний preserving-endings write + `E += lenLF(text) −
   (We−Ws)`; partial и E внутри editWindow → `replaceRanges(RangeEdit(Ws,
   E, text))`, `E' = Ws + lenLF(text)`, editWindow производный от E';
   канонизация + `setOuterBounds`/`setWindow`. Early-return
   `keepNarrowingCoveringWindow` по line-delta==0 маркер НЕ пропускает
   (маркер обновляется в вызывающем пути отдельно, мутация m6).
5. mc fan-out (`applyMcEdit`/`shiftMcBoundaries`): байтовый fold по
   сортированным правкам в координатах СТАРОГО буфера против oldE
   (`end ≤ oldE → acc+=Δ`; `start ≥ oldE → без изм.`; пересечение —
   defensive). Partial → канонизация всегда; null → partial создаётся
   ТОЛЬКО граничной вставкой в oldE без завершающего `\n` (паритет D-1).
6. Undo/redo: `WindowSnapshot.narrowingEndOffset: Int?`;
   `currentSnapshot()` пишет, `applyRestoredWindow` восстанавливает с
   валидацией инварианта к восстановленному буферу (невалиден → сброс
   endOffset, окно прежним путём).
7. Сброс: `showWholeFile`/`releaseBuffer`/`resolveNarrowing`/
   `mxNarrowToSubtree`/TheirLoaded — свежий `EditorNarrowingState()`
   (endOffset=null автоматически); `revalidateWindow` — сброс endOffset
   при инвалидации окна/инварианта; `applySessionNarrowing` «local window
   wins» — endOffset сохраняется (copy).

**View (EditorScreen):**
- срез `text` и `findCorpus` клипаются до `E − origin` (origin =
  windowStartOffset в оконном / lineStart(narrow.startLine) в narrowed
  whole-file); ключи `remember` ОБЯЗАТЕЛЬНО включают `endOffset`
  (мутация m4). Клип — substring среза поддерева, O(поддерева) (T-156).
- `narrowedWindowOf`/`narrowWindow` валидируют partial-инвариант
  (defensive: невалидный endOffset игнорируется).
- Выборка/курсор клампятся длиной клипа существующими coerce-путями
  (localSelection/absoluteCursorOffset/applyInsertedRegion) — правок не
  требуют; IME-diff submitText шлёт текст поля (клипнутый) — VM
  partial-ветка его обрабатывает.

**Запреты:** `EditorWindow` не менять; EmacsMotion не менять; буфер не
«чинить» разделителем (после widen слитый текст виден — канон); null-режим
байт-в-байт прежний; без новых зависимостей; red-репродьюсер не коммитить
без фикса.

**Проверки:** JVM `:app:testDebugUnitTest :core:editor:test :core:emacs:test
:core:keys:test :core:parser:test`; instrumented точечно
`EditorNarrowedYankTest` + регресс editor-классов (EditorWindowedNarrowedTest,
EditorMarkKillRingTest, SharedKillRingFlowTest, EditorScreenStateTest, mc);
Maestro 00,50,97,90; `scripts/check.sh`; мутации m1–m4,m6.

**Тесты (новые):** JVM `EditorViewModelNarrowingEndTest` (маркер: граничная
вставка без/с `\n`, typing после merge + байтовая сохранность хвоста,
канонизация backspace/`\n`, M-y, undo/redo, widen, кламп движений,
mxInsertText); instrumented расширения `EditorNarrowedYankTest` (yank с
`\n`, typing после merge → widen видит слитые байты, M-y, undo, C-e/C-n на
частичной строке, оконный вариант >150 KiB). Амандмент 2 JVM-ожиданий D-1
(AC-2) — вставка видна, следующая задача скрыта.

## Зависимости

- От: dogfood владельца (сборка b4243ee); на: закрытие M85 (T-365) — независимо.

## Оценка сложности

S–M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- instrumented репродьюсер (новый)

## Точка возобновления

**Root-cause ПОДТВЕРЖДЁН репродьюсером (red).** Репродьюсер
`EditorNarrowedYankTest.narrowedTask_copyThenYankAtPointMax_nextTaskStaysHidden`
(в рабочем дереве, НЕ закоммичен — red до фикса): сужение к задаче A
(`* TODO Task A\nbody A\n`), копирование «body A» (C-n/C-a/C-SPC/C-e/M-w),
`M->` (point-max) + `C-y` → «Task B» виден (ассерт count=0 падает, найден 1).

**Механизм (подтверждён):** сужение — построчный диапазон `[start, end)`.
point-max = `lineStartOffset(endExclusive)` = начало строки СЛЕДУЮЩЕЙ задачи.
Вставка БЕЗ завершающего `\n` на point-max физически сливает вставленный текст
со строкой следующей задачи (delta == 0, число строк не меняется).
`shiftNarrowingForMxEdit` (граничная ветка `editedLine == endExclusive`, T-335
D-1) расширяет сужение до `editedEndLineExclusive = lineOf(after-1)+1` — ЦЕЛОЙ
слитой строки, включая исходный текст следующей задачи → она видна.
Вставка С `\n` — корректна (новые строки принадлежат сужению, следующая задача
остаётся за ним). Баг ТОЛЬКО для вставки без `\n` на point-max.

**Канон Emacs:** сужение байтовое (BEGV/EGV-маркеры). После вставки на EGV
новый EGV = конец вставленного текста (байт `after`), следующая задача за
EGV — не видна, даже если физически слилась в буфере (видна после widen).
Построчная модель приложения не выражает частичную последнюю строку.

**Дизайн фикса (M/L, модельное изменение S-017 — рекомендуется R-ARCH):**
байтовая граница конца сужения. Вариант: `EditorNarrowingState.endByteOffset:
Int?` (null = конец по строке `lineStartOffset(endExclusive)`; non-null =
частичная последняя строка, accessible end = endByteOffset).
- `shiftNarrowingForMxEdit`: граничный merge без `\n` → endByteOffset = `after`
  (конец вставки), window.endExclusive округляется вверх до слитой строки.
- View (`text` среза, EditorScreen ~1214): клип последней строки до
  endByteOffset (построчно, O(поддерева), не substring всего документа).
- pointMax (movePoint/publishPointTo, ~1633): endByteOffset вместо
  lineStartOffset(endExclusive).
- **Поддержание сквозь правки (ключевой риск):** endByteOffset — EGV-маркер,
  должен сдвигаться/расширяться при правках на границе и сохраняться при
  правках внутри; вставка `\n` на границе завершает строку → endByteOffset
  сбрасывается. Пути: `shiftNarrowingForMxEdit` (M-x/yank), `onTextChanged` →
  `replaceWindowEdit` (core, typing whole-file), `onWindowTextChanged`
  (windowed). Без поддержания баг повторяется на следующей правке.
- Сброс при widen/смене сужения/загрузке.

**Риски:** регресс T-334 (ходьба C-n/C-p по сужению) и T-335 (M->+C-y на
границе, D-1 намеренно показывал слитую строку — фикс должен показывать
ВСТАВЛЕННЫЙ текст, не следующую задачу; сверить ассерты T-335). Полная
регрессия editor-классов обязательна.

**Сессия 2026-12-10 (вторая половина):** R-ARCH выполнен (вариант
A-гибрид); фикс реализован (`3570e28`) + 3 фикс-круга по ревью
R-REVIEW-IND (`b7dd42b` D1–D6, `e139435` N1/N4/N5, `8ace96d` K1/K2).
Ревью: 0/6/2 → 0/1/4 → 0/1/1 → **круг 4 PASS 0/0/0** — препятствий
к закрытию со стороны ревью нет. Все проверки зелёные
(JVM полные, instrumented 129/129, мутации m1–m4/m6 + репродьюсеры
red→green, Maestro 4/4 ×3 прогона, check.sh SUCCESS ×4). **Деплой
выполнен** (`b2aad8a`, sha `13fe596b…`, реестр). **Dogfood ожидается**
(чек-лист 4 пункта). Отложено по решению владельца: D7 (stale-маркер
composing-гонка, пре-existing T-162), N2 (table-строки после слитой),
N3 (правка после E при коротком yank) — отдельные задачи по запросу.
**Закрытие (2026-12-10):** dogfood подтверждён владельцем («принимаю»);
ревью круга 4 PASS 0/0/0 — препятствий нет. Задача закрыта, архив —
[M85](../history/milestones/M85.md) (дефект dogfood пост-закрытия).
Отложенные D7/N2/N3 — в хвостах M85 (отдельные задачи по запросу).
Далее — M86 T-368 (apply/write-path).

## R-ARCH-бриф (готов к запуску субагента `architect`, read-only)

**Вопрос:** как представить доступный конец сужения (Emacs EGV) байтовым
offset'ом, чтобы вставка без завершающего `\n` на point-max не раскрывала
исходный текст следующей задачи, и как поддерживать этот конец сквозь все
пути правок (маркер-семантика), не сломав построчное окно S-029 и ходьбу T-334?

**Затронутые модули/файлы:**
- `app/.../editor/EditorState.kt` — `EditorNarrowingState` (кандидат:
  `endByteOffset: Int?`, null = конец по строке).
- `app/.../editor/EditorViewModel.kt` — `shiftNarrowingForMxEdit` (~1480),
  `replaceRange` (~1851, yank/M-x), `onTextChanged` (~613) /
  `onWindowTextChanged` (~670, typing), pointMax в `movePoint`/`publishPointTo`
  (~1633/1666), `applyMxEdit` (~1421).
- `core/editor/.../EditorBuffer.kt` — `replaceWindowEdit`/`windowText` (~258);
  `EditorWindow` (startLine/endExclusive) — общий с S-029, НЕ менять.
- `app/.../editor/EditorScreen.kt` — вывод среза `text` (~1214),
  `fieldOrigin`/offset-маппинг, клампинг выборки.

**Ограничения:** байтовая сохранность вне правок (ADR-0020 §3); T-334 (ходьба
C-n/C-p по сужению, пустые строки) и T-335 (M->+C-y на границе, D-1/D-2) не
регрессируют; оконный режим S-029 не затронут; перф среза O(поддерева), не
substring всего документа (T-156); без новых зависимостей; Emacs-канон
BEGV/EGV (после widen слитый текст виден — буфер не «чинить» разделителем).

**Критерии выбора:** корректность (EGV = конец вставки, следующая задача за
ним); регресс-безопасность (T-334/T-335/S-029); поддерживаемость (маркер
сквозь правки, единый choke-point если возможен); минимальность модельного
изменения; проверяемость (репродьюсер + мутации).

**Варианты для оценки:**
- A: `endByteOffset`-override на `EditorNarrowingState` + маркер-поддержание
  в путях правок (фокусно, но поддержание в 3 путях — риск).
- B: байтовый конец сужения как первичная модель (line range производный) —
  чище семантика, шире refactor.
- C: альтернативы (напр. не растить сужение на merge / разделять слитую строку)
  — оценить и отклонить с обоснованием, если меняют буфер/неверны.
**Выход:** рекомендация + риски + компромиссы → в ADR/амандмент S-017 (автор
ADR — primary), затем реализация по контракту.

## Амандменты контракта по ревью R-REVIEW-IND (круг 2, 2026-12-10)

Ревью коммита `3570e28`: 0 blocker / 6 major / 2 minor
([отчёт](../reviews/T-373-narrowed-yank-boundary-review.md)). Фикс-круг
закрывает D1–D6; D7 отложен с обоснованием; D8 закрыт репродьюсерами.

- **D1 (канонизация E′==B):** partial-режим — пустое окно `(start, start)`
  (Emacs BEGV==EGV; `EditorWindow` допускает пустой диапазон), хвост не
  раскрывается. Null-режим сохраняет прежнюю конвенцию ≥1 строки.
- **D2 (query-replace):** `replaceCorpus` клипается до EGV (паритет
  view-корпуса поиска); входы `applyReplacement` клампятся к `[B,E]` в
  partial (defense in depth, контракт п.1).
- **D3 (org-table):** выравнивание, затрагивающее слитую строку, — отказ
  (noop-журнал, `false`): padding перезаписал бы скрытый хвост (FR-5).
  Таблицы строго до слитой строки выравниваются; маркер сдвигается
  байтовой дельтой (число строк не меняется). Решение primary по
  рекомендации ревью §4.3 (канон: выравнивание не пересекает границу
  доступной области).
- **D4 (mc-удаления):** диапазоны `C-d`/DEL/IME-backspace клампятся к
  `[B,E]` в partial-режиме — `C-d` на E и DEL на B инертны (Emacs
  end/beginning-of-buffer). Core: аддитивные `pointMin`/`pointMax` в
  `MultiCursorState.deleteBackward/deleteForward` (дефолты = прежнее
  поведение) + защитный coerce против инверсии диапазона. Аналог в
  null-режиме на построчном point-max — пре-existing дефект класса
  S-064, НЕ меняется этим фиксом (нулевое изменение null-режима);
  observation для отдельной задачи по запросу владельца.
- **D5 (headline на слитой строке):** предпосылка «merged не начинается
  с `*`» ЛОЖНА (yank заголовка без `\n` — штатный жест). Амандмент:
  no-span правки слитой строки с delta строк == 0 (keyword/planning
  внутри строки) меняют видимый префикс ДО E → сдвиг E байтовой дельтой;
  вставка/удаление строк вокруг слитой строки — контент после E, не
  сдвигают.
- **D6 (mc-замена региона до E):** создание partial расширено с чистой
  вставки на замену, кончающуюся на E, без завершающего `\n` (FR-4 amend
  T-335 N-1: `C-y` с регионом до point-max, `M-y`); `shiftMcBoundaries`
  растит окно до слитой строки для такой замены (иначе своя правка
  невидима — класс D-1/N-1).
- **D7 (stale-маркер, minor) — ОТЛОЖЕН:** гонка uncapped-ветки
  `onWindowTextChanged` (write из текущего маркера, текст из клипа поля,
  возможно устаревшего при IME-composing) — пре-existing класс гонки
  T-162, маркер добавляет измерение; последствие ограничено доступной
  областью (хвост за E сохраняется). Фикс требует распространения
  T-162-инварианта на маркер (field-tracked endOffset) — отдельная
  задача по запросу владельца (рекомендация ревью §4.5 допускает).
- **D8 (покрытие):** +11 JVM-репродьюсеров (D1×2 incl. single-line, D2,
  D3×2, D4×2, D5, D6, EOF без финального `\n`, CRLF-вставка) + 3 core
  bounds-теста; red до фикса (9 падений D1–D6) → green после.

## Амандменты контракта по ревью круг 2 (круг 3, 2026-12-10)

Ревью круга 2 (коммит `b7dd42b`): 0 blocker / 1 major (N1) / 4 minor
(N2–N5); D2/D6 закрыты полностью, D1/D3/D4/D5 — в своих сценариях.
Круг 3 закрывает N1 (major, до закрытия T-373) + N4/N5 (однострочные);
N2/N3 отложены по решению владельца (контривед-граничные, локальны).

- **N1 (набор после delete-all):** пустое окно `(start,start)` —
  набор есть вставка НА границе E: typing-пути (whole-file и оконный)
  канонизируют маркер `E′ = B + lenLF(text)` (без `\n` — partial, хвост
  скрыт; с `\n` — построчный конец). Амандмент D1: пустое окно не
  сваливается в null-режим typing-путей.
- **N4 (IME delete-forward):** `mcImeEdit.DeleteForward` (fan-out и
  fallback) + fallback `DeleteBackward` клампятся к `[B,E]` в partial
  (defense in depth публичного API; UI-путь клипнуто полем не генерирует
  out-of-range diff).
- **N5 (undo/redo пустого окна):** `looksLikeFocusHeadline` для пустого
  окна — true (проверять нечего; строка за окном — скрытый хвост, не
  фокус); снапшот пустого сужения восстанавливается без ложного
  «фокус потерян» → widen.
- **N2 (table-строки ПОСЛЕ слитой) — ОТЛОЖЕН:** контривед (точный
  padding yank уже выровненной слитой строки + табличные строки за
  EGV); локален, требует расширения refusal на строки после слитой —
  отдельная задача по запросу владельца.
- **N3 (правка ПОСЛЕ E при коротком yank) — ОТЛОЖЕН:** контривед
  (yank `"*"` + org-todo правит хвост за E); no-span правило не
  различает позицию внутри слитой строки — требует точного span
  headline-команд (отдельная задача по запросу владельца).

**Тесты круга 3:** +3 JVM-репродьюсера (N1 набор одно/многострочный,
N4 IME delete-forward на EGV, N5 undo/redo пустого окна) — red до
фикса → green.

**Проверки (круг 3):**

| Проверка | Результат |
|---|---|
| Репродьюсеры N1/N4/N5 до фикса | 3 red → green после |
| JVM точечный (27 + MarkTest + core:editor) | SUCCESS |
| JVM полный (`:app` + core editor/emacs/keys/parser) | SUCCESS |
| Instrumented регресс (13 классов incl. перф) | 129/129, 0 fail |
| check.sh | SUCCESS (cargo 23/0, JVM test/lint/assembleDebug) |
| Maestro 00,50,97,90 | PASS 4/4; check-90 FAIL=0 (PSS 210 МБ) |

## Амандменты контракта по ревью круг 3 (круг 4, 2026-12-10)

Ревью круга 3 (коммит `e139435`): 0 blocker / 1 major (K1) / 1 minor (K2);
N4/N5 закрыты, N1 — частично (оконный многострочный batch). Круг 4
закрывает K1/K2.

- **K1 (оконный batch-набор в пустое окно):** пустота outer фиксируется
  ДО `keepNarrowingCoveringWindow` (`outerWasEmpty` по СТАРОМУ окну —
  паритет whole-file N1); рост outer при многострочном batch не маскирует
  пустоту, N1-канонизация срабатывает.
- **K2 (fallback за EGV):** кламп `[B,E]` перенесён в `mcFallbackEdit` —
  покрывает ВСЕ fallback-пути (DeleteBackward/DeleteForward/Insert/Replace
  IME, overlap-фолбэки), паритет `replaceRange`; верх диапазона тоже
  клампится (асимметрия N4 устранена).
- **Тесты круга 4:** +3 JVM (K1 оконный batch, N1 оконный однострочный +
  `\n`, K2 fallback за EGV) — K1/K2 red до фикса → green; оконный
  однострочный/`\n` конструктивно зелёные (закреплены).

**Проверки (круг 4):**

| Проверка | Результат |
|---|---|
| Репродьюсеры K1/K2 до фикса | 2 red → green после |
| JVM точечный (30 + MarkTest + core:editor) | SUCCESS |
| JVM полный (`:app` + core editor/emacs/keys/parser) | SUCCESS |
| Instrumented регресс (13 классов incl. перф) | 129/129, 0 fail |
| check.sh | SUCCESS (cargo 23/0, JVM test/lint/assembleDebug) |
| Maestro 00,50,97,90 | PASS 4/4; check-90 FAIL=0 (PSS 210 МБ) |

## Отчёт о реализации (круг 1, 2026-12-10)

Реализован контракт A-гибрида (R-ARCH) полностью:

- **Модель:** `EditorNarrowingState.endOffset: Int?` (абсолютный LF-offset,
  KDoc инварианта); null-режим байт-в-байт прежний.
- **VM:** хелперы `narrowingEnd`/`canonicalizeNarrowingEnd`/
  `shiftMarkerForEdit`/`lfText` + `MxEditSpan`; `applyMxEdit` — опциональный
  точный span + маркер после построчного сдвига; `replaceRange`/
  `mxInsertText`/`applyReplacement` — span + клампинг partial-входов к [B,E];
  `onTextChanged`/`onWindowTextChanged` — partial-ветки через `replaceRanges`
  (хвост вне write-диапазона); mc — байтовый fold `shiftNarrowingEndForMc`;
  `pointMax = EGV` в movePoint/movePointTo/mcBounds; `WindowSnapshot.
  narrowingEndOffset` + валидация в applyRestoredWindow/revalidateWindow.
- **View:** клип `text`/`findCorpus` до EGV, ключи remember включают
  endOffset; выборка/курсор клампятся существующими coerce-путями.
- **Субфиксы (зафиксированы в контракте):** LF-длина вместо `text.length`
  (координатная консистентность, латентный CRLF-баг R-ARCH §4.6);
  `mxInsertText` передаёт editedEndLineExclusive (паритет T-335 D-1/D-2);
  `shiftMcBoundaries` растит окно на delta==0 граничной вставке (паритет
  D-1 для mc — иначе вставка на EGV невидима в оконном режиме).
- **EmacsMotion/EditorWindow не менялись** (кламп конструктивно корректен).

**Тесты:** `EditorNarrowedYankTest` 7 instrumented (репродьюсер + `\n`-yank,
typing→widen, M-y, undo, кламп C-e/C-n/C-f, оконный >150 KiB);
`EditorViewModelNarrowingEndTest` 13 JVM (маркер: typing/backspace/
канонизация/M-y/undo-redo/widen/движения/mxInsertText/mc/CRLF/оконный);
амандмент 2 JVM-кейсов D-1 (AC-2: вставка видна, следующая задача скрыта;
буфер/undo-ассерты прежние) + D-2 assertNull; `EditorScreenStateTest` +1
синтетический (смена endOffset при том же буфере — проверяемость m4).
Страж полноты: EXPECTED_TOTAL 486 → **527** (T-367 +17, dogfood-фиксы +15,
T-373 +8; сверка по raw @Test).

**Проверки (круг 1):**

| Проверка | Результат |
|---|---|
| JVM точечный (NarrowingEndTest + MarkTest) | 42/42 |
| JVM полный (`:app` + core editor/emacs/keys/parser) | SUCCESS |
| Instrumented регресс (13 классов: editor-пакет + SharedKillRingFlowTest, incl. перф) | 128/128, 0 fail |
| Instrumented контроль (репродьюсер 7 + синтетический 1) | 8/8 |
| Мутации m1 (маркер applyMxEdit off) | red: репродьюсер «Task B found 1» → green |
| Мутации m2 (partial-write через replaceWindowEdit) | red: 5 typing-кейсов (потеря хвоста) → green |
| Мутации m3 (снапшот без endOffset) | red: undo/redo-кейс → green |
| Мутации m4 (remember-ключ без endOffset) | red: синтетический stale-срез → green |
| Мутации m6 (маркер оконного typing off) | red: windowed-кейс → green |
| Maestro 00,50,97,90 | PASS 4/4; check-90 FAIL=0 (PSS 211 МБ) |
| check.sh | SUCCESS (cargo 23/0, JVM test/lint/assembleDebug) |

Мутационный контроль m4: продуктовые пути меняют буфер синхронно с
маркером, поэтому ключ remember — защитная гигиена; проверяемость
обеспечена синтетическим экран-кейсом (смена маркера при том же буфере).

**AC:** AC-1 ✓ (репродьюсер green), AC-2 ✓ (регресс green; 2 D-1-ожидания
амандированы с обоснованием — закрепляли дефект), AC-3 ✓ (Maestro 4/4),
AC-4 ✓ (m1 red→green + m2/m3/m4/m6).

**Коммит фикса:** `3570e28`. **Деплой:** [реестр](../history/deployments.md)
(sha `49990c66…`, сборка после коммита, метка GIT_COMMIT чистая).
**Ревью R-REVIEW-IND:** запущено на коммит `3570e28` (отчёт —
docs/reviews/T-373-narrowed-yank-boundary-review.md). **Dogfood:** чек-лист
выше (4 пункта), ожидает подтверждения владельца.

## Отчёт о фикс-круге (круг 2, 2026-12-10, по ревью R-REVIEW-IND)

Ревью круга 1: 0 blocker / 6 major / 2 minor. Закрыты D1–D6 (амандменты
контракта выше), D7 отложен (пре-existing класс гонки T-162, отдельная
задача по запросу владельца), D8 закрыт репродьюсерами.

**Изменения:** `canonicalizeNarrowingEnd` (пустое окно при E′==B в
partial); `replaceCorpus` (клип до EGV) + `applyReplacement` (кламп
[B,E]); `applyTableAction` (отказ на слитой строке + сдвиг маркера
байтовой дельтой); `MultiCursorState.deleteForward/deleteBackward`
(аддитивные pointMax/pointMin + защитный coerce) + `mcDeleteForward`/
`mcDeleteBackward`/`mcImeEdit` (кламп partial-границами);
`shiftNarrowingEndForMxEdit` (D5: внутристрочные правки слитой строки
сдвигают E); `shiftNarrowingEndForMc` + `shiftMcBoundaries` (D6: замена
региона до E без `\n` создаёт partial, окно растёт до слитой строки).

**Тесты:** +11 JVM (`EditorViewModelNarrowingEndTest` 13→24): D1×2
(incl. single-line), D2 (+положительный контроль), D3×2 (отказ на слитой
табличной строке / сдвиг маркера до границы), D4×2 (C-d на E, DEL на B),
D5, D6, EOF без финального `\n`, CRLF-вставка; +3 core
(`MultiCursorStateTest`: кламп/инертность границ).

**Проверки (круг 2):**

| Проверка | Результат |
|---|---|
| Репродьюсеры D1–D6 до фикса | 9 red (подтверждение дефектов) |
| JVM точечный после фикса (24 + MarkTest + core:editor) | SUCCESS |
| JVM полный (`:app` + core editor/emacs/keys/parser) | SUCCESS |
| Instrumented регресс (13 классов incl. перф + синтетический m4) | 129/129, 0 fail |
| check.sh | SUCCESS (cargo 23/0, JVM test/lint/assembleDebug) |
| Maestro 00,50,97,90 | PASS 4/4 (00 — environmental-ретрай изолированно, п.34: SAF-пикер не показал demo.org; путь фиксом не затронут); check-90 FAIL=0 (PSS 204 МБ) |

EXPECTED_TOTAL без изменений (527 — новые тесты JVM/core).

**Коммит фикс-круга:** `b7dd42b`. **Деплой:** [реестр](../history/deployments.md)
(`2a2d542`, код `3570e28`+`b7dd42b`, sha `a431e6e6…`, метка чистая).
**Повторное ревью R-REVIEW-IND:** запущено на коммит `b7dd42b` (круг 2
отчёта). **Dogfood:** чек-лист выше (4 пункта), ожидает владельца.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по дефекту владельца (вставка в конце суженной задачи показывает следующую); гипотеза — построчное сужение + слияние на point-max |
| 2026-12-10 | Root-cause подтверждён репродьюсером (red, в рабочем дереве): merge без `\n` на point-max, shiftNarrowingForMxEdit растит сужение на целую слитую строку. Дизайн фикса — байтовая граница EGV (M/L, R-ARCH). Реализация — следующая сессия |
| 2026-12-10 | R-ARCH выполнен (A-гибрид: endOffset LF-маркер, два режима, partial-write через replaceRanges); чек-лист дочитывания закрыт; контракт реализации зафиксирован; AC-2 амандирован (2 JVM-кейса D-1 закрепляли дефект); red подтверждён на эмуляторе |
| 2026-12-10 | Фикс реализован (`3570e28`): маркер EGV сквозь все пути правок, partial-write replaceRanges, клип view/findCorpus, снапшоты, mc/D-1 паритет; +20 тестов (7 instrumented + 13 JVM), амандмент 2 D-1; проверки: JVM полные, 128/128 + 8/8 instrumented, мутации m1–m4/m6 red→green, Maestro 4/4 + check-90, check.sh SUCCESS; деплой (реестр, sha 49990c66…); ревью R-REVIEW-IND запущено; dogfood ожидается |
| 2026-12-10 | Ревью круга 1 (0/6/2): фикс-круг D1–D6 (`b7dd42b`) — пустое окно E'==B, query-replace клип/кламп, table-отказ+сдвиг, mc-границы (core pointMin/pointMax), D5/D6 амандменты; D7 отложен; +11 JVM +3 core; 129/129, Maestro 4/4 (00 environmental-ретрай п.34); деплой 2a2d542 (sha a431e6e6…) |
| 2026-12-10 | Ревью круга 2 (0/1/4): фикс-круг N1/N4/N5 (`e139435`) — typing в пустое окно (whole-file+оконный), IME-границы, looksLikeFocusHeadline(empty); N2/N3 отложены (контривед); +3 JVM; 129/129, Maestro 4/4 |
| 2026-12-10 | Ревью круга 3 (0/1/1): фикс-круг K1/K2 (`8ace96d`) — outerWasEmpty до keepNarrowing (оконный batch), кламп всех fallback в mcFallbackEdit; +3 JVM; 129/129, Maestro 4/4, check.sh SUCCESS; деплой b2aad8a (sha 13fe596b…); ревью круга 4 запущено; dogfood ожидается |
| 2026-12-10 | Ревью круга 4: **PASS 0/0/0** — K1/K2 закрыты, новых находок нет, препятствий к закрытию T-373 со стороны ревью нет; задача ожидает dogfood владельца (4 пункта) |
| 2026-12-10 | **Закрыт:** dogfood подтверждён владельцем («принимаю»); статус done, архив M85 (дефект dogfood пост-закрытия); отложенные D7/N2/N3 — в хвостах M85 |