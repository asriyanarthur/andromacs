# Независимое ревью M85 — multiple-cursors S-064 (T-362 + T-363 + T-364)

- **Дата:** 2026-12-10
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md)
- **Диапазон:** `git diff 7b56dee..167d885` (коммиты `a5ba522` T-362 ядро,
  `f370617` T-363 клавиши, `167d885` T-364 UI/IME/VM + реестр M-x/паритет;
  docs-коммиты диапазона — история, не оценивались). Surrounding-контекст —
  текущие файлы редактора (read-only): EditorBuffer.kt, EmacsMotion.kt,
  Keymap.kt, KeyHost.kt, KillRing.kt, EditorKeys.kt (insertedChar),
  EditorViewModel.kt (publishSelection/publishRegion/resetMark/motionDocument/
  revalidateWindow/onSelectionChanged), EditorScreen.kt (sync-эффект,
  reportSelection, injectHardwareKey), scripts/connected-shard.sh.
- **Вход (только это):**
  - спека `docs/specs/S-064-multiple-cursors.md` (FR-1…FR-10, §8 edge cases,
    TC-1…TC-8 §14);
  - ADR `docs/adr/0025-multiple-cursors-fanout.md`;
  - контракты `docs/tasks/T-362-mc-core-fanout.md`, `T-363-mc-keys-mx.md`,
    `T-364-mc-ui-ime.md` — только разделы контракта (Контекст, Описание работы,
    Acceptance criteria, Необходимые тесты, Затронутые файлы, Риски);
  - diff диапазона + тесты пакета (MultiCursorStateTest, MultiCursorMarkTest,
    EditorBufferReplaceRangesTest, KeymapShiftChordTest, EditorMcKeysTest,
    EditorKeymapParityTest, EditorViewModelMultiCursorTest, McImeDiffTest,
    EditorViewModelMcLargeBufferTest, EditorMultiCursorTest,
    EditorMultiCursorWindowedTest, MxCommandsTest, AgendaKeymapParityTest).
  - История реализации и объяснения автора НЕ запрашивались; утверждения
    контрактов проверялись по коду.
- **Ограничения прогона:** сборки/тесты/Maestro НЕ запускались (shell ограничен
  git diff/log/show + read-only инструменты; статический анализ). Репродьюсеры
  описаны, не исполнены. Гейт T-365 (Maestro TC-7, перф-замер, visual TC-8,
  деплой) — вне диапазона этого ревью.

## Итоговая оценка

Каркас S-064 реализован добротно и в основном соответствует спеке:

- **FR-2 ядро (T-362):** `replaceRanges` — действительно один проход (seam
  `textBuildCount` = 0 в тестах), предусловия (сортировка/непересечение/
  дедупликация/out-of-bounds) enforced исключениями; BOM/CRLF/смешанные
  разделители/байты вне правок сохранены побайтово (точные byte-ассерты,
  включая large-doc); смежные правки на одной строке предварительно сливаются
  с сохранением gap-байтов. Fan-out remap конец→начало, слияние коллизий
  (master приоритетен, среди fake — первый в порядке буфера) — точные
  offset-ассерты, не вакуумные пересечения. Лимит 1000 на общее число
  (master в счёте), граница 999/1000/1001 покрыта и в ядре, и в VM.
- **FR-3 клавиши (T-363):** двухступенчатый `chordFor` (символьная таблица
  `'>'`/`'<'`, заглавная буква → shift+буква, fallback без Shift при Unbound)
  реализован в `Keymap.resolve` и покрыт TC-4, включая ЙЦУКЕН `'Ю'`, Caps Lock
  fallback, префикс-таймаут и C-g-обход; key-события не затронуты
  (`chordForShiftVariant` возвращает null при `input.key != null`). Режим MC —
  потомок EDITOR; C-g/RET/DEL/C-d/C-j/C-s绑индинги на месте; `C-c`-префикс
  только EDITOR (root/AGENDA проверены тестами). Модификатор после префикса
  больше не убивает префикс (находка 1 спайка) — починка через `isModifier`.
- **FR-8 паритет:** страж `EditorKeymapParityTest` — ПОЛНЫЙ перебор аккордов
  EDITOR+MC (все клавиши × 8 мод-комбинаций + вторые клавиши префиксов),
  whitelist движений/фундаментальных команд вместо вакуумного пересечения
  (урок M84 M-1 применён), мутационный контроль в обе стороны (новое имя без
  реестра ловится; биндинг без имени ловится). 8 команд реестра, mxOnly ровно
  mark-next/previous-lines, составы forEditor/ALL/EDITOR_FILE обновлены
  согласованно (41/30/16).
- **FR-7 (частично):** движения только whitelist (require-отказ в ядре +
  guard в VM + run-once путь экрана для `M-<`/`M->` — fake-курсоры не
  схлопываются, тест есть); M-w join через `\n` в порядке буфера, пропуск без
  mark, снятие mark'ов, point на конце копии, одна запись ring + системный
  буфер — покрыто точными тестами; M-y якорь point − общая длина, clamp к
  началу буфера, цикл рвётся тапом/движением/undo — покрыто; undo — один
  снапшот на fan-out-команду + дрейф курсоров (clamp, не восстановление) —
  покрыто; transient-mark замена региона с потреблением mark'ов — покрыто,
  включая backward-ориентацию.
- **FR-4 (частично):** классификатор `classifyMcImeDiff` (prefix/suffix →
  Insert/DeleteBackward/DeleteForward/Replace/Other/NoChange) покрыт unit
  TC-5, включая автокоррекцию вне курсора, selectAll, удаление региона
  Backspace, backward-ориентацию, composition-деградацию; VM-фолбэк M-4
  (одна операция модели в месте diff + подсказка, fake переживают со
  сдвигом/clamp через общий `remapOffset`) покрыт, в т.ч. регион master с
  fake-курсором внутри. Composition-baseline в адаптере есть, оконный
  sync-эффект композицию паркует (существующий guard `shouldApplyWindowedSync`).
  Эхо-защита `imeStaleSelection` сохранена и в mc-потоке.
