# T-362: mc-ядро — MultiCursorState, fan-out, EditorBuffer.replaceRanges

- **ID:** T-362
- **Статус:** `todo` (план 2026-12-10; **старт — по отдельной команде
  владельца**, «к реализации не приступай»)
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
   `move(op)` (fan-out движений), `setMark()`, пересчёт offset'ов
   конец→начало; лимит 1000 (значение-результат, не исключение).
2. `EditorBuffer.replaceRanges(edits: List<RangeEdit>)` — additive API,
   один проход, разделители строк/BOM/CRLF/финальный newline и байты вне
   правок сохранены (инвариант ADR-0020 §3); существующие API не меняются.
3. Маркирующие алгоритмы (чистые): `editLines(buffer, mark, point)`
   (колонка point, короткие строки — конец, направление вверх/вниз,
   ошибка без mark — значение); `markNext/PreviousLikeThis(buffer,
   cursors, region?)` (регистрозависимая подстрока, от самого дальнего
   курсора, без заворота, ориентация региона; без региона — следующая/
   предыдущая строка в той же колонке); `markAllLikeThis(buffer, region)`
   (все от начала буфера кроме master); ошибки пакета — значения.
4. JVM-тесты TC-1…TC-3 (S-064 §14) + мутационный контроль (проверять
   инварианты, не вакуумные пересечения).

## Acceptance criteria

- AC-1: TC-1 — fan-out вставки/удаления/newline/движений на N курсорах:
  текст и offset'ы корректны (курсора на одной строке, порядок
  конец→начало, mark-ориентация).
- AC-2: TC-2 — `replaceRanges`: один проход; побайтовое сохранение вне
  правок и разделителей (тесты на CRLF/BOM/без финального newline).
- AC-3: TC-3 — маркирующие алгоритмы по P-009 §1 (колонка/короткие строки/
  регистр/заворот/ориентация/без региона); ошибки — значения.
- AC-4: лимит 1000 — значение-отказ, режим не расширяется.
- AC-5: существующие тесты `:core:editor` зелёные без правок ожиданий.

## Definition of done

AC выполнены; `:core:editor:test` зелёный; docs обновлены; коммит
Conventional; независимое ревью пакета — на гейте T-365 (R-REVIEW-IND).
Круги/модель — в историю.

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

Создан 2026-12-10 (план). Старт — по команде владельца после T-361.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
