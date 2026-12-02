# 08. Local Org Parser

Спецификация: [docs/specs/S-004-outline-view.md](specs/S-004-outline-view.md) (парсер — ядро M3).
ADR-0009: парсер живёт в чистом JVM-модуле, тестируется без Android SDK.

> **Реализация (2026-11-11):** парсер — **Rust-ядро** `rust/org-parser`
> ([ADR-0016](adr/0016-rust-parser-core.md)): сканер v1 + вендорённый
> `tree-sitter-org`, Kotlin↔Rust — JNI-мост с bincode-блобом. Kotlin-реализация
> парсера **удалена** ([ADR-0017](adr/0017-rust-only-parser-emacs-for-the-tail.md)):
> Rust — единственный источник модели `OrgDocument`. Документ ниже описывает
> **семантику v1**, которая живёт в сканере Rust-ядра, — она не изменилась:
> golden-снапшоты остаются оракулом.

## Цели

- Быстрый, построчный/потоковый парсер, работающий **вне main thread**.
- Возвращает **позиции** (строки) элементов — фундамент для editing/folding/навигации.
- Инкрементальный: повторный парсинг только изменённых диапазонов (частичная переиндексация).
- Никогда не падает: любой текст — валидный org-текст (в худшем случае — «обычный текст»).
- Тестируется на golden-файлах из [test-fixtures/org](../test-fixtures/org/).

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
PLANNING      ^\s*(SCHEDULED|DEADLINE|CLOSED):     (case-insensitive)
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

## API (T-021/T-022, финализировано)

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

enum class PlanningKind { SCHEDULED, DEADLINE, CLOSED }
data class PlanningLine(val kind: PlanningKind, val value: String)  // value — сырой текст
object PlanningParser { fun parse(line: String): PlanningLine? }

data class PropertyEntry(val key: String, val value: String)
object PropertyParser { fun parse(line: String): PropertyEntry? }

data class SrcBlockOpen(val language: String?)
object DrawerParser {
    fun openName(line: String): String?   // null для :END: и не-drawer
    fun isClose(line: String): Boolean
}
object SrcBlockParser {
    fun parseOpen(line: String): SrcBlockOpen?
    fun isClose(line: String): Boolean
}

data class Planning(val scheduled: String?, val deadline: String?, val closed: String?)
enum class BlockKind { DRAWER, SRC }
data class Block(val startLine: Int, val endLine: Int, val kind: BlockKind)

data class Headline(
    val level: Int, val title: String, val todoKeyword: String?, val priority: Char?,
    val tags: List<String>, val planning: Planning?, val properties: Map<String, String>,
    val startLine: Int, val endLine: Int, val children: List<Headline>,
)
data class OrgDocument(
    val path: String, val lines: Int, val roots: List<Headline>,
    val blocks: List<Block> = emptyList(),
)

