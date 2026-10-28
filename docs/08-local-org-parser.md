# 08. Local Org Parser

Спецификация: [docs/specs/S-004-outline-view.md](specs/S-004-outline-view.md) (парсер — ядро M3).
ADR-0009: парсер живёт в чистом JVM-модуле, тестируется без Android SDK.

## Цели

- Быстрый, построчный/потоковый парсер, работающий **вне main thread**.
- Возвращает **позиции** (строки) элементов — фундамент для editing/folding/навигации.
- Инкрементальный: повторный парсинг только изменённых диапазонов (частичная переиндексация).
- Никогда не падает: любой текст — валидный org-текст (в худшем случае — «обычный текст»).
- Тестируется на golden-файлах из [test-fixtures/org](../../test-fixtures/org/).

## Объём v1 (M3)

Поддержка:

- заголовки `*`, `**`, `***` … (уровень 1..N);
- TODO-ключевые слова (TODO, DONE, NEXT, WAITING и др. — конфигурируемый список);
- приоритет `[#A]`;
- текст заголовка;
- теги `:tag1:tag2:` (в конце строки заголовка);
- планирование `SCHEDULED:`, `DEADLINE:`, `CLOSED:` (даты — как сырой текст в v1);
- `:PROPERTIES:`-блоки (key: value);
- drawers (например `:LOGBOOK:`) — **непрозрачные блоки**;
- src-блоки (`#+BEGIN_SRC` … `#+END_SRC`) — **непрозрачные блоки**;
- обычные ссылки `[[...]]` — как текст (без разбора).

## Явно вне v1

- таблицы и формулы, экспорт, babel, полное наследование свойств, clock table,
- тонкости ссылок (file:id, search), сложные даты/sexp-парсеры, `#+INCLUDE`, footnotes.

## Модель строки

Парсер работает **построчно**; заголовок — состояние, блоки — стек. Классификация строки:

```
headline       ^(\*+)\s*(TODO|DONE|NEXT|WAITING)?\s*(\[#[A-C]\])?\s*(.+?)(\s+:[\w@#%:]+:)?\s*$
planning       ^\s*(SCHEDULED|DEADLINE|CLOSED):\s*(.+)$
property       ^\s*:(\S+):\s*(.*)$            (только внутри :PROPERTIES:)
drawer-open    ^\s*:([\w-]+):\s*$
drawer-close   ^\s*:END:\s*$
src-open       ^\s*#\+BEGIN_SRC\b
src-close      ^\s*#\+END_SRC\b
```

## API (черновик, финализируется в S-004)

```kotlin
interface OrgParser {
    /** Построчный потоковый разбор; возвращает outline-документ с позициями. */
    fun parse(reader: BufferedReader, filePath: String): OrgDocument

    /** Инкрементально: переразобрать только строки [startLine..endLine] внутри известного документа. */
    fun reparse(doc: OrgDocument, changedRange: IntRange, lines: Sequence<String>): OrgDocument
}

interface OrgLineClassifier {
    fun classify(line: String): OrgLineType   // HEADLINE | PLANNING | PROPERTY | DRAWER_OPEN | ...
    fun parseHeadline(line: String, levelBase: Int = 0): HeadlineSpec?   // позиционно, без I/O
}
```

Чистые функции над строками (`parseHeadline`) тестируются на JVM с первого дня.

## Гарантии

- Потоковое чтение: большой файл не загружается в память целиком (ридер, чанки по строкам).
- Позиции 0-based, стабильны между парсингами (не меняются при повторном разборе неизменённого файла).
- Произвольный UTF-8 (включая русский) — строки обрабатываются как есть; BOM в начале файла игнорируется (open question: сохранять или отбрасывать).
- CRLF/LF: нормализуем переносы только для определения строк; при сохранении сохраняем оригинальный стиль переноса файла.

## Тестирование

- Golden-файлы: `simple.org`, `todo.org`, `properties.org`, `nested.org`, `planning.org`, `large.org`, `unicode.org`, `links-and-blocks.org` + edge cases (`empty.org`, `no-final-newline.org`, `crlf.org`).
- Юнит-тесты классификатора и `parseHeadline` (таблица кейсов).
- Снапшот-тесты outline для каждого golden-файла (эталонный JSON/структура в репо).
- Fuzz-lite: случайные строки не должны кидать исключения.