- **FR-6 lifecycle:** выходы по смене буфера (load/release → resetMark →
  mcExit), изменению narrowing (narrow/widen/resolveNarrowing), смене экрана
  (DisposableEffect onDispose → mc.exit); save run-once, режим переживает
  (unit + instrumented + large-buffer тесты); тап двигает master-point, fake
  живут, mark master снят; M-x toggle вне mc — no-op + подсказка (m-7).
- **FR-5:** fake-курсоры/регионы — спаны в существующем `drawWithContent`,
  оконные координаты через `fieldOrigin()`, курсоры вне окна не рисуются
  (guard local ∈ 0..ft.length), stale-layout guard; modeline `mc:N` отдельным
  узлом с testTag; новых кнопок/панелей нет.
- **FR-9/AC-4:** вне mc-режима поток ввода не меняется (mc-ветви гейтятся
  `mcActive`/`mc != null`; ctrl-коммиты вне mc потребляются только для
  маркирующих команд пакета — осознанное исключение FR-3); save-pipeline,
  Rust-ядро, навигация, жесты в diff не тронуты; `:core:editor`/`:core:keys`
  чистый JVM, новых зависимостей нет.
- **Инфраструктура гейта:** `EXPECTED_TOTAL` connected-сьюта обновлён до 480
  (+10 instrumented mc) — проверено по HEAD (комментарий T-365 в
  scripts/connected-shard.sh:145-147); в диапазон T-362…T-364 это не входит.

**Найдены 7 major и 8 minor. Blocker: 0 · major: 7 (M-1…M-7) · minor: 8
(m-1…m-8).** Три семейства дефектов: (1) маркирующие алгоритмы производят
пересекающиеся регионы/дубликаты (M-1, M-2), а страж пересечений пропускает
zero-width-вставку на начале региона (M-3) — fan-out деградирует в фолбэк
или теряет курсоры с неверным point; (2) IME-коммит путь хорд (ЙЦУКЕН,
вердикт спайка T-361) не работает для маркировки с активным регионом и для
префиксов вне mc (M-4, M-5) — два из четырёх дефолтных биндингов недостижимы
коммитом, символ вместо команды попадает в текст; (3) арифметика виртуальной
EOF-позиции (point == total при финальном newline): C-d на EOF вставляет
лишний newline (M-7), границы narrowing/edit-window после правок на EOF
недосчитываются (M-6). Blocker/major исправляются до закрытия M85
(docs/15 R-REVIEW-IND).

---

## Major

### M-1 — major — mark-all/mark-previous производят ПЕРЕСЕКАЮЩИЕСЯ регионы: fan-out деградирует в фолбэк только master, семантика поиска расходится с каноном

- **Файлы/строки:**
  `core/editor/src/main/java/com/example/andromacs/core/editor/MultiCursorState.kt:394-401`
  (`markAllLikeThis`: `found = text.indexOf(region, found + 1)` — шаг 1,
  перекрывающиеся вхождения допускаются) и `:368-369`
  (`markLikeThis` previous: `text.lastIndexOf(region, before - 1)` —
  ограничение на НАЧАЛО совпадения, не на конец; совпадение может залезать
  в регион самого раннего курсора).
- **Канон:** S-064 FR-1 (семантика P-009 §1, проверено по исходникам
  multiple-cursors.el: `search-forward`/`search-backward` двигают точку ЗА
  конец совпадения — перекрывающиеся совпадения не маркируются);
  FR-2 (предусловие `replaceRanges` — непересечение, нарушение —
  исключение/программная ошибка); FR-7 (fan-out применяется ко ВСЕМ
  курсорам). Контракт T-362 п.3: «markAllLikeThis — все от начала буфера
  кроме master», ошибки — значения, без краша.
- **Дефект:** (а) `markAllLikeThis` на перекрывающихся вхождениях («aa» в
  «aaaa») создаёт fake-курсоры с пересекающимися регионами (в т.ч.
  пересекающими регион master: исключается только `found == masterStart`).
  (б) `markPreviousLikeThis` находит совпадение, начинающееся до earliest
  regionStart, но заканчивающееся ВНУТРИ него: для «aaaa» и master-региона
  [2,4] канонический search-backward от 2 даёт [0,2], реализация даёт [1,3]
  (пересечение с master). Последствие: `mcFanOutOverlaps`
  (EditorViewModel.kt:2494) детектирует пересечение → любая правка
  (insert/DEL/C-d/C-y/IME) уходит в `mcFallbackEdit` — правится ТОЛЬКО
  master, fake-курсоры правок не получают, подсказка «mc: правка только в
  master-курсоре». Режим при этом жив, курсоры нарисованы — пользователь
  видит N курсоров, но набор меняет один. Исключения нет (страж ловит), но
  FR-7 fan-out не выполняется, а FR-1 семантика поиска неверна даже до
  правки (маркируется перекрывающееся «вхождение»).
- **Impact:** сценарий «выделил повторяющуюся подстроку → C-c C-< → набор»
  на перекрывающихся вхождениях (типично: «aa»/«aaa», отступы, повторы
  символов) молча редактирует только master. C-< на «aaaa» маркирует
  неверное вхождение. Тесты пакета перекрывающиеся вхождения не покрывают
  (все фикстуры — «foo»/«x» без самоперекрытия) — мутационный контроль
  вакуумен именно в этом месте.