object OrgParser {
    fun parse(reader: BufferedReader, path: String = "", config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    fun parse(lines: Iterable<String>, path: String = "", config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    fun parse(lines: Sequence<String>, path: String = "", config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument

    // Инкрементальный reparse (T-024): changedRange — диапазон В НОВОМ документе.
    fun reparse(doc: OrgDocument, changedRange: IntRange, newLines: List<String>,
                totalLines: Int, source: OrgDocumentSource,
                config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    // Convenience: полный новый источник (материализует список, merge инкрементальный).
    fun reparse(doc: OrgDocument, changedRange: IntRange, lines: Sequence<String>,
                config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
}

interface OrgDocumentSource {
    val path: String
    val lineCount: Int
    fun readLines(range: IntRange): List<String>
    fun readDocument(config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
}
class PathOrgDocumentSource(path: Path, documentPath: String = path.toString()) : OrgDocumentSource
class LinesOrgDocumentSource(lines: List<String>, path: String = "") : OrgDocumentSource

object OrgDocumentReader {
    fun read(path: Path, documentPath: String = path.toString(), config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    fun read(input: InputStream, path: String = "", config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    fun read(reader: BufferedReader, path: String = "", config: OrgParseConfig = OrgParseConfig.DEFAULT): OrgDocument
    fun source(path: Path, documentPath: String = path.toString()): OrgDocumentSource
}
```

`positions.title` — обрезанный title (может быть пустым диапазоном); `positions.tags`
включает двоеточия, но не окружающие пробелы.

## Разбор документа (T-022)

- **Позиции**: `startLine` заголовка указывает на строку заголовка; `endLine`
  **эксклюзивный** — строка следующего заголовка того же/меньшего уровня или `lines` в
  EOF. Диапазон `[startLine, endLine)` включает планирование, свойства и всех потомков,
  поэтому им можно пользоваться для folding/переходов (T-025/T-026).
- **Планирование** привязывается к ближайшему активному заголовку (верхушке стека);
  первое значение каждого вида побеждает. Планирование до первого заголовка
  **игнорируется** — в модели нет document-level planning, а синтетический заголовок
  исказил бы outline. В строке разбирается только первый ключ; остаток — сырой `value`.
- **Свойства**: `:PROPERTIES:` внутри заголовка собирает `:KEY: value` в map (порядок
  сохраняется); значения обрезаются по краям (Org выравнивает их пробелами, это не часть
  значения); пустое значение допустимо; дубликат ключа — побеждает последнее значение.
  `:PROPERTIES:` без заголовка — обычный непрозрачный drawer. Незакрытый перед следующим
  заголовком properties-блок закрывается на нём и не «съедает» заголовок.
- **Drawers**: `:LOGBOOK:` и другие — непрозрачные блоки; внутри не распознаются
  заголовки/планирование/свойства. `:END:` вне drawer — обычный текст. Незакрытый до EOF
  блок закрывается по EOF. Вложенность drawer-в-drawer вне v1: первый `:END:` закрывает
  внешний.
- **Src-блоки**: `#+BEGIN_SRC [lang]` … `#+END_SRC` — непрозрачные; язык — первый токен
  (`null`, если не указан), switches после языка в v1 игнорируются. Незакрытый блок — до
  EOF; `#+BEGIN_SRC` внутри блока не вложен (первый `#+END_SRC` закрывает).
- **`Block`**: `[startLine, endLine)` — открывающая строка включена; `endLine` — на
  единицу после закрывающей (`:END:`/`#+END_SRC`), либо `OrgDocument.lines` для
  незакрытого блока. `OrgDocument.blocks` — в порядке исходника; `:PROPERTIES:` тоже
  попадает туда как `DRAWER` (его значения дополнительно разобраны в `Headline`).
- **`reparse`** (T-024): настоящий инкрементальный merge. `changedRange` — диапазон
  **в новом документе**, `newLines` — заменённые строки, `totalLines` — новое число строк,
  `source` — доступ к новому документу по диапазонам.
  - Окно: от level-1 заголовка, содержащего изменение (строго выше `changedRange.first`),
    до следующего level-1 заголовка; переразбирается только оно.
  - Префиксные поддеревья переиспользуются, суффикс сдвигается на `delta = totalLines -
    doc.lines`; блоки обрабатываются так же (prefix/window/suffix).
  - Fallback на полный `parse` безопасен: нет level-1 заголовков, невалидный диапазон,
    `source.lineCount != totalLines`, или открытый на границе окна drawer/src, который
    «съел» бы суффикс. Это может стоить O(n), но никогда не ломает равенство.
  - Инвариант: `reparse(...) == parse(новый источник)`; проверен на всех фикстурах,
    ручных edge-кейсах и 612 случайных последовательных правках (60 на малую фикстуру,
    12 на `large.org`).
  - Малый reparse `large.org` читает только свою секцию (~16 строк вместо 3 403); тест
    считает строки через `OrgDocumentSource`.
- **Чтение** (T-024): `OrgDocumentReader` читает `Path`/`InputStream`/`BufferedReader`
  потоково; `PathOrgDocumentSource` переоткрывает файл для `readLines(range)` (ленивые
  диапазоны для UI), `LinesOrgDocumentSource` — для уже материализованных строк.
- **`#+TODO:`** не применяется автоматически: готовый `OrgParseConfig` передаётся
  вызывающим (читатель может предварительно просканировать директиву).
- **Быстрый путь разбора** (T-078, S-014): в режиме TEXT строка сначала
  классифицируется по **первому непробельному символу**, и зовётся только тот
  парсер, который может сработать: `*` → заголовок, `#+` → src-блок, `:` →
  drawer, `SCHEDULED:`/`DEADLINE:`/`CLOSED:` → planning, иначе — обычный текст
  (ни одного вызова парсера). Сравнение planning-ключей **регистронезависимое**
  (`scheduled:` — валидная planning-строка). Набор «пробельных» символов совпадает
  с `\s` регулярных выражений; BOM в начале строки пропускается, как и раньше.
  Инвариант «быстрый путь == полный путь» (разбор даёт **тот же** документ)
  проверяется на фикстурах, на fuzz-документах и на реальном файле.


## Гарантии

- Потоковое чтение: большой файл не загружается в память целиком (ридер, чанки по строкам).
- Позиции 0-based, стабильны между парсингами (не меняются при повторном разборе неизменённого файла).
- Произвольный UTF-8 (включая русский) — строки обрабатываются как есть; BOM в начале строки игнорируется при чтении (сохранение BOM — OQ-007).
- CRLF/LF: нормализуем переносы только для определения строк; при сохранении сохраняем оригинальный стиль переноса файла.

## Тестирование

- Golden-файлы: `simple.org`, `todo.org`, `properties.org`, `nested.org`, `planning.org`, `large.org`, `unicode.org`, `links-and-blocks.org` + edge cases (`empty.org`, `no-final-newline.org`, `crlf.org`).
- Юнит-тесты классификатора и `parseHeadline` (таблица кейсов).
- T-022: unit-тесты `PlanningParser`, `PropertyParser`, `DrawerParser`, `SrcBlockParser`,
  `OrgParser` (модель, позиции `startLine`/`endLine`, блоки, незакрытые блоки, CRLF/BOM),
  reparse-инвариант на всех фикстурах, fuzz-документы.
- T-024: `OrgDocumentReaderTest` (Path/InputStream/Reader/ленивые диапазоны, все фикстуры),
  `IncrementalReparseTest` (правки, границы, блоки, 612 случайных правок, perf-счётчик).
- Снапшот-тесты outline для каждого golden-файла (эталонный JSON/структура в репо) — T-023:
  `core/parser/src/test/resources/snapshots/*.snap`, обновление через
  `-DupdateSnapshots=true` (docs/13); `large.org` — инварианты формы.
- Fuzz-lite: случайные строки не должны кидать исключения.


## Clocking (T-052)

- `:core:editor/ClockEngine` пишет Org-формат `CLOCK: [YYYY-MM-DD Day HH:MM]`
  (английские сокращения дней, локальное время).
- Закрытие: всегда полным timestamp'ом `--[YYYY-MM-DD Day HH:MM]` (ред. T-276:
  `org-clock-sum`/clocktable понимают только два полных timestamp'а); legacy
  `--HH:MM` читается, но больше не пишется.
- `:LOGBOOK:` — последний drawer непосредственно под заголовком (после planning и
  PROPERTIES); существующий LOGBOOK переиспользуется.
- `totalTime` суммирует закрытые интервалы в поддереве; открытые и невалидные строки
  игнорируются. Drawers в парсере остаются непрозрачными — clock-строки разбираются
  только clock-слоем.

## Ссылки v2 (T-053)

- `OrgLinkParser` (`:core:parser`) разбирает `[[target]]` / `[[target][description]]`:
  позиции, схема (lowercase), target, description. Вложенные/экранированные скобки не
  поддерживаются; пустой target/незакрытая ссылка — текст.
- `LinkResolver` (`:core:io`) резолвит `file:` относительно текущего файла; `.`/`..`
  допустимы только внутри корня зеркала; absolute/`~`/`\`/выход за корень — отказ.
  `::NN` (Org 1-based) → 0-based; `::*Heading` — заголовок; ссылки без схемы — internal;
  `id:` отложен (OQ-015); внешние схемы — `External`, не открываются (ADR-0010).
- Парсер по-прежнему не извлекает ссылки в модель документа: разбор выполняется по
  требованию (UI/резолвер), документ остаётся неизменным.

## Редактирование свойств (T-051)

- `:core:editor/PropertiesEditor` читает/меняет drawer `:PROPERTIES:` поверх
  `EditorBuffer`: порядок «заголовок → planning → drawer», канонические строки для
  изменённых ключей, удаление последнего свойства вместе с drawer'ом.
- Multiline-значения не поддерживаются; ключи — без пробелов/двоеточий, `END`
  зарезервирован. Парсер (`PropertyParser`) остаётся источником чтения для модели.

## Rust-ядро (M15, ADR-0016)

Спека: [S-015](specs/S-015-rust-parser-core.md); реализация — cargo-workspace
`rust/org-parser`, связка с Kotlin через JNI (`NativeOrgParser`).

- **Сканер — источник семантики v1.** `scanner.rs` — прямой порт построчных
  правил этого документа (заголовки, TODO, планирование, свойства, drawers,
  src-блоки): значения и позиции совпадают с `:core:parser`.
- **Дерево решает структуру.** Грамматика `tree-sitter-org` вендорена
  (`vendor/tree-sitter-org`, milisims 1.3.3, MIT); CST даёт иерархию и базу
  инкрементального reparse (`Tree::edit`). Расхождения грамматики с моделью v1
  (planning без timestamp, незакрытые drawer'ы, символы тегов) закрывает
  сканер (ADR-0016 §2).
- **Mapping-слой** (`mapping.rs`) превращает CST в факты модели и сверяет их со
  сканером: расхождение — диагностика, а не падение.
- **Оракул общий:** golden-снапшоты `core/parser/src/test/resources/snapshots/`
  воспроизводятся Rust-ядром **побайтово**; прямой тест паритета
  (`RustParserParityTest`) сравнивает модели на всех 11 фикстурах.
- **Kotlin-парсер удалён** (ADR-0017): Rust — единственный источник модели,
  отката на Kotlin-движок нет. При недоступности `liborg_parser.so`
  приложение не падает: функции на модели отключаются с сообщением
  `error.parser.native`, `.org-файлы` не страдают (NFR-14 в редакции
  ADR-0017, OQ-028).
- **Wire-формат** — bincode (fixed-width LE): один JNI-вызов вместо тысяч; тот
  же формат используется кэшем разбора (ключ — хэш содержимого + версия
  формата).
