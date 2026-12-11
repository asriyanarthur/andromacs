# T-376: Оконный редактор — chunked-scroll + рецентр окна после widen

- **ID:** T-376
- **Статус:** `done` — 2026-12-11: владелец исправил п.1 dogfood до семантики
  Emacs (сужение сохраняется) и подтвердил остальные пункты; круг 2 завершён,
  финальное независимое ревью PASS (0/0/0), гейты зелёные
- **Milestone:** вне milestone (старт — по слову владельца, после dogfood M86)
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md)
  (отложенный «chunked-scroll polish», § «Ограничения»); widen —
  S-017 FR-7 («Показать весь файл»)
- **Обоснование выбора движка:** `не применимо` — UI-скролл и оконная логика
  редактора, не Org-фича (R-ENGINE).

## Контекст

Синдром владельца 2026-12-11 (сборка `857a735`): «прокрутка упирается в
невидимую преграду после сужения и обратного расширения». Разбор диагностики
2026-12-11 (04:33–04:49): сужение в outline (строка 1510) → occur → прыжок на
строку 3309 (точка вне окна сужения) → widen в 04:45:23 — окно пересобрано
вокруг старого вьюпорта (`perf.editor.window start=1330, lines=400`, каретка
3309 — вне окна) → ~9 с листания без единого сдвига окна → isearch сдвинул
окно за кареткой (`start 0→919→3109`). Краша нет (crash-лог — только старые
truncate-lines падения 07–08.12, фикс `de877ff`).

Причина — задокументированное ограничение оконного редактора: **чистый скролл
упирается в границу окна** (docs/11 § «Оконный редактор», «Оговорки»;
S-029 § «Ограничения» — «chunked-scroll polish, контур M37+»). Scroll-driven
сдвиг окна отключён на гейте T-161 из-за ратчета (отчёт T-162: петля
`snapshotFlow{scrollState}` ↔ counter-scroll ↔ bring-into-view; окно скакало
0↔EOF, 2196 `perf.editor.window`; точка рассинхрона — строка считалась из
отстающей проекции `rememberUpdatedState(fieldValueWindow)`). Окно следует
только за кареткой (`reportSelection` → `onSelectionChanged` →
`ensureVisible`), `onWindowScrolledToLine` (VM) — мёртвый путь. Плюс:
`showWholeFile()` пересобирает окно вокруг старой позиции вьюпорта, не каретки.

## Описание работы

1. **Chunked-scroll (AC-1):** восстановить scroll→window отчёт в оконном
   режиме без петли T-162:
   - `EditorViewModel.onWindowScrolledToLine` (уже есть, `EditorViewModel.kt:3291`)
     снова вызывается экраном при выходе вьюпорта за окно (с margin);
   - абсолютная строка вьюпорта считается из окна, которому фактически
     принадлежит текущий текст поля (актуальное состояние, не отстающая
     проекция — урок T-162 п.3);
   - во время синхронизации после сдвига (перепись `fieldValue` +
     counter-scroll коррекция) коллектор НЕ эмитит (guard-флаг/пропуск кадров
     до завершения переписи);
   - counter-scroll после сдвига держит визуальную позицию с учётом
     переменной высоты строк (переносы), не средним `lineHeight`;
   - сдвиг только при реальном выходе вьюпорта за окно+margin, чанками
     (`EditWindowPolicy.chunkLines`), один сдвиг на скролл-событие.
2. **Рецентр после widen (AC-2):** `showWholeFile()`
   (`EditorViewModel.kt:3306`) после `setOuterBounds(null)` делает
   `ensureVisible` строки текущей каретки — окно после widen всегда содержит
   точку (сейчас пересборка идёт вокруг прежнего `visibleStartLine`).
3. **Сужение и навигация (AC-3, ред. владельца 2026-12-11):** occur/find/
   isearch работают только в доступной части сужённого буфера; прыжок НЕ
   снимает сужение. Устаревшая/внешняя цель за его пределами клампится к
   ближайшей доступной строке, чтобы точка не оставалась невидимой вне окна.
   Auto-widen круга 1 (`widenForJumpOutsideNarrowing`, журнал `trigger=jump`)
   удалить: владелец подтвердил семантику Emacs — «после сужения все функции
   работают внутри него». Редакторский occur тоже получает `startIndex`/
   `endIndex` активного сужения (раньше диапазон задавался только в outline).
   AC-2 закрывает рецентр при явном widen независимо от этого правила.
