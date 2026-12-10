# T-362: mc-ядро — MultiCursorState, fan-out, EditorBuffer.replaceRanges

- **ID:** T-362
- **Статус:** `done` (реализован 2026-12-10, коммит `a5ba522`;
  `:core:editor:test` 416/0, `:app:testDebugUnitTest` зелёный;
  независимое ревью пакета — на гейте T-365)
- **Milestone:** M85
- **Связь со спецификацией:** [S-064](../specs/S-064-multiple-cursors.md)
  FR-1/FR-2, TC-1…TC-3; [ADR-0025](../adr/0025-multiple-cursors-fanout.md)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin, чистое
  ядро редактора; Org-семантика/Rust-ядро не затрагиваются (R-ENGINE).

## Контекст

Модель — immutable line-based `EditorBuffer`
(`core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt`,
`lines: List<String>` L28–36, `replaceRange` L592, `replaceWindowEdit` L292/308);
копия списка строк O(документа) на правку (~0,8 мс/10k строк, ADR-0020).
N последовательных правок на keystroke неприемлемы — нужен batch-API.
Маркирующие команды (поиск вхождений, edit-lines) — чистые алгоритмы на
тексте буфера, семантика — P-009 §1 (канон по исходникам пакета).

## Описание работы

1. `MultiCursorState.kt` (новый, `core/editor`): fake-курсоры
   `(point: Int, mark: Int?)` — абсолютные LF-offset'ы; операции
   `insert(text)`, `deleteBackward(n)`, `deleteForward(n)`, `newline()`,
   `move(op)` (fan-out движений — только `C-f/b/n/p`, `M-f/b`, `C-a/e`;
   `M-<`/`M->` — run-once, S-064 FR-7, ред. M-2 ревью), `setMark()`,
   пересчёт offset'ов конец→начало; коллизии: совпадающие point после
   операции сливаются (master приоритетен, S-064 FR-2, ред. M-3 ревью);
   лимит 1000 — на общее число (master + fake), значение-результат,
   не исключение.
2. `EditorBuffer.replaceRanges(edits: List<RangeEdit>)` — additive API,
   один проход, разделители строк/BOM/CRLF/финальный newline и байты вне
   правок сохранены (инвариант ADR-0020 §3); предусловие: диапазоны
   отсортированы по началу и не пересекаются (смежные допустимы),
   идентичные дедуплицируются вызывающей стороной; нарушение —
   исключение (ред. M-3 ревью); существующие API не меняются.
3. Маркирующие алгоритмы (чистые): `editLines(buffer, mark, point)`
   (колонка point, короткие строки — конец, направление вверх/вниз,
   ошибка без mark — значение); `markNext/PreviousLikeThis(buffer,
   cursors, region?)` (регистрозависимая подстрока, без заворота:
   next — вперёд от самого дальнего (последнего) курсора, previous —
   назад от самого раннего (первого) (ред. m-1 ревью); ориентация
   региона; без региона — следующая/предыдущая строка в той же колонке);
   `markAllLikeThis(buffer, region)` (все от начала буфера кроме master);
   ошибки пакета — значения.
4. JVM-тесты TC-1…TC-3 (S-064 §14, вкл. коллизии/предусловия/порядок
   previous) + мутационный контроль (проверять инварианты, не вакуумные
   пересечения).

## Acceptance criteria

- AC-1: TC-1 — fan-out вставки/удаления/newline/движений на N курсорах:
  текст и offset'ы корректны (курсора на одной строке, порядок
  конец→начало, mark-ориентация); коллизии — слияние совпадающих point
  (master приоритетен).
- AC-2: TC-2 — `replaceRanges`: один проход; побайтовое сохранение вне
  правок и разделителей (тесты на CRLF/BOM/без финального newline);
  предусловия (сортировка/непересечение/дедупликация, нарушение —
  исключение).
- AC-3: TC-3 — маркирующие алгоритмы по P-009 §1 (колонка/короткие строки/
  регистр/заворот/ориентация/без региона; previous — от самого раннего
  курсора); ошибки — значения.
- AC-4: лимит 1000 (общее число, master в счёте) — значение-отказ, режим
  не расширяется; граница 999/1000/1001.
- AC-5: существующие тесты `:core:editor` зелёные без правок ожиданий.

## Definition of done

AC выполнены; `:core:editor:test` зелёный; docs обновлены; коммит
Conventional; независимое ревью пакета — на гейте T-365 (R-REVIEW-IND).
Круги/модель — в историю.

## Отчёт о реализации (2026-12-10, коммит `a5ba522`)