- **Тест-репродьюсер (unit `:core:editor`, описан, не исполнен):**
  ```kotlin
  @Test fun `mark-all does not produce overlapping regions`() {
      val b = EditorBuffer.fromText("aaaa\n")
      // master-регион [1,3) («aa» в середине)
      val out = MultiCursorState.markAllLikeThis(b, MasterCursor(3, 1), "aa")
      val cursors = (out as MarkOutcome.Ok).cursors
      // сейчас: [0,2) и [2,4) — [0,2) пересекает master [1,3)
      val ranges = (cursors.map { it.regionStart to it.regionEnd } +
          listOf(1 to 3)).sortedBy { it.first }
      for (i in 0 until ranges.size - 1)
          assertTrue(ranges[i].second <= ranges[i + 1].first) // упадёт
  }
  @Test fun `mark-previous match must end before earliest region start`() {
      val b = EditorBuffer.fromText("aaaa\n")
      val out = MultiCursorState.markPreviousLikeThis(
          b, MasterCursor(4, 2), emptyList(), "aa")
      // канон search-backward от 2: совпадение [0,2); сейчас [1,3)
      assertEquals(listOf(FakeCursor(2, 0)), (out as MarkOutcome.Ok).cursors)
  }
  ```
  VM-уровень (`EditorViewModelMultiCursorTest`): loaded("aaaa\n"), setMark(1),
  movePointTo(1,3), mcMarkAll(3) → mcInsert("Z") → ожидание по FR-7: текст
  заменён на всех курсорах; факт: `mcFallbackEdit`, текст «Zaa…» только в
  master, hint != null.
- **Направление фикса (не править в этом ревью):** markAll — шаг
  `found + region.length` (канон search-forward); previous —
  `lastIndexOf(region, before - region.length)` (канон search-backward:
  конец совпадения ≤ границы поиска); additionally страж непересечения
  регионов на выходе маркировки (значение-ошибка вместо деградации).

### M-2 — major — маркировка с ТАЧ-выделением: C-> маркирует ТО ЖЕ вхождение (дубликат), master-point прыгает на начало региона

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:2101`
  (`mcMarkLikeThis`: `val master = MasterCursor(p, mark)` — тач-регион не
  передаётся как mark master; аналогично `mcMarkLines` :2134) и
  `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:1548-1558`
  (`mcPoint()`: при `markState.active == false` (тач-выделение, mark == null)
  возвращает `absoluteCursorOffset()` = selection.START — мин-сторону
  региона, а не point).
- **Канон:** S-064 FR-1: «next — вперёд от самого дальнего (последнего)
  курсора», тач-выделение — законный источник региона (паритет S-059,
  `mcRegionText` явно принимает `touchRegion`; `mcMaster()` для fan-out
  тач-регион учитывает). FR-6: тап/выделение двигает master-point.
- **Дефект:** при тач-выделении слова (самый частый способ выделения на
  мобильном) VM-mark == null, экран передаёт point = начало выделения.
  Ядро ищет от `maxOf regionEnd` = point = НАЧАЛО региона →
  `indexOf(region, from)` находит САМ выделенный регион → fake-курсор
  создаётся поверх того же вхождения (mergeCollisions не сливает: point
  fake = конец региона ≠ point master). `mcEnterOrExtend` публикует
  схлоп к началу региона — тач-выделение теряется, master-point прыгает с
  конца выделения на начало. Первый C-> «не работает» (mc:2, оба курсора
  на одном слове); следующий набор запускает M-3 (zero-width вставка master
  на начале региона fake) → неверный point + потеря fake-курсора.
  Ориентация нового курсора всегда forward (mark master не передан).
- **Impact:** сценарий §4.2 через тач-выделение (без C-SPC) broken: первое
  C-> дублирует текущее вхождение вместо следующего; набор после него
  портит текст/курсоры (цепочка с M-3). Тесты пакета маркировку через
  тач-выделение не покрывают (везде C-SPC+движение) — страж вакуумен.
- **Тест-репродьюсер (unit `:app`, описан, не исполнен):**
  ```kotlin
  @Test fun `mark-next with touch selection finds the NEXT occurrence`() = runTest {
      val vm = loaded("foo foo\n")
      vm.onSelectionChanged(0, 3) // тач-выделение "foo" [0,3), mark == null
      assertTrue(vm.mcMarkNext(0, "foo")) // point экрана = selection.start
      // ожидание FR-1: следующее вхождение [4,7)
      assertEquals(listOf(7), vm.mcState.value.cursors.map { it.point })
      // факт: listOf(3) — дубликат текущего региона
  }
  ```
  Instrumented: тап-выделение слова (long-press) → инъекция C-> → modeline
  mc:2, но оба курсора на одном слове; набор «X» → «X foo» вместо «X X».
- **Направление фикса:** передавать `mcMaster()` (с touchMark) в маркирующие
  алгоритмы; экран для тач-выделения должен передавать point = cursor-сторону
  (selection.end для forward-выделения / активный конец), либо VM берёт
  `mcMasterPoint` вместо экранного point для region-пути.

### M-3 — major — страж пересечений пропускает zero-width вставку на начале региона: композитная правка, неверный master-point, потеря fake-курсора

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:2494-2508`
  (`mcFanOutOverlaps`: `sorted[index].second > sorted[index+1].first` —
  zero-width диапазон (p,p) на начале региона (p,q) не детектируется:
  p > p == false);
  `core/editor/.../MultiCursorState.kt:161-196` (`applyEdits`: remap по
  НЕслитым правкам) + `EditorBuffer.kt:697-711` (merge смежных правок на
  одной строке композитит (p,p,"M")+(p,q,"F") в (p,q,"M+F")).
- **Канон:** S-064 FR-2: предусловие replaceRanges — непересечение;
  коллизии — слияние совпадающих POINT после операции; remap offset'ов
  корректен. FR-4/M-4: пересекающиеся операции — фолбэк только master
  (комментарий самого `mcFanOutOverlaps` обещает: «Пересечение … — фолбэк
  только master (M-4), не исключение»).
- **Дефект:** master без mark в точке p, fake с регионом [p,q) (mark == p):
  диапазоны (p,p) и (p,q) проходят страж (смежность вместо пересечения),
  `replaceRanges` сливает их в композит (p,q,"M+F"). Remap master-point по
  раздельным правкам даёт p + len(F) + len(M) вместо p + len(M) (точка
  уезжает за ЧУЖУЮ вставку), fake-point оказывается там же →
  mergeCollisions удаляет fake (master wins). Итог: курсор потерян,
  master-point неверен, следующий набор идёт не туда. Достижимо: (а)
  цепочка M-2 (тач-выделение + C-> + набор); (б) тап в точку mark
  fake-курсора (FR-6: тап двигает master, fake живут) + набор.