4. Docs при закрытии: снять «chunked-scroll polish отложен» в S-029
   § «Ограничения» и docs/11 «Оговорки»; строку «контур M37+» в
   history/milestones/README.md заменить ссылкой на эту задачу.

## Acceptance criteria

- AC-1: В оконном режиме (файл > 150 КиБ) чистое листание (свайп, `C-v`/`M-v`,
  page-скролл) сдвигает окно чанками до любого места файла, «преграды» нет;
  навигация кареткой работает как прежде; **ратчета нет**: за непрерывное
  листание число `perf.editor.window`-событий ограничено (≤ ⌈строк/чанк⌉ +
  запас), набор текста после листания идёт в каретку, сохранение побайтово
  (паттерн T-162).
- AC-2: После «Показать весь файл» окно содержит каретку: если точка была вне
  окна сужения (прыжок из occur), окно центрируется на ней.
- AC-3 (ред. владельца 2026-12-11): occur в outline и редакторе ищет только
  внутри активного сужения; find/isearch сохраняют тот же корпус. Прыжок внутри
  сужения и устаревший прыжок за его пределы НЕ снимают сужение; внешняя цель
  клампится к ближайшей доступной строке; у пустого сужения — к единственной
  границе (на EOF это `lineCount`/конец текста). Partial-EGV клипует последнюю
  строку occur и её rescan; occur-edit правит только видимый префикс, скрытый
  suffix сохраняется и участвует в content-guard. Multiple-cursors не снимаются.
  Журнала `ui.editor.narrow_widen` с `trigger=jump` нет. Покрыто JVM-тестами
  обоих режимов/load-path/core/apply/rescan и instrumented editor→occur.

## Definition of done

- AC выполнены; тесты зелёные; `check.sh` SUCCESS; дерево чистое.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (заметное
  изменение UX), S-029, docs/11, history/milestones/README.md.
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY, раздел «Dogfood»).
- Независимое ревью (R-REVIEW-IND) — скролл/окно: самый рискованный участок
  оконного редактора (прецедент T-162), ревью обязательно.
- В истории task-файла — число кругов и модель каждого («Круги: N; …»,
  R-MODEL); коммиты Conventional.

## Dogfood-чек-лист

1. Сужение в outline → occur: текст вне сужения НЕ находится (корректно, как
   в Emacs); прыжок по найденному матчу остаётся в сужении. Листание внутри
   сужения — без «стены» (AC-1/AC-3). После явного «Сужено» → widen листание
   до конца файла — до последней строки (AC-1/AC-2).
2. Сужение → прыжок на строку внутри сужения → тап «Сужено» (widen) — окно
   содержит каретку (AC-2); листание свайпом вниз до EOF и вверх до первой
   строки — без «преграды», визуальная позиция не «прыгает» (AC-1).
3. `C-v`/`M-v` в оконном режиме листают страницами через границы окна;
   движения кареткой (C-n/C-p, isearch) — как прежде, без регрессий (AC-1).
4. Набор текста сразу после листания идёт в видимую каретку поля (если окно
   ушло от каретки — курсор клампится к краю окна, он видим, ввод совпадает
   с ним); сохранение побайтово, история версий без мусора (AC-1).
5. Файлы < 150 КиБ — whole-file путь без изменений (AC-1).
6. «Настройки → Диагностика»: `perf.editor.window` — сдвиги чанками, счётчик
   разумный (≈ строк/200 за проход файла), нет серий по сотни событий от
   одного свайпа (AC-1).

## Необходимые тесты

- JVM `EditWindowControllerTest`: последовательность скроллов → сдвиги
  чанками, кламп к документу, ограниченное число сдвигов.
- JVM VM-тесты: `onWindowScrolledToLine` (последовательность строк → сдвиги,
  ≤ bound); `showWholeFile` с точкой вне окна → окно содержит строку каретки
  (синтетический кейс).
- Instrumented `EditorScreenTest` (оконный режим): скролл поля → сдвиг окна
  (счётчик сдвигов ≤ bound — канарейка ратчета), набор после скролла —
  каретка/байты, C-v/M-v через границу окна.
- Instrumented `OccurScreenTest`: editor→occur при narrowing не возвращает
  внешние совпадения; абсолютные номера/scan-range верны, прыжок сохраняет
  сужение и session focus; partial-EGV не возвращает скрытый suffix.
- JVM boundary: пустое сужение на EOF (whole-file/windowed) публикует доступную
  границу; внешний прыжок сохраняет mc (мутация `mcExit()` → RED).
