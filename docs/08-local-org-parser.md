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

Парсер работает **построчно**; заголовок — состояние, блоки — стек. Классификация строки
(`OrgLineType`, `:core:parser`):

```
HEADLINE      заголовок по правилам ниже
PLANNING      ^\s*(SCHEDULED|DEADLINE|CLOSED):
PROPERTY      ^\s*:([^\s:]+):[ \t]+(.*)$          (вне :PROPERTIES: не отличается синтаксически)
DRAWER_OPEN   ^\s*:[LETTERS/DIGITS/_@#%-]+:\s*$
DRAWER_CLOSE  ^\s*:END:\s*$                  (case-insensitive)
SRC_OPEN      ^\s*#\+BEGIN_SRC\b             (case-insensitive)
SRC_CLOSE     ^\s*#\+END_SRC\b               (case-insensitive)
KEYWORD       ^\s*#\+[LETTERS/DIGITS/_-]+:   (например #+TITLE:)
COMMENT       прочая строка, первый непробельный символ — '#'
TEXT          всё остальное
```

Классификатор **контекстно-независим**: `:KEY: value` внутри `:PROPERTIES:` и вне него
даёт `PROPERTY`; `SCHEDULED:` внутри src-блока тоже классифицируется как `PLANNING`.
Состояние блоков/`PROPERTIES` накладывает документ-парсер (T-022/T-024). Порядок проверок:
headline → src → drawer → planning → property → keyword → comment → text.

## Грамматика заголовка v1 (T-021)

Реализация: `HeadlineParser.parseHeadline(line, config)` в `:core:parser`.

```
headline := stars SEP+ [TODO SEP+] [priority SEP+] title? [SEP+ tags]
stars    := '*'+
SEP      := ' ' | '\t'
priority := '[#' ('A'|'B'|'C') ']'
tags     := (':' tagchar+)+ ':'
tagchar  := Unicode letter | Unicode digit | '_' | '@' | '#' | '%'
```

Приоритет дополнительно принимается последним токеном title (совместимость с
golden-фикстурами) — см. ниже.

Решения, зафиксированные в T-021:

- **Колонка 0 обязательна**: `  * item` (вложенный `*`-список) — не заголовок; `*TODO` и
  `*bold*` тоже не заголовки. После звёздочек нужен хотя бы один пробел/таб.
- **TODO-ключ** — первый whitespace-разделённый токен, точное совпадение с
  `OrgParseConfig.todoKeywords` (case-sensitive). Дефолт: `TODO`, `DONE`, `NEXT`, `WAITING`.
  Пустой заголовок (`* `) валиден, `TODO` в нём может отсутствовать.
- **Приоритет** — отдельный токен `[#A]`..`[#C]` (только верхний регистр). Поддерживаются:
  каноническая позиция сразу после звёздочек/TODO (`* TODO [#A] Fix`) и совместимая с
  golden-фикстурами позиция последним токеном заголовка перед тегами/концом строки
  (`* TODO Fix [#A] :home:`). `[#D]`, `[#a]`, `TODO[#A]`, `[#A]Title` — обычный текст.
  Риск: заголовок, буквально заканчивающийся на `[#A]`, будет прочитан как приоритет.
- **Теги** — блок в конце строки, отделённый пробелом/табом, из одного и более `:tag:`.
  Символы тега — Unicode-буквы/цифры и `_@#%` (так парсятся кириллические теги из
  `unicode.org`; ASCII-ограничение задачи расширено осознанно). Пустой тег (`::`)
  делает блок невалидным → он остаётся частью title. Теги возвращаются без двоеточий.
- **Title** — всё между префиксом и тегами; обрезаются только внешние пробелы/табы,
  внутренние пробелы сохраняются 1:1. Может быть пустым.
- **BOM** в начале строки игнорируется (позиции при этом указывают на исходную строку);
  завершающий `\r` сырой CRLF-строки считается концом строки.
- **`#+TODO:` / `#+SEQ_TODO:` / `#+TYP_TODO:`** — `OrgTodoKeywords.fromLine` читает только
  список ключей (без семантики workflow): убирает `|` и fast-access суффиксы `(t)`, `(d!)`,
  `(w@/!)`. `fromLines` берёт первую директиву; готовый список передаётся в
  `OrgParseConfig`.

## API (T-021, финализировано)

```kotlin
enum class OrgLineType { HEADLINE, PLANNING, PROPERTY, DRAWER_OPEN, DRAWER_CLOSE,
    SRC_OPEN, SRC_CLOSE, KEYWORD, COMMENT, TEXT }

data class OrgParseConfig(val todoKeywords: List<String> = DEFAULT_TODO_KEYWORDS) {
    companion object { val DEFAULT_TODO_KEYWORDS; val DEFAULT }
}

data class TextRange(val start: Int, val end: Int)   // [start, end), 0-based

data class HeadlinePositions(
    val stars: TextRange,
    val todoKeyword: TextRange?, val priority: TextRange?,
    val title: TextRange, val tags: TextRange?,
)

data class HeadlineSpec(
    val level: Int, val todoKeyword: String?, val priority: Char?,
    val title: String, val tags: List<String>, val positions: HeadlinePositions,
)

object HeadlineParser {
    fun parseHeadline(line: String, config: OrgParseConfig = OrgParseConfig.DEFAULT): HeadlineSpec?
}
object OrgLineClassifier {
    fun classify(line: String, config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgLineType
}
object OrgTodoKeywords {
    fun fromLine(line: String): List<String>?
    fun fromLines(lines: Iterable<String>): List<String>?
}
```

`positions.title` — обрезанный title (может быть пустым диапазоном); `positions.tags`
включает двоеточия, но не окружающие пробелы. Полный документ (`OrgDocument`/`Headline`,
`startLine`/`endLine`, планирование, свойства, блоки) — T-022/T-024.


## Гарантии

- Потоковое чтение: большой файл не загружается в память целиком (ридер, чанки по строкам).
- Позиции 0-based, стабильны между парсингами (не меняются при повторном разборе неизменённого файла).
- Произвольный UTF-8 (включая русский) — строки обрабатываются как есть; BOM в начале строки игнорируется при чтении (сохранение BOM — OQ-007).
- CRLF/LF: нормализуем переносы только для определения строк; при сохранении сохраняем оригинальный стиль переноса файла.

## Тестирование

- Golden-файлы: `simple.org`, `todo.org`, `properties.org`, `nested.org`, `planning.org`, `large.org`, `unicode.org`, `links-and-blocks.org` + edge cases (`empty.org`, `no-final-newline.org`, `crlf.org`).
- Юнит-тесты классификатора и `parseHeadline` (таблица кейсов).
- Снапшот-тесты outline для каждого golden-файла (эталонный JSON/структура в репо).
- Fuzz-lite: случайные строки не должны кидать исключения.
