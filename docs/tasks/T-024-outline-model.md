# T-024: Outline-модель и читатель документов

- **ID:** T-024
- **Статус:** done (JVM-тесты выполнены; Android не затрагивался)
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Связка «файл в зеркале → `OrgDocument`» для UI и настоящий инкрементальный reparse.

## Что сделано (2026-10-29)

### Где что живёт

Всё в **`:core:parser`** (чистый JVM): читатель и источники строк — часть контракта
парсера/outline, не файлового зеркала; `:core:io` остаётся про mirror/scan/fingerprint.
Новых зависимостей нет.

- `OrgDocumentReader` — потоковое чтение:
  - `read(Path, documentPath, config)` открывает и закрывает `BufferedReader`;
  - `read(InputStream, ...)` / `read(BufferedReader, ...)` не закрывают чужой ресурс;
  - `source(Path, documentPath)` → `PathOrgDocumentSource` для ленивых диапазонов.
- `OrgDocumentSource` — контракт `path`, `lineCount`, `readLines(range)`, `readDocument`.
  - `PathOrgDocumentSource`: переоткрывает файл на каждый `readLines` (skip + read
    нужного диапазона), `lineCount` считается потоково один раз (lazy).
  - `LinesOrgDocumentSource`: уже материализованные строки (тесты, in-memory).
- `OrgParser.parse(BufferedReader/Iterable/Sequence)` — без изменений поведения;
  внутренний `parseInternal(..., lineOffset)` умеет разбирать окно с абсолютными
  позициями (для reparse).

### Инкрементальный `reparse`

Новый API:
```kotlin
fun reparse(
    doc: OrgDocument,
    changedRange: IntRange,     // диапазон В НОВОМ документе
    newLines: List<String>,     // заменённые строки
    totalLines: Int,            // новое число строк
    source: OrgDocumentSource,  // новый документ для контекста
    config: OrgParseConfig = OrgParseConfig.DEFAULT,
): OrgDocument
```

Старый `reparse(doc, changedRange, lines: Sequence<String>)` сохранён как convenience:
материализует полный новый источник, но merge остаётся инкрементальным.

Алгоритм:

1. Валидация: диапазон/`totalLines`/`newLines.size`/`source.lineCount`; иначе полный
   `parse` (безопасный fallback).
2. `delta = totalLines - doc.lines`; `oldCount = newLines.size - delta`; старый суффикс
   начинается с `oldSuffixStart = changedRange.first + oldCount`.
3. **Окно** — от level-1 заголовка строго выше изменения (содержащая секция) до первого
   level-1 заголовка после `oldSuffixStart` (или EOF). Поэтому окно всегда начинается с
   неизменённой level-1 секции, а суффиксные корни — level-1 (их уровни не могут
   измениться из-за правки до них).
4. Строки окна: `source[start, changedRange.first)` + `newLines` + `source[changedRange.last+1, endNew)`
   (изменённые строки не перечитываются).
5. Окно разбирается `parseInternal` с `lineOffset = start`; префиксные поддеревья
   переиспользуются; суффикс сдвигается на `delta` (заголовки рекурсивно, блоки).
6. Fallback на полный `parse`, если граница небезопасна: нет level-1 заголовков,
   невалидные входы, или на конце окна остался открытый drawer/src, который в полном
   документе «съел» бы суффикс. Проверка учитывает **kind** блока (например, `:END:`
   не закрывает SRC).

Гарантия: `reparse(...) == parse(новый источник)`, включая правки заголовков, вложенных
диапазонов, удаление/вставку секций, незакрытые блоки и границы.

### Тесты (JVM, выполнены)

- `OrgDocumentReaderTest` (6): Path/InputStream/Reader == прямой `OrgParser` на всех
  фикстурах; `lineCount`/`readLines`/`readDocument`; пустой и `large.org` (3 403 строки);
  CRLF; выход за диапазон.