- **Impact:** потеря курсора + неверная точка ввода без краша и без
  подсказки; текст формально «правдоподобен», но семантика fan-out
  нарушена (FR-2 offset-арифметика). Тесты пакета случай не покрывают.
- **Тест-репродьюсер (unit `:core:editor`/`:app`, описан, не исполнен):**
  ```kotlin
  @Test fun `insert at fake region start must not lose the cursor`() {
      val b = EditorBuffer.fromText("abcd\n")
      // master 1 без mark, fake region [1,3)
      val res = MultiCursorState(listOf(FakeCursor(3, 1)))
          .insert(b, MasterCursor(1), "Z")
      // факт: buffer "aZZd\n", masterPoint 3, cursors EMPTY (fake слит)
      // ожидание: либо фолбэк только master (VM-уровень, M-4),
      // либо masterPoint 2 и fake сохранён
      assertEquals(2, res.masterPoint)          // упадёт (3)
      assertEquals(1, res.cursors.size)          // упадёт (0)
  }
  ```
  VM-уровень: loaded("abcd\n"), вход в mc, fake(3, mark 1) (через
  mark-previous backward), `vm.onSelectionChanged(1, 1)` (тап на mark
  fake) → `vm.mcInsert("Z")` → ассерты те же + hint фолбэка.
- **Направление фикса:** страж должен считать zero-width диапазон на
  начале/внутри региона пересечением (`>=` для случая start == start при
  нетривиальном втором диапазоне, либо явная проверка вхождения точки в
  регион); либо ядро трактует (p,p)+(p,q) как overlapping-исключение, а
  VM гарантированно уходит в фолбэк.

### M-4 — major — ctrl-коммит хорды не резолвится при АКТИВНОМ РЕГИОНЕ: маркировка с регионом через IME-коммит (ЙЦУКЕН) заменяет регионы символом вместо команды

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:3042-3070`
  (ctrl-коммит блок: `val ins = insertedChar(fieldValue, value)` — гейт
  всего блока) + `EditorKeys.kt:142-151` (`insertedChar` требует
  `old.selection.collapsed` и роста текста ровно на 1).
- **Канон:** S-064 FR-1/FR-3 (маркирующие команды с регионом — ОСНОВНОЙ
  сценарий §4.1–4.3); OQ-S064-1 закрыт спайком T-361: «ЙЦУКЕН — коммиты в
  окне Ctrl (заглавный 'Ю' → shift-вариант двухступенчатого chordFor);
  фолбэк-биндинги не нужны, AC не понижается». Контракт T-364 п.3:
  IME-адаптер mc-режима.
- **Дефект:** при активном mark/тач-регионе selection поля НЕ схлопнут →
  `insertedChar` возвращает null → ctrl-коммит блок пропускается ЦЕЛИКОМ →
  коммит символа ('Ю' для C->, 'С' для C-S-c, '<' для C-c C-<) доходит до
  mc-diff адаптера. IME commitText ЗАМЕНЯЕТ выделение символом →
  классификатор даёт Replace региона master → `mcInsert('Ю')` → fan-out
  заменяет регионы ВСЕХ курсоров символом 'Ю'. Вместо маркировки
  следующего вхождения пользователь получает порчу текста на всех
  курсорах (undoable одним снапшотом). edit-lines (mark обязателен!) и
  mark-all (регион обязателен!) через коммит недостижимы В ПРИНЦИПЕ —
  даже при починке M-5. UK hardware key-события путь не затронут
  (injectHardwareKey не использует insertedChar).
- **Impact:** два из четырёх дефолтных биндингов (C-> с регионом,
  C-S-c C-S-c, C-c C-<) на ЙЦУКЕН работают как «вставить символ во все
  регионы». Вердикт спайка «AC не понижается» реализацией не выполнен.
  Unit-тесты TC-4 проверяют `Keymap.resolve` (резолв верен), но не
  экранный гейт — страж вакуумен относительно device-пути.
- **Тест-репродьюсер (instrumented, описан, не исполнен):**
  1. `setRouteContent("foo bar\nfoo baz\n")`,焦点 поле, C-SPC + M-f
     (регион "foo" [0,3), selection не схлопнут).
  2. Сэмулировать окно модификаторов CTRL|SHIFT (инъекция key-событий
     CTRL DOWN/SHIFT DOWN через `performKeyInput`-хук) и коммит 'Ю'
     (`performTextInput("Ю")` — commitText заменит регион).
  3. Ожидание по FR-1: журнал `command=mc/mark-next-like-this`, modeline
     mc:2, текст не изменён. Факт: текст «Ю bar\nfoo baz» (замена региона
     master символом), журнала команды нет.
  Unit-вариант без эмулятора: `insertedChar(TextFieldValue("foo bar",
  TextRange(0,3)), TextFieldValue("Ю bar", TextRange(1)))` → null при
  том, что diff — коммит хорды в окне Ctrl; ассерт, что ctrl-коммит блок
  вызван (сейчас — нет).
- **Направление фикса:** детектировать ctrl-коммит хорды независимо от
  схлопнутости selection (diff-классификатор + окно модификаторов:
  single-char замена региона в окне Ctrl → пробовать резолв ДО fan-out),
  либо отдельный путь `commitText`-перехвата в окне модификаторов.

### M-5 — major — префиксы C-S-c/C-c не взводятся IME-коммитом ВНЕ mc: вход edit-lines/mark-all коммитом недостижим

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:3059-3066`:
  `val isMcMarking = resolution is Resolution.Command && resolution.name in
  MC_MARKING_NAMES; if (mcActive || isMcMarking) { injectConsuming… }` —
  `Resolution.Prefix` вне mc не потребляется.