- Core `OccurScanTest`/`OccurEditApplyPlanTest` + VM apply/rescan: partial-EGV
  клип, полный source-guard, скрытый suffix побайтово, сдвиг scanEndOffset после
  apply, текущий EGV при post-refusal rescan, переход пустого prefix в line-mode
  и freshness по sourceText (неизменный partial fresh, hidden-tail edit stale).
- Мутационный контроль (R-DISCIPLINE): отключение коллектора → AC-1 red;
  удаление рецентра → AC-2 red; **red-лог обязателен** (урок T-369: `false &&`
  ломает smart cast — мутировать write/условие, не guard).

## Риски

- Ратчет T-162 (петля скролл↔окно) → guard от ре-эмиссии во время
  синхронизации + страж числа сдвигов; instrumented «листание до EOF» —
  канарейка.
- Counter-scroll при переменной высоте строк → коррекция по фактической
  высоте сдвинутого диапазона, не средний `lineHeight`.
- Регресс composing-guard (инвариант T-162 «пара (window, text)») → не менять
  контракт `submitText`/`reportSelection`; сдвиг окна — только через
  `ensureVisible`/`publishWindow`.

## Зависимости

- От: dogfood M86 (T-369) — старт после «принимаю» владельца; инварианты
  T-162 (не нарушать). На: — (кандидат в следующий milestone).

## Оценка сложности

M (1–2 дня; скролл-петля — самый рискованный участок оконного редактора).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
  (scroll/counter-scroll; editor→occur line-range + EGV),
  `EditorViewModel.kt` (window/recentring, accessible jump, partial apply).
- `feature/occur/OccurLauncher.kt`, `OccurViewModel.kt`, `OccurEditApplier.kt`,
  `feature/buffer/BufferRegistry.kt` (partial-EGV scan/rescan/apply metadata).
- `core/parser/.../OccurScan.kt`, `core/editor/.../OccurEditState.kt`;
  `core/editor/.../EditWindowController.kt` НЕ менялся.
- Тесты JVM/instrumented; docs (S-029, S-041, 11, milestones/README).

## Отчёт о реализации (круги 1–2, 2026-12-11)

**Круги: 2; круг 1 — primary qwen4-max (alibaba-token-plan); круг 2 —
primary k3.1-pro (kimi-code-plan-global), причина «спека»: решение владельца
отменило auto-widen и подтвердило Emacs-семантику сужения.**

### AC-1 — chunked-scroll без ратчета T-162

`EditorScreen.kt`:
- Коллектор `snapshotFlow` восстановлен: сэмпл атомарно читает (scroll,
  `fieldValueWindow`, текст, layout, epoch) в ОДНОМ снапшоте — пара не может
  рассинхронизироваться (урок T-162: новый scroll + старая проекция окна).
