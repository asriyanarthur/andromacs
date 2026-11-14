# T-157: Чистый контроллер окна (EditWindowController, JVM)

- **ID:** T-157
- **Статус:** `done` (2026-11-14 — контроллер + 19 JVM-тестов; проверка
  `:core:editor:test` зелёная)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md) FR-1/
  FR-2; [ADR-0020](../adr/0020-windowed-editor.md) §1/§4; детали — T-155 §6
- **Обоснование выбора движка (ADR-0017 §4):** нативно — чистая логика;
  Emacs не участвует.

## Контекст

Окно строк `[startLine, endExclusive)` должно управляться чистой логикой
(без Android): политика размера (`max(4 × видимых строк, 400)`, byte-cap
≈64 КиБ — константы калибруются в T-161), сдвиги чанками у границ,
absolute↔local маппинг offset'ов/строк по LF-тексту окна.

## Описание работы

По T-155 §6 (T-157): новый `EditWindowController.kt` в `:core:editor` —
политика окна (видимые строки, margin, chunk, byte-cap, минимум,
центрирование по `startLine`, клампы у краёв); `ensureVisible(lineRange)`,
`onScroll(deltaLines)`, `onDocumentChanged(old, new)`; absolute↔local
перевод; без Android-зависимостей.

## Acceptance criteria (из T-155 §6)

- AC-1: сдвиги у границ/в конце файла, курсор за границей окна.
- AC-2: рост/сжатие документа (правка меняет число строк), one-line/empty.
- AC-3: сужённый диапазон (окно ⊆ narrowing-window).
- AC-4: детерминизм (одинаковый вход → одинаковое окно); ≥10 JVM-тестов.

## Definition of done

- AC выполнены; обновлён только этот файл; коммит — primary.

## Необходимые тесты

- `EditWindowControllerTest` (≥10 кейсов по AC).

## Риски

- Маппинг offset'ов разойдётся с `windowText` (T-156) → согласовать
  семантику LF-текста окна (T-156 идёт параллельно — при расхождении
  остановиться и сообщить primary).

## Зависимости

- От: T-156 (семантика offset'ов — старт параллельно допустим); на: T-158/T-159.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/src/main/.../EditWindowController.kt` (новый) + тест

## Запреты

- НЕ менять UI/VM/`EditorBuffer` (T-156 — чужая задача); НЕ добавлять
  Android-зависимости; НЕ запускать check.sh/эмулятор; НЕ коммитить; docs —
  только свой task-файл.

## Отчёт (2026-11-14)

**Новые файлы (только они, существующие классы не тронуты):**

- `core/editor/src/main/.../EditWindowController.kt` — `WindowDocument`
  (абстракция «число строк / длины строк»), `EditWindowPolicy`,
  `EditWindowController`.
- `core/editor/src/test/.../EditWindowControllerTest.kt` — 19 JVM-кейсов.

**Публичный API:**

- `interface WindowDocument { val lineCount; val endsWithNewline;
  lineCharLength(line); lineByteLength(line) }` — контроллер не зависит от
  `EditorBuffer`/`replaceWindow` (контракт с T-156 согласуется позже).
- `data class EditWindowPolicy(visibleLines = 40, minLines = 400,
  marginLines = visibleLines, chunkLines = max(visibleLines, minLines / 2),
  maxWindowBytes = 64 * 1024)`; `targetLines = max(4 × visibleLines, minLines)`.
- `class EditWindowController(document, policy, initialStartLine = null,
  outerBounds = null)`:
  - `var window: EditorWindow`, `var visibleStartLine: Int`,
    `val visibleRange: EditorWindow`, `val lineCount: Int`,
    `val windowBytes: Int`, `val windowLength: Int`;
  - `ensureVisible(range: EditorWindow)`, `onScroll(deltaLines: Int)`,
    `onDocumentChanged(oldLineCount, newLineCount)`,
    `setOuterBounds(bounds: EditorWindow?)`;
  - `toLocalLine/toAbsoluteLine`, `toLocalOffset/toAbsoluteOffset` (LF-текст
    окна, inclusive-границы).

**Политика:** окно = viewport ± `marginLines`, целевой размер
`max(4 × visible, 400)` строк, сдвиг чанками `chunkLines` (при прыжке курсора —
recenter); жёсткий byte-cap: обрезка строк с конца, затем с начала, viewport
не обрезается (одна строка > cap остаётся — S-029 §8); viewport и окно всегда
⊆ narrowing-bounds и документа; `initialStartLine` центрирует стартовый
viewport. Детерминированность: чистые функции состояния (документ + policy +
последовательность вызовов) без времени/случайности.

**Тесты:** `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:editor:test`
— `202 tests, 0 failures` (включая параллельные T-156; собственный класс — 19
кейсов: AC-1 сдвиги вверх/вниз/у EOF/курсор за окном; AC-2 рост/сжатие,
one-line, empty, reject неверного oldLineCount; AC-3 narrowing + снятие;
AC-4 byte-cap на длинных строках, патологическая строка, offset round-trip,
non-ASCII, детерминизм).

**Вопрос по контракту с T-156:** контроллер считает окно LF-текстом
`[lineStart(start), lineStart(endExclusive))`, т.е. включает разделитель после
последней строки окна (как `EditorBuffer.windowText`) и учитывает финальный
newline документа только через `endsWithNewline`; `windowText` T-156 должен
давать ту же длину/границы. При расхождении (например, если `windowText`
начнёт возвращать не-LF или иначе трактовать финальный newline) — согласовать
до T-158/T-159.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано (спайк T-155, ADR-0020) |
| 2026-11-14 | Реализовано: `EditWindowController` + 19 тестов; `:core:editor:test` 202/0 |