- `EditorBuffer.RangeEdit` + `replaceRanges` (additive): один проход по
  строкам, смежные правки на одной строке предварительно сливаются
  (gap-байты сохраняются); предусловия (сортировка/непересечение/
  дедупликация) — `IllegalArgumentException`; разделители/BOM/CRLF/
  финальный newline сохранены; `textBuildCount` seam доказывает отсутствие
  сборки полного текста (один проход). Существующие API не тронуты.
- `MultiCursorState.kt` (новый): `FakeCursor`/`MasterCursor`/`FanOutResult`/
  `MarkOutcome`; fan-out `insert`/`newline`/`deleteBackward`/`deleteForward`
  (region-aware transient-mark, mark потреблённого региона снимается),
  `move` (whitelist FR-7, `M-<`/`M->` — require-отказ), `setMark` (toggle
  per-cursor S-059); remap offset'ов конец→начало, слияние коллизий
  (master приоритетен); маркирующие `editLines`/`markNextLikeThis`/
  `markPreviousLikeThis`/`markAllLikeThis` (канон P-009 §1, previous — от
  самого раннего, ошибки — значения, лимит 1000 общее число).
- Тесты: `EditorBufferReplaceRangesTest` (TC-2), `MultiCursorStateTest`
  (TC-1), `MultiCursorMarkTest` (TC-3) — точные offset/byte-ассерты.

### Самопроверка по AC (R-DISCIPLINE)

- AC-1 (TC-1): `MultiCursorStateTest` — fan-out вставки/удаления/newline/
  движений, коллизии (`coincident points merge`, `duplicate fake points`),
  mark-ориентация (`backward region orientation`) ✓.
- AC-2 (TC-2): `EditorBufferReplaceRangesTest` — один проход
  (`textBuildCount`), CRLF/BOM/финальный newline/смешанные разделители,
  предусловия (unsorted/overlapping/identical/out-of-bounds throw) ✓.
- AC-3 (TC-3): `MultiCursorMarkTest` — колонка/короткие строки/направление,
  регистр/заворот/ориентация, previous от самого раннего (m-1 repro),
  ошибки — значения ✓.
- AC-4: лимит — `limit 1000 total` (999 ok/1000 refused), `edit-lines over
  limit` ✓.
- AC-5: существующие тесты `:core:editor` зелёные без правок ожиданий
  (416/0); `:app:testDebugUnitTest` зелёный ✓.

### Мутационный контроль

Тесты поймали реальные дефекты ДО фикса (круг 1): смежные правки на одной
строке (без pre-merge второй проход перечитывал уже потреблённую строку)
 и remap точки на границе региона (`>` вместо `>=` — point не следовал за
вставкой). Точные offset/byte-ассерты — не вакуумные пересечения.

## Dogfood-чек-лист

Не применимо (чистое ядро, UI нет); продуктовая проверка — T-364/T-365.

## Необходимые тесты

- unit `:core:editor`: `MultiCursorStateTest`, `EditorBufferReplaceRangesTest`,
  `MultiCursorMarkTest` (имена уточняются контрактом исполнителя).

## Риски

- Расхождение с семантикой пакета → канон P-009 §1 + исходники в
  `mc-src` (HANDOFF, машинные заметки); тесты на каждый пункт семантики.
- Разделители строк в batch → тесты-инварианты ADR-0020 (TC-2).

## Зависимости

- От: T-361 (вердикты спайка не блокируют ядро; ревью спеки — вход T-361);
  на: T-363, T-364.

## Оценка сложности

M (1,5–2 дня)

## Затронутые файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/MultiCursorState.kt` (новый)
- `core/editor/src/main/java/com/example/andromacs/core/editor/EditorBuffer.kt` (additive)
- `core/editor/src/test/java/com/example/andromacs/core/editor/…` (новые тесты)

## Точка возобновления

**T-362 закрыт 2026-12-10** (`a5ba522`): ядро mc готово (MultiCursorState,
replaceRanges, маркирующие алгоритмы, TC-1…TC-3). Следующая — T-363
(клавиши/M-x/паритет): двухступенчатый chordFor в продакшен + модификаторы
после префикса (находка 1 спайка), режим MC, реестр. Ядро T-362 не
зависит от UI; T-364 интегрирует MultiCursorState в VM/EditorScreen.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Контракт уточнён по ревью постановки S-064 (M-2/M-3/m-1/m-5): перечень fan-out-движений, слияние коллизий, предусловия replaceRanges, previous от самого раннего, лимит — общее число |
| 2026-12-10 | Реализован (`a5ba522`): replaceRanges + MultiCursorState + маркирующие алгоритмы; TC-1…TC-3 (~50 тестов), мутационный контроль поймал 2 дефекта до фикса; :core:editor 416/0, :app unit зелёный. Круги: 1. Модель: primary (qwen4-max) |