- **Канон:** S-064 FR-3 (префиксы `C-S-c`/`C-c` в EDITOR — входные
  биндинги пакета), FR-9 («поведение вне mc не меняется, КРОМЕ C-c-префикса
  — осознанное отступление»), OQ-S064-1 (коммит-путь ЙЦУКЕН, AC не
  понижается). Контракт T-363 п.2.
- **Дефект:** первая клавиша C-S-c/C-c коммитом ('C'/'С'/'c' в окне Ctrl)
  резолвится в `Resolution.Prefix`, но гейт потребления пропускает только
  Command-имена маркировки → префикс НЕ взводится, символ вставляется в
  текст (вне mc — обычный текстовый поток). Вторая клавиша тем более не
  резолвится (pending == null). `mc/edit-lines` и `mc/mark-all-like-this`
  через коммит-путь недостижимы; hardware-путь (UK key-события) работает.
  Внутри mc префиксы потребляются (mcActive), но вход в режим маркирующей
  командой с префиксом коммитом невозможен.
- **Impact:** сценарии §4.1/§4.3 на ЙЦУКЕН без M-x фолбэка не выполняются;
  символ префикса попадает в буфер (лишняя правка + undo-шаг). Как и M-4,
  unit-стражи проверяют Keymap.resolve, а не экранный гейт.
- **Тест-репродьюсер (instrumented/unit-экран, описан, не исполнен):**
  1. Вне mc, окно модификаторов CTRL|SHIFT, коммит 'C' (selection схлопнут,
     `insertedChar` != null).
  2. `hostController.keymap.resolve(commitInput)` → `Resolution.Prefix`
     (C-S-c) — ассерт есть; `injectConsuming` НЕ вызван (гейт) →
     `hostController.pending == null`, fieldValue.text вырос на 'C'.
  3. Ожидание по FR-3: pending взведён (Prefix), символ не вставлен;
     второй коммит 'C' → `mc/edit-lines`.
- **Направление фикса:** потреблять вне mc также `Resolution.Prefix`
  mc-префиксов (C-S-c/C-c) — осознанное исключение FR-9; либо расширить
  гейт: `mcActive || isMcMarking || resolution is Resolution.Prefix`.

### M-6 — major — shiftMcBoundaries: правки на виртуальной EOF-позиции (point == total при финальном newline) недосчитывают строки — границы narrowing/edit-window не расширяются, набранный текст выпадает из окна

- **Файлы/строки:**
  `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt:2585-2632`
  (`shiftMcBoundaries`: `delta = added - (el - sl)`, `lineOf(total) =
  old.lineCount` — виртуальная строка; для вставки на EOF фактический
  прирост строк = added + 1 (фантомная строка материализуется, финальный
  newline сохраняется правилом replaceRanges), формула даёт added; для
  правки, ЗАКАНЧИВАЮЩЕЙСЯ на total, — аналогичный off-by-one).
- **Канон:** S-064 FR-2 (ред. M-5): «границы edit-window/narrowing и якорь
  скролла пересчитываются после каждой fan-out-операции (правки вне окна
  сдвигают границы)»; TC-6/M-5: «после правки вне окна границы edit-window
  и якорь скролла корректны»; AC-3 T-364. Поведение replaceRanges на EOF
  закреплено тестом `insertion at point-max after final newline`
  («a\n» + (2,2,"b") → «a\nb\n», +1 строка).
- **Дефект:** вставка на point-max (offset == total, endsWithNewline)
  создаёт НОВУЮ строку даже без '\n' в replacement (фантомная строка
  становится реальной, финальный newline наследуется). `shiftMcBoundaries`
  считает delta = added (0 для "x", 1 для "\n") вместо added + 1 (1 для
  "x", 2 для "\n"); ветка «вставка ровно на END границе» требует
  `delta > 0` — для "x" не срабатывает вовсе. Граница narrowing/edit-window
  не расширяется → новая строка ВНЕ сужения/окна → поле переиздаётся без
  набранного текста (символ «исчезает» из вида, оставаясь в буфере),
  master-point за пределами поля. Достижимо: narrowing до EOF (max =
  lineStartOffset(endExclusive) == total) + M-> (run-once, point = max) +
  набор/C-j; аналогично edit-window, покрывающий хвост документа.
- **Impact:** потеря видимости набранного текста в оконном/narrowed
  режиме на EOF — прямое нарушение M-5/AC-3. Instrumented-тесты пакета
  проверяют байты save и видимость строк, но НЕ границы после
  line-count-меняющих правок на EOF (в windowed-тесте C-j идёт по строкам
  0..899, не на total; narrowed-тест меняет только длину строки) — страж
  вакуумен (см. m-8).
- **Тест-репродьюсер (unit `:app`, описан, не исполнен):**
  ```kotlin
  @Test fun `narrowing grows after insert at point-max`() = runTest {
      val vm = loaded("* H\na\nb\n")
      assertTrue(vm.mxNarrowToSubtree(0))      // narrowing (0,3), max == total == 8
      vm.setMark(4); vm.movePointTo(4, 6)
      assertTrue(vm.mcEditLines(6))            // fakes 5,7; master 6
      vm.movePoint(EmacsMotion.Command.END_OF_BUFFER, 8, 40, "hardware")
      assertTrue(vm.mcInsert("x"))             // вставка на offset 8 == total
      val b = (vm.state.value as EditorState.Loaded).buffer
      assertEquals(4, b.lineCount)             // строка "x" материализовалась
      // ожидание M-5: narrowing (0,4); факт: (0,3) — "x" вне сужения
      assertEquals(4, vm.narrowingState.value.window!!.endExclusive)
  }
  ```
  (ассерт границ — через публичный narrowing-state VM; аналогично
  edit-window через windowState). Вариант C-j на EOF: delta 1 вместо 2.
- **Направление фикса:** учитывать материализацию фантомной строки:
  для правок с `end == total && endsWithNewline` delta += 1 (и ветка
  END-границы должна принимать delta == 0 при start == end == total);
  либо сверять границы с фактическим `new.lineCount` после правки.

