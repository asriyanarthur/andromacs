# T-022: Парсер v1: планирование, свойства, drawers, src-блоки

- **ID:** T-022
- **Статус:** done (JVM-тесты выполнены; Android не затрагивался)
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Расширение парсера до объёма v1: планирование, `:PROPERTIES:`, непрозрачные блоки и
модель документа с позициями строк.

## Что сделано (2026-10-29)

### Строковые парсеры (`:core:parser`)

- `PlanningParser.parse(line)` → `PlanningLine(kind: PlanningKind, value: String)`:
  `SCHEDULED`/`DEADLINE`/`CLOSED`, ключи **case-insensitive**, отступы допустимы,
  `value` — сырой текст с обрезанными краями (даты/sexp не интерпретируются).
  В строке разбирается только первый ключ; остаток — часть `value` (v1).
- `PropertyParser.parse(line)` → `PropertyEntry(key, value)`: `:KEY: value`, значения
  обрезаются по краям (Org выравнивает их пробелами — это форматирование, не значение),
  пустые значения допустимы, `:END:` свойством не считается.
- `DrawerParser.openName(line)` / `isClose(line)`: имя drawer (`:LOGBOOK:`), `:END:`
  case-insensitive; `:END:` никогда не «открывает» drawer.
- `SrcBlockParser.parseOpen(line)` → `SrcBlockOpen(language)` / `isClose(line)`:
  `#+BEGIN_SRC kotlin -n` → язык `kotlin`; без языка — `null`; `#+END_SRC`
  case-insensitive.

### Модель документа

- `Planning(scheduled, deadline, closed)` — сырые значения, `null` — ключа не было.
- `Block(startLine, endLine, kind: BlockKind)`; `BlockKind = DRAWER | SRC`.
- `Headline(level, title, todoKeyword, priority, tags, planning, properties,
  startLine, endLine, children)` — как в docs/06.
- `OrgDocument(path, lines, roots, blocks)` — добавлено `blocks` (T-022).

### `OrgParser`

- Построчный проход (Sequence/BufferedReader/Iterable), стек заголовков, дерево по
  уровням; файл не загружается целиком строкой.
- `endLine` **эксклюзивный**: строка следующего заголовка того же/меньшего уровня или
  `OrgDocument.lines` в EOF; `[startLine, endLine)` включает планирование, свойства и
  потомков.
- Планирование привязывается к ближайшему активному заголовку; первое значение каждого
  вида побеждает. Планирование до первого заголовка **игнорируется** (в модели нет
  document-level planning).
- `:PROPERTIES:` собирает map в ближайший заголовок (порядок ключей сохраняется,
  дубликат → последнее значение). Без заголовка — непрозрачный drawer. Незакрытый
  properties-блок закрывается на следующем заголовке, не «съедая» его.
- Drawers и src-блоки непрозрачны: внутри не распознаются заголовки/планирование/
  свойства. `:END:` вне drawer — обычный текст. Незакрытые блоки закрываются по EOF.
  Вложенность вне v1: первый `:END:`/`#+END_SRC` закрывает внешний блок.
- `Block` покрывает `[startLine, endLine)`; закрытая строка включена, `endLine` — на
  единицу после `:END:`/`#+END_SRC`; незакрытый блок — до `lines`. `:PROPERTIES:`
  тоже попадает в `blocks` как `DRAWER`.
- `reparse(doc, changedRange, lines)` — correctness-first v1: пересобирает outline из
  полного нового источника, поэтому всегда равен полному `parse`. `changedRange` пока
  подсказка; настоящий инкрементальный merge — T-024/perf. Отмечено в KDoc и docs/08.

### Тесты (JVM, выполнены)

- `PlanningParserTest` (2) — таблица, регистр, отступы, пустое значение, CRLF, «два ключа
  в строке», не-planning.
- `PropertyParserTest` (5) — выравнивание/trim, пустые значения, двоеточия в значении,
  Unicode, CRLF, `:END:`, не-свойства.
- `BlockParsersTest` (5) — drawer/`END`, имена/Unicode, src-язык, блок без языка,
  case-insensitive, CRLF.
- `OrgParserTest` (21) — дерево `simple.org`; точные `startLine`/`endLine` на
  `nested.org`; планирование `planning.org`; свойства и блоки `properties.org`;
  drawers/src `links-and-blocks.org`; незакрытые блоки; `:END:` вне drawer; вложенные
  открыватели; свойства без заголовка; пустые/дубликаты; CRLF/BOM/empty/no-final-newline;
  reader/iterable; 500 случайных документов (инварианты модели).
- `OrgParserReparseTest` (3) — reparse == полный разбор на всех 11 фикстурах и 5
  диапазонах, после добавления заголовка, при диапазоне вне документа.
- **Итог:** `:core:parser:test` — **60 тестов, 0 ошибок (10 классов)**, +36 к T-021.

## Acceptance criteria

- AC-1: `properties.org`, `planning.org`, `links-and-blocks.org` разбираются корректно —
  ✅ unit-ассерты на значения, позиции и блоки.
- AC-2: Незакрытые блоки до EOF не ломают разбор — ✅ unclosed properties/src/drawer
  тесты, `endLine == lines`.
- AC-3: `:END:` вне drawer — обычный текст — ✅ нет блока/свойств, заголовки не ломаются.

## Definition of done

- `./gradlew :core:io:test :core:parser:test` — ✅ 160 + 60 тестов, 0 ошибок.
- `./scripts/check.sh` — ✅ (скрипт уже обновлён: гоняет оба JVM-модуля; Android SKIP —
  нет SDK).
- docs/08, docs/06, T-022, STATE, BACKLOG, CHANGELOG, roadmap обновлены.
- Новых зависимостей/разрешений нет.

## Необходимые тесты

- unit: планирование/свойства/drawers/src + edge незакрытых блоков — ✅.
- Позиции `startLine`/`endLine` — ✅ на `nested.org` и синтетических деревьях.
- reparse-инвариант — ✅ на всех фикстурах.

## Риски

- `reparse` не инкрементальный (O(n)); корректность гарантирована, производительность —
  T-024/perf.
- Планирование/свойства привязываются по текущей верхушке стека: строка
  `SCHEDULED:`/`:PROPERTIES:` в середине body тоже будет принята (v1-эвристика).
- Непрозрачный незакрытый drawer «съедает» последующие заголовки до EOF — следствие
  требования «закрываются по EOF»; в фикстурах такой drawer только в конце файла.
- `Block` не хранит имя drawer/язык src (по модели T-022); язык доступен через
  `SrcBlockParser` (T-024 сможет расширить при необходимости).
- Наследование свойств, несколько planning-ключей в одной строке, вложенные блоки — вне v1.
- `#+TODO:` не применяется автоматически — конфиг передаёт вызывающий.

## Зависимости

От: T-021. На: T-023, T-024.

## Оценка сложности

M

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/*.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/*.kt`
- `docs/08-local-org-parser.md`, `docs/06-data-model.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: `PlanningParser`, `PropertyParser`, `DrawerParser`, `SrcBlockParser`, модели `OrgDocument`/`Headline`/`Planning`/`Block`, `OrgParser` (дерево, позиции, непрозрачные блоки) и correctness-first `reparse`; 60 JVM-тестов (36 новых). |