- `IncrementalReparseTest` (15):
  - замена body, вставка child, удаление секции, re-parenting после удаления заголовка,
    изменение уровня, первая/последняя строка, вставка в начало/конец/замена всего файла;
  - planning/properties, закрытые и незакрытые блоки, пустой документ, no-op, границы;
  - **612 случайных последовательных правок** (60 на малую фикстуру, 12 на large.org,
    seed `20261029`) с полным `parse` как оракулом;
  - perf: правка в секции 100 `large.org` читает только ~16 строк (счётчик
    `OrgDocumentSource`), а не 3 403; результат равен полному разбору.
- `OrgParserReparseTest` (3) обновлён под новый API: все 11 фикстур × 5 диапазонов,
  добавление в конец, невалидные/внешние диапазоны.
- **Итог:** `:core:parser:test` — **92 теста, 0 ошибок (17 классов)**, +21 к T-023.

## Acceptance criteria

- AC-1: `simple.org` → ожидаемая модель (unit) — ✅ (и все фикстуры через reader ==
  `OrgParser`; модель закреплена T-023).
- AC-2: Позиции `startLine`/`endLine` верны на `nested.org` — ✅ T-022/T-023 +
  инварианты; reader сохраняет позиции.
- AC-3: reparse изменённого диапазона даёт тот же результат, что полный разбор —
  ✅ все фикстуры × диапазоны + 612 случайных правок + ручные edge-кейсы.

## Definition of done

- `./gradlew :core:io:test :core:parser:test` — ✅ 160 + 92 теста, 0 ошибок.
- `./scripts/check.sh` — ✅ (оба JVM-модуля; Android SKIP — нет SDK).
- docs/08 (reader + reparse-алгоритм/ограничения), T-024, STATE, BACKLOG, CHANGELOG,
  roadmap, S-004 обновлены.
- Дерево чистое, новых зависимостей/разрешений нет.

## Необходимые тесты

- unit: reader на фикстурах; reparse: добавление/удаление/изменение в середине,
  вложенные диапазоны, границы, первая/последняя строка, все фикстуры × диапазоны;
  perf-смоук по числу прочитанных строк — ✅.

## Ограничения и риски

- Инкрементальность опирается на **level-1** секции. Документ без level-1 заголовков
  (только `**`+) разбирается полностью (fallback); это редкий случай.
- Невалидный API-вход, несовпадение `source.lineCount`/`totalLines` или открытый на
  границе окна блок → полный parse; результат всегда корректен, цена — O(n).
- `newLines` и `source` должны описывать **одну версию** нового документа и
  `changedRange` — диапазон в новых координатах; иначе гарантия не действует (контракт
  в KDoc/docs/08).
- `PathOrgDocumentSource` — снимок файла: при изменении файла нужен новый source;
  `lineCount` считается один раз (потоково, O(n) по чтению, но без хранения строк).
- `readLines` на каждый вызов переоткрывает файл и пропускает строки до диапазона:
  ок для вьюпорта, но не для тысячи мелких диапазонов подряд (можно кэшировать позже).
- `#+TODO:` по-прежнему не применяется автоматически (конфиг передаёт вызывающий).
- Ленивая выдача видимых диапазонов в UI (T-025) использует `OrgDocumentSource`; полная
  ленивость outline-модели (без парсинга всего файла) не делалась — парсер по-прежнему
  строит весь `OrgDocument` (построчно, без загрузки строк целиком).

## Зависимости

От: T-023. На: T-025.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/.../OrgDocumentReader.kt` (reader + sources)
- `core/parser/src/main/java/.../OrgParser.kt` (offset parse + incremental reparse)
- `core/parser/src/test/java/.../OrgDocumentReaderTest.kt`,
  `IncrementalReparseTest.kt`, `OrgParserReparseTest.kt`
- `docs/08-local-org-parser.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: `OrgDocumentReader` + `OrgDocumentSource` (Path/InputStream/Reader, ленивые диапазоны), инкрементальный `reparse` с окном level-1 секции и безопасными fallback; 92 JVM-теста (+21), perf-смоук на `large.org`. |