### M-7 — major — replaceRanges: zero-width правка на виртуальной EOF-позиции материализует фантомную строку — C-d на EOF в mc вставляет лишний newline

- **Файлы/строки:**
  `core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt:653-753`
  (`replaceRanges`: (total,total,"") → blockLines [""] → новая строка с
  унаследованным финальным newline; no-op проверки нет) +
  `MultiCursorState.kt:88-97` (`deleteForward` на point == length даёт
  zero-width (length,length,"")) + `EditorViewModel.kt:2353`
  (`mcDeleteForward`).
- **Канон:** S-064 FR-3 (`C-d` → delete-char fan-out: удаление символа
  ПОСЛЕ point; на EOF удалять нечего — no-op, паритет одиночного курсора);
  FR-2 (байты вне правок сохранены; правка с пустым диапазоном и пустой
  заменой — тождество). Контракт T-362 AC-2.
- **Дефект:** `C-d` при master-point == total (буфер с финальным newline;
  достижимо M-> run-once или C-e… нет, C-e даёт total−1; M-> даёт total)
  порождает RangeEdit(total,total,"") → replaceRanges добавляет пустую
  строку: «a\n» → «a\n\n». Буфер грязнеет, записывается undo-снапшот,
  save-state → Idle. Одиночный C-d вне mc на EOF — no-op (существующий
  путь). DEL на EOF (deleteBackward (total−1,total,"")) текст не меняет
  (финальный newline preserv'ится), но тоже создаёт no-op undo-шаг
  (см. m-1).
- **Impact:** порча текста (лишний newline) на штатной команде в mc-режиме;
  расхождение с поведением вне mc (FR-9 паритет). Тесты пакета zero-width
  правку на EOF не покрывают (тест `insertion at point-max` — только
  непустая замена).
- **Тест-репродьюсер (unit `:core:editor`, описан, не исполнен):**
  ```kotlin
  @Test fun `zero-width empty edit at point-max is identity`() {
      val b = EditorBuffer.fromText("a\n")
      val out = b.replaceRanges(listOf(EditorBuffer.RangeEdit(2, 2, "")))
      assertEquals("a\n", out.editableText()) // факт: "a\n\n"
  }
  ```
  VM-уровень: loaded("ab\ncd\n"), вход в mc (C-> без региона: master 0,
  fake 4), movePoint(END_OF_BUFFER) → master 6, mcDeleteForward() →
  ожидание: хвост буфера не вырос; факт: «ab\nc\n\n».
- **Направление фикса:** no-op guard в replaceRanges (все правки
  zero-width с пустой заменой → return this) либо на уровне
  deleteForward/VM (point == length → пропуск правки); согласовать с
  правилом финального newline (m-1).

---

## Minor

### m-1 — minor — DEL на EOF в mc не удаляет финальный newline (расхождение с одиночным курсором) + no-op undo-снапшот

- **Файлы/строки:** `EditorBuffer.kt:742-751` (newEndings[last] =
  endings.lastOrNull() всегда — финальный newline неудаляем через
  replaceRanges); `EditorViewModel.kt:2532-2540` (`applyMcEdit`:
  `result.buffer !== old` — ссылочное сравнение, no-op правка всё равно
  пишет снапшот).
- **Канон:** S-064 FR-3 (DEL fan-out = delete-backward-char), FR-9
  (паритет с поведением вне mc); TC-2 («финальный newline сохранены» —
  спека закрепляет preservation как инвариант, напряжение формулировок).
- **Дефект:** вне mc DEL на point-max удаляет финальный newline
  (submitText → replaceWindowEdit: «final newline follows text»); в mc
  DEL на EOF — молчаливый no-op (replaceRanges preserv'ит финальный
  newline даже когда правка ПОКРЫВАЕТ его). Плюс no-op fan-out правка
  (все курсоры на границах) создаёт undo-снапшот и переводит save-state.
- **Репродьюсер (unit, описан):** loaded("a\n"), mc-режим, master на 2
  (M->), mcDeleteBackward() → ожидание паритета с одиночным DEL: «a»;
  факт: «a\n», historyState.canUndo == true.
- **Фикс:** решить напряжение TC-2 явно (правка, покрывающая финальный
  newline, должна его удалять — как replaceWindowEdit на EOF); no-op
  guard по содержанию (не по ссылке) в applyMcEdit.

### m-2 — minor — modeline mc:N скрывается при count == 1, но режим ещё активен (после слияния всех fake)

- **Файлы/строки:** `EditorScreen.kt:3951` (`if (mcCount > 1)`);
  `EditorState.kt:60-73` (McUiState.modeActive может быть true при
  cursors.isEmpty() — комментарий это признаёт).
- **Канон:** S-064 FR-5: modeline `mc:N`, N — общее число включая master;
  FR-6: выход только по списку (RET/C-g/toggle/lifecycle), авто-выхода при
  слиянии в 1 курсор спека не предусматривает.
- **Дефект:** после коллизии, слившей все fake с master (C-a на одной
  строке), режим активен (RET/C-g ведут себя как в mc), но индикатор
  исчезает — пользователь не видит, что режим жив.
- **Репродьюсер (instrumented, описан):** edit-lines на одной строке…
  точнее: два курсора на одной строке → C-a fan-out → слияние → modeline
  `editor-mc-modeline` отсутствует при mcState.active == true; RET
  по-прежнему выходит без newline (режим был жив).
- **Фикс:** `if (mcUi.active)` (показывать mc:1) либо авто-выход при
  count == 1 — решением владельца/спеки.

### m-3 — minor — edit-lines с point на EOF (после финального newline): колонка len(last)+1 вместо 0 — курсоры в концах строк, а не в колонке point

- **Файлы/строки:** `MultiCursorState.kt:283-300` (`editLines`:
  `column = point - lineStartOffset(lineOfOffset(point))`;
  ListMotionDocument.lineOfOffset(total) возвращает ПОСЛЕДНЮЮ реальную
  строку, не фантомную → column = len(last)+1).
- **Канон:** S-064 FR-1 (канон P-009 §1: курсор на каждой строке региона
  в КОЛОНКЕ point; в Emacs point-max после финального newline — колонка 0
  фантомной строки).
- **Дефект:** регион до point-max с финальным newline → все курсоры в
  концах строк (min(column,len) = len) вместо колонки 0; на последней
  строке fake = total−1 ≠ point. Крайний случай, не краш.
- **Репродьюсер (unit, описан):** buffer("aa\nbb\n"), editLines(mark=0,
  point=6) → ожидание колонки 0: fakes [0,3]; факт: [2,5].
- **Фикс:** трактовать offset == total при endsWithNewline как фантомную
  строку (колонка 0) в editLines/markLines.

### m-4 — minor — баннер подсказок: после локальной подсказки повторно показывается СТАРАЯ VM-подсказка

- **Файлы/строки:** `EditorScreen.kt:1352-1360` (`LaunchedEffect(mcUi.hintToken,
  mcLocalHint)`: по окончании delay `mcLocalHint = null` перезапускает
  эффект; условие `mcUi.hint != null` всё ещё истинно — VM-hint не
  очищается после показа).
- **Канон:** S-064 FR-1/FR-4/§7 (подсказка строкой modeline/banner, стиль
  S-059 — авто-скрывающийся баннер).
- **Дефект:** последовательность «фолбэк-подсказка VM → isearch-absorb
  локальная подсказка» показывает локальную, затем ПОСЛЕ её скрытия
  повторно показывает старую VM-подсказку (дубль, сбитая атрибуция).
- **Репродьюсер (instrumented, описан):** mc-режим → неклассифицируемый
  IME-diff (hint VM) → C-s (локальный hint) → дождаться скрытия →
  баннер снова виден со старым текстом фолбэка.
- **Фикс:** очищать потреблённый hint в VM после показа (token-based
  consume) либо не перезапускать эффект по mcLocalHint == null.

### m-5 — minor — журнал: фактическое имя события `ui.editor.emacs_key`, спека FR-8 пишет `ui.editor.key`

- **Файлы/строки:** `EditorScreen.kt:2733-2736` (AppLog.event
  "ui.editor.emacs_key"); спека S-064 FR-8/T-363 п.4 — «ui.editor.key».
- **Канон:** контракт T-363: «Журнал … — без новых форматов» —
  существующий формат редактора (S-047/T-267) именно `ui.editor.emacs_key`;
  реализация контракту следует, тесты пинят emacs_key.
- **Дефект (точность документа, не кода):** формулировка спеки FR-8
  расходится с фактическим (и санкционированным контрактом) именем
  события; будущие задачи/разбор журнала могут искать неверное имя.
- **Репродьюсер:** `grep -n 'ui.editor.key' docs/specs/S-064-multiple-cursors.md`
  vs `grep -rn 'ui.editor.emacs_key' app/src/main/.../EditorScreen.kt`.
- **Фикс:** amend спеки (уточнить имя события ссылкой на S-047 формат).

### m-6 — minor — edit-lines с регионом на одной строке: подсказка «no more matches found.» вместо осмысленного сообщения

- **Файлы/строки:** `EditorViewModel.kt:2030-2034` (`mcEnterOrExtend`:
  cursors.isEmpty() → hint "no more matches found." для ЛЮБОЙ маркирующей
  команды, включая edit-lines).
- **Канон:** S-064 FR-1 (ошибки пакета — подсказки; «no more matches
  found.» — сообщение поиска вхождений, не edit-lines).
- **Дефект:** edit-lines с mark/point на одной строке (0 fake) показывает
  сообщение поиска вхождений — вводит в заблуждение (пользователь не
  искал вхождения). Режим не входит — верно (FR-6 >1 курсора).
- **Репродьюсер (unit, описан):** loaded("aa\nbb\n"), setMark(0),
  movePointTo(0,1), mcEditLines(1) → hint == "no more matches found."
  (ожидание: сообщение в стиле «Mark a set of lines first»/нет строк).
- **Фикс:** различать пустой результат edit-lines и поиск вхождений.

### m-7 — minor — backward тач-выделение: mcMasterPoint = selectionEnd (мин-сторона) против cursor-стороны поля — следующий IME-diff деградирует в фолбэк

- **Файлы/строки:** `EditorViewModel.kt:1584-1588` (`mcMasterPoint =
  selectionEnd`); `EditorScreen.kt:2321-2322` (reportSelection передаёт
  value.selection.start/end как есть; для реверсивного TextRange(10,3)
  end = 3 — мин-сторона, а курсор поля на 10).
- **Канон:** S-064 FR-6 (тап/выделение двигает master-point), FR-4
  (операция в master → fan-out).
- **Дефект:** после backward-выделения (drag справа налево) авторитетный
  point VM оказывается на мин-стороне региона, курсор поля — на
  max-стороне. Следующий IME-коммит классифицируется как Insert/Delete
  НЕ у master.point → фолбэк только master + подсказка вместо fan-out
  (деградация без потери данных). Маркирующие команды частично
  само-исправляются (mcEnterOrExtend перезаписывает point экранным).
- **Репродьюсер (unit, описан):** loaded("aa\nbb\n"), вход в mc,
  onSelectionChanged(5, 2) (реверсивное выделение) → mcState.masterPoint
  == 2 при курсоре поля 5; mcImeEdit(Insert(5,"x")) → hint фолбэка.
- **Фикс:** брать cursor-сторону (selection.start поля / active end) как
  point, паритет с mcPoint() экрана.

### m-8 — minor — оконный/narrowed instrumented-страж не ассертит ГРАНИЦЫ после line-count-меняющих правок (заявлено комментарием M-5, проверяются только байты save)

- **Файлы/строки:**
  `app/src/androidTest/.../EditorMultiCursorWindowedTest.kt:96-133`
  (комментарий «границы окна/сужения пересчитываются (M-5)», ассерты —
  только savedText и видимость строк; C-j идёт по строкам 0..899, не на
  EOF) и `:135-181` (narrowed: замена «token»→«Z» без изменения числа
  строк; граница сужения после правки не ассертится).
- **Канон:** S-064 TC-6/AC-3 T-364 (ред. M-5): «после правки вне окна
  границы edit-window и якорь скролла корректны»; контракт T-364 п.4
  (оконный/narrowed-кейс).
- **Дефект (укрепление стражей):** байты save не зависят от границ
  окна/сужения — регрессия пересчёта границ (в т.ч. M-6) проходит тест
  молча. Ни один тест пакета не ассертит narrowing/edit-window после
  fan-out с изменением числа строк.
- **Репродьюсер (описан):** временно сломать shiftMcBoundaries (вернуть
  range без изменений) → EditorMultiCursorWindowedTest остаётся зелёным
  (байты те же, видимость master-строки ensureVisible обеспечивает).
- **Фикс:** ассерты windowState/narrowingState (или видимого текста поля)
  после C-j в оконном и narrowed-кейсах + кейс правки на point-max (M-6).

---

## Сверка AC (письменная самопроверка по входу)

| AC | Статус | Где/как проверен (код/тест) |
|---|---|---|
| T-362 AC-1 (TC-1 fan-out/коллизии) | ⚠️ частично | MultiCursorStateTest — точные offset/текст, слияние, ориентация ✓; zero-width на начале региона не покрыт — **M-3** |
| T-362 AC-2 (TC-2 replaceRanges) | ⚠️ частично | EditorBufferReplaceRangesTest — один проход (textBuildCount), CRLF/BOM/смешанные/финальный newline, предусловия ✓; zero-width на EOF — **M-7**, неудаляемость финального newline — **m-1** |
| T-362 AC-3 (TC-3 маркировка) | ⚠️ частично | MultiCursorMarkTest — колонка/короткие/направление/регистр/заворот/ориентация/previous-от-раннего ✓; перекрывающиеся вхождения — **M-1**, тач-регион — **M-2**, EOF-колонка — **m-3** |
| T-362 AC-4 (лимит 999/1000/1001) | ✅ | `limit 1000 total`, `edit-lines over limit`, VM `cursor limit counts the master` |
| T-362 AC-5 (существующие тесты ядра) | ✅ статически | diff не меняет существующие API/тесты ядра (additive RangeEdit/replaceRanges) |
| T-363 AC-1 (TC-4 резолв) | ⚠️ частично | KeymapShiftChordTest/EditorMcKeysTest — хорды/коммиты/капс/префикс/таймаут/MC ✓ на уровне Keymap; экранный коммит-гейт — **M-4/M-5** |
| T-363 AC-2 (реестр+паритет) | ✅ | EditorKeymapParityTest — полный перебор, whitelist, мутационный контроль в обе стороны; MxCommandsTest 50/41/16; mxOnly-страж повестки расширен |
| T-363 AC-3 (C-c только EDITOR) | ✅ | `ctrlCPrefixIsEditorOnly`, `mcModeIsNotBoundOutsideEditor`, root/AGENDA тесты без правок ожиданий |
| T-363 AC-4 (зелёные сьюты) | ⛔ не проверялось | прогоны запрещены ограничением ревью; статически новых Android-зависимостей в core нет |
| T-364 AC-1 (TC-5 классификация/lifecycle) | ⚠️ частично | EditorViewModelMultiCursorTest/McImeDiffTest — whitelist/M-</M-w/M-y/undo-дрейф/лимит/lifecycle/toggle/IME-фолбэк ✓; тач-маркировка — **M-2**, EOF-границы — **M-6** |
| T-364 AC-2 (TC-6 instrumented) | ⚠️ частично | EditorMultiCursorTest — сценарии §4.1–4.4, C-g двухступенчатый, RET без newline, журнал, modeline, M-x ✓; коммит-путь с регионом не покрыт — **M-4/M-5** |
| T-364 AC-3 (оконный/narrowed) | ⚠️ частично | EditorMultiCursorWindowedTest + McLargeBufferTest — курсоры вне окна, байты, save, narrowing-поиск ✓; границы после line-count-правок не ассертятся — **M-6/m-8** |
| T-364 AC-4 (вне mc не изменилось) | ✅ статически | mc-ветви гейтятся mcActive/mc != null; ctrl-коммиты вне mc — только маркирующие (FR-3 исключение); существующие instrumented-классы в diff не правлены; modifier-after-prefix — починка префиксов (находка 1 спайка), sanctioned |
| T-364 AC-5 (visual/testTags) | ⛔ вне диапазона | visual sanity — гейт T-365; testTag editor-mc-modeline/editor-mc-hint добавлены, существующие не тронуты |

## Запрещённые зоны и инварианты (проверено по diff)

- save-pipeline, Rust-ядро, протокол S-016, навигация/жесты — не тронуты ✓.
- `EditorBuffer` существующие API — без изменений (additive) ✓.
- Поведение вне mc: двухступенчатый resolve меняет только ctrl-коммиты
  (shift-вариант первым, fallback при Unbound); без Ctrl — прежнее ✓
  (регресс-тесты KeymapShiftChordTest).
- Приватность (S-064 §9): новые события журнала — только имена команд и
  source; тексты/пути не логируются ✓.
- Чистота ядра (ADR-0009): core/editor, core/keys — без Android-импортов ✓;
  новых зависимостей нет ✓.

## Примечания к области ревью

- TC-7 (Maestro-флоу), перф-замер NFR §6 (100 курсоров, large-400k.org),
  TC-8 (visual light/dark), деплой/dogfood — гейт T-365, вне диапазона
  7b56dee..167d885; этот отчёт их не закрывает.
- `EXPECTED_TOTAL` connected-сьюта (480, +10 mc) обновлён в HEAD
  комментарием T-365 — к дефектам пакета не отнесён (проверено).
- Дефекты M-4/M-5 локализованы в экранном коммит-гейте; вердикт спайка
  T-361 (резолв хорд коммитом) на уровне Keymap реализован верно —
  расхождение возникает между резолвом и потреблением в onValueChange.