- Guard'ы: эпоха (`scrollReportEpoch++` после каждого применённого синка —
  устаревшие в очереди сэмплы отбрасываются); «покой» (`scrollRestPx` — сэмпл
  на месте не скролл: свежее окно открывается на scroll 0 = верх окна, без
  guard'а окно уезжало от целевой строки прыжка/открытия); composing /
  `pendingWindowSync` / `pendingScrollAnchor` / окно ≠ проп VM.
- **Single-flight ack** (`scrollAwaitingAck` + `lastReportedWindow`): после
  репорта коллектор молчит, пока синк не применит сдвиг ИЛИ SideEffect не
  увидит проп == окну репорта (VM no-op). Без него быстрый fling выдаёт
  несколько репортов до одной рекомпозиции — VM уводит окно на несколько
  чанков вперёд экрана (урок живой телеметрии 2026-12-11). Ack-релиз —
  SideEffect (не LaunchedEffect): consecutive reports коалесцируют
  true→false→true в одну рекомпозицию с неизменными ключами; keyed-эффект
  не перезапустился бы. Дедуп (строка, старт окна) сбрасывается только при
  смене режима, не при рестарте коллектора (иначе no-op репорты зацикливаются).
- **Все программные скроллы — delta-команды в один потребитель**
  (`Channel<ScrollDelta>` + `LaunchedEffect(windowed)`-исполнитель,
  `NonCancellable` + `stopScroll` на команду). Keyed-эффекты отменяются и
  перезапускаются на каждом чанке: suspend-скролл внутри них либо встаёт в
  очередь за fling-mutex и применяется со stale-целью ПОСЛЕ fling, либо
  отменённый инстанс не дописывает маркеры (`lastWindowStartLine`) — следующий
  синк считает delta через несколько чанков и клампится в 0 (вьюпорт-янк,
  обратный ратчет). Синк-тела синхронны (маркеры всегда свежие), исполнитель
  сериализует скроллы; delta-команды композируются при параллельных сдвигах.
- Counter-scroll scroll-сдвинутых окон — ТОЧНЫЙ: вниз — реальная пиксельная
  высота отброшенного префикса по СТАРОМУ layout (переносы учтены, не средний
  `lineHeight`); вверх — оценка + якорная delta-коррекция по новому layout
  (сохраняет пользовательский скролл между сдвигом и layout). Cursor-driven
  сдвиги — прежний путь (counter-scroll + bring-into-view), якорь не ставится
  (`scrollDrivenShift = pending && windowShifted && !requestIsNew`).
- **Caret-into-view** (m-3 ревью): после пользовательской правки (`submitText`)
  или внешнего selection-request минимальный скролл к каретке, если она вне
  вьюпорта (Compose bring-into-view ненадёжен при переписи окна); чистый
  scroll-сдвиг флаг не ставит — каретка может законно остаться вне экрана.
- Абсолютная строка вьюпорта: визуальная строка на пикселе скролла (бинарный
  поиск по layout) → логическая строка (кэш стартов строк по идентичности
  текста, бинарный поиск) → `window.startLine + local`.
- VM `onWindowScrolledToLine` не менялся: сдвиг решает контроллер (margin +
  chunk), `publishWindow` дедуплицирует.
- **m-2 (наблюдение, не дефект):** `stopScroll` гасит инерцию fling на каждой
  границе чанка — листание работает без «преграды», но импульс fling теряется
  каждые ~200 строк; короткие свайпы продвигают ~30 строк. Проверить на
  устройстве владельца (dogfood п.2/3); при жалобах — отдельная задача
  (prefetch окна по направлению fling без counter-scroll).
- **Dogfood-расследование C-v («прыгает и обратно возвращается»):** лог
  владельца показал, что нажатия шли в OUTLINE (`ui.outline.key
  source=ime`) — дефект доводки страницы списка, вынесен в
  [T-377](T-377-outline-page-snap-return.md). Попутно в редакторе точный
  counter-scroll по старому layout распространён на cursor-driven сдвиги
  (средний `lineHeight` на обёрнутых строках уводил вьюпорт слишком глубоко,
  caret-into-view тянул назад); репродьюсер
  `cv_pageDown_noRevertAfterSettle` (30 нажатий, transient-замер скролла).

### AC-2 — рецентр после widen

`showWholeFile()`: после `setOuterBounds(null)` — `ensureVisible` строки
каретки (`maxOf(selectionStart, selectionEnd)`) + `publishSelection` (паттерн
`applyRestoredEditWindow`/`jumpToLine`). Whole-file путь и focusLost-кейс не
затронуты (контроллера нет — прежний код).

### AC-3 — итог круга 2: сужение сохраняется (решение владельца)

Dogfood круга 1 опроверг исходную посылку auto-widen: occur из сужённого
outline не находит текст вне сужения — и не должен; в Emacs после сужения все
функции работают внутри него. Владелец подтвердил остальные пункты чек-листа.

Auto-widen (`widenForJumpOutsideNarrowing`, `trigger=jump`) удалён. `applyJump`
и load-path `initWindow` используют `accessibleJumpLine`: нормальная цель не
меняется, устаревшая/внешняя клампится к ближайшей доступной строке; session
focus, mc-режим, буфер и журнал widen не трогаются. Editor→occur теперь тоже
передаёт диапазон активного сужения в `OccurSource` (outline уже это делал);
абсолютные номера строк и scan-range occur-edit сохраняются. Find/isearch уже
использовали narrowed-срез и не менялись.

Дельта-ревью нашло partial-EGV пробел: одного line-range мало для скрытого
suffix последней строки. Фикс: `OccurScan.accessibleEndOffset` клипует видимый
`OccurMatch.text`; полный `sourceText` сохраняется для строгого guard и apply
только видимого prefix. Live post-refusal rescan читает ТЕКУЩИЕ bounds/EGV;
file fallback — `OccurSnapshot.scanEndOffset` исходного скана. После apply
buffer сохраняет согласованную текущую пару line-range/EGV (включая переход
пустого prefix в line-mode), file сдвигает EGV по сумме delta. Freshness dirty
partial сравнивает полный `sourceText`. Пустое сужение на EOF публикует boundary `lineCount`/
document.length; mc сохраняется тестом + мутацией `mcExit()` → RED. Покрыто 8
AC-3 JVM-кейсами VM (13 всего в классе), core scan/apply/rescan, VM apply/
post-refusal rescan и 2 instrumented editor→occur сценариями (line/partial).

Интерпретация AC-1 «набор в каретку»: каретка поля — видимый курсор; если
окно ушло от каретки листанием, курсор клампится к краю окна (существующий
контракт `localSelection`, T-162), ввод совпадает с видимым курсором,
документ побайтово корректен. Emacs-паритет «набор в невидимый point с
рецентром» — отдельная UX-фича вне контракта (запрет: не менять контракт
submitText/reportSelection).

### Тесты и мутационный контроль

- JVM: `EditorViewModelWindowScrollTest` — 13 (чанковые счётчики ≤ bound,
  байт-в-байт набор после scroll-сдвигов, AC-2 ×2, AC-3 ×8);
  `EditWindowControllerTest` +2 (проход до EOF/обратно чанками, bound).
- Instrumented: `EditorWindowedScrollTest` — 6 (свайп+ScrollBy до EOF,
  канарейка ратчета ≤50 сдвигов/8000 строк, набор в каретку + видимость
  каретки; вверх от EOF; сохранение визуальной позиции при сдвиге; C-v через
  границу без мёртвых; fling-монотонность без обратного ратчета;
  scroll→тап→набор в тапнутую каретку).
- Регресс зоны: editor 13 классов + OccurScreenTest — 205/205 на эмуляторе.
- Визуально: scratch-флоу zz (удалён после прогона): 25 свайпов вниз →
  снимок глубины (Section 15), scrollUntilVisible вверх до заголовка → PASS;
  снимки light/dark редактора — `build/visual-sanity/20261211-094201/`.
- Мутационный контроль (red-логи `build/mutation-t376/`): M1 — вызов
  коллектора убран → «окно доехало до EOF» RED (стена); M2 — `ensureVisible`
  в `showWholeFile` убран → AC-2 тест RED. Restore в trap EXIT, green после
  восстановления подтверждён.

### Уроки круга (внесены в testing-flaky п.40/41)

- **a11y-текст поля усечён (~17k символов):** text-матчеры Maestro НЕ видят
  глубокое содержимое окна (Section 200 на ~20k символов) — scrollUntilVisible
  по глубокой строке не матчит никогда; глубина доказывается снимком +
  instrumented-ассертами, не текстом.
- **Свайпы по редактору при открытом IME попадают в клавиатуру** (вход из
  outline поднимает IME, наблюдение D-1): жесты листания — только в области
  поля (или force-stop Gboard перед прогоном); иначе «скролл» = набор/выделение.
- **Keyed LaunchedEffect + suspend-скролл = потерянные обновления** (отмена
  инстанса на каждом чанке): маркеры и скролл — синхронно в теле, скроллы —
  delta-командами в один потребитель (см. AC-1).
- **Maestro `runScript` требует file** (inline script не поддержан этой
  версией); uimode-тоггл пересоздаёт activity — снимок после паузы.

### Верификация

- `scripts/check.sh` — SUCCESS (JVM **4526/0** по всем модулям/вариантам, Rust
  23/0, lint, assembleDebug).
- Maestro точечно (15 флоу: 00,35,36,38,50,90,97,99,101,102,103,104,107,108,111)
  — **15/15 PASS**, check-90 **FAIL=0** (побайтово, крашей/ANR нет); первый
  прогон подсети без 38 дал environmental FAIL 111 (наследство свёртки от 35,
  testing-flaky п.39) — рерун с предусловием зелёный.
- Независимое ревью (R-REVIEW-IND): **PASS с minor — 0 blocker / 0 major /
  3 minor** ([отчёт](../reviews/T-376-chunked-scroll-review.md)); вердикты
  по AC-1/AC-2/AC-3 — «соответствует», запреты соблюдены. Minor-фиксы круга 1:
  - **m-1 (утечка `scrollShiftPending`):** холостой scroll-репорт оставлял
    маркер (синк не перезапускается на равном окне); последующий тап/правка
    сдвигают окно БЕЗ `selectionRequest` → сдвиг ошибочно scroll-driven.
    Фикс: сброс маркера в `reportSelection` и `submitText` (пользовательское
    намерение потребляет маркер).
  - **m-2 (инерция fling):** подтверждено живой телеметрией и исправлено в
    части корректности (канал delta-команд, single-flight): обратного ратчета
    нет; потеря импульса fling на границе чанка осталась как UX-наблюдение
    для dogfood (см. AC-1).
  - **m-3 (пробелы тестов):** добавлены JVM-тест идемпотентности AC-3
    (двойной прыжок — один widen-журнал), instrumented
    `scrollThenTap_typingAtTappedCaret_caretVisible` и fling-монотонность;
    ассерты видимости каретки во вьюпорте после набора — в оба typing-теста.
  - Дефекты, найденные собственными тестами/телеметрией после ревью (круг 1,
    причина «дефект»): янк вьюпорта при fling (stale counter-scroll за
    fling-mutex; отмена keyed-синка теряла маркеры; multi-chunk delta) —
    исправлены каналом delta-команд + single-flight ack; no-op цикл репортов
    (сброс дедупа при рестарте коллектора) — исправлен; caret вне вьюпорта
    после набора — caret-into-view.
- Instrumented: `EditorWindowedScrollTest` **6/6**; зона editor 13 классов +
  OccurScreenTest — **206/206** (лог `build/review-t376/zone-green.log`,
  `instrumented-green.log`).
- Visual sanity: стартовый экран light/dark — читаемо, bounds в норме
  (`build/visual-sanity/20261211-094201/`); редактор large-edit.org: глубина
  после свайпов (Section 15) и возврат к заголовку — scratch-флоу zz PASS
  (флоу удалён), снимки light/dark редактора там же.
### Верификация круга 2 (финальная)

- `scripts/check.sh` — SUCCESS; затронутые JVM-классы editor/occur/core зелёные.
  Два wall-clock/инфраструктурных транзиента не относятся к продукту:
  `OrgFaceScannerTest` fuzz 154 мс → изолированный PASS (testing-flaky п.45);
  Maestro driver timeout 102 + сломанная сессия 107/111 → rerun 00,38,102,107,111
  PASS 5/5; итоговый затронутый набор 11/11.
- Instrumented `OccurScreenTest` + `EditorWindowedScrollTest` — **83/83**
  (76+7), включая line/partial narrowing editor→occur.
- RED→GREEN: auto-widen 4 JVM; empty EOF 2; partial scan instrumented; вторая
  проверка ревью — current-EGV/empty-prefix/freshness 3/3 RED → GREEN. mc мутация
  `mcExit()` → RED, restore → GREEN.
- Независимое ревью круга 2: 0/1/2 → 0/2/1 → **PASS 0/0/0**, все находки
  закрыты ([отчёт](../reviews/T-376-chunked-scroll-review.md)).
- Visual sanity light/dark — читаемо, новых визуальных контролов нет
  (`build/visual-sanity/20261211-192738/`; первый запуск — известный п.44,
  повтор PASS).
- Деплой: [реестр](../history/deployments.md).

## Точка возобновления

Задача закрыта; неподтверждённых AC нет. Наблюдение m-2 (fling теряет импульс
на границе чанка) — только при жалобе владельца вести отдельной prefetch-задачей.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создана по команде владельца «заведи задачу» (разбор диагностики 2026-12-11: «скролл-преграда» после сужение→widen; краша нет, ограничение S-029) |
| 2026-12-11 | Круг 1 (primary qwen4-max): реализация AC-1/2/3; тесты JVM 10 + core 2 + instrumented 6; мутации M1/M2 red; ревью R-REVIEW-IND 0/0/3 (minor закрыты); гейт JVM 4526/0, зона 206/206, Maestro 15/15 + check-90 0 fail; визуал light/dark; ожидает dogfood владельца |
| 2026-12-11 | Круг 2 (primary k3.1-pro; причина «спека» — решение владельца): auto-widen удалён; occur в обоих источниках уважает narrowing, включая partial-EGV scan/rescan/byte-exact apply; прыжки клампятся, empty EOF и mc покрыты. Ревью 0/1/2 → 0/2/1 → PASS 0/0/0; check.sh SUCCESS, instrumented 83/83, Maestro 11/11 с environmental-rerun, visual light/dark |
| 2026-12-11 | **ЗАКРЫТО:** владелец подтвердил пункты 2–6 и ранее п.3; п.1 разрешён как корректное поведение Emacs (текст вне сужения не находится), неверный auto-widen удалён. R-DEBT = 0 |
