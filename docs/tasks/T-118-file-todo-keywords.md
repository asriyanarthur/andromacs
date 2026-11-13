# T-118: `#+TODO:` файла и ключ кэша разбора (S-021)

- **ID:** T-118
- **Статус:** `done`
- **Milestone:** M23
- **Связь со спецификацией:** S-021 (FR-4, FR-9, FR-10)

## Контекст

`OrgTodoKeywords.fromLine` уже читает строки `#+TODO:`/`#+SEQ_TODO:`/`#+TYP_TODO:`,
но набор из них **теряется**: разделитель `|` отбрасывается, а сам набор нигде не
применяется. Кэш разбора (S-015) ключуется только хешем содержимого — при смене
набора ключевых слов кэш вернёт документ, разобранный по старым правилам.

Спека: [S-021](../specs/S-021-todo-keywords-config.md).

## Описание работы

В `:core:parser`:

1. **`OrgTodoKeywords.keywordSetFromLine(line: String): TodoKeywordSet?`** — набор
   ключевых слов из строки директивы (`#+TODO:`, `#+SEQ_TODO:`, `#+TYP_TODO:`,
   регистронезависимо). Использует разбор Emacs-формата из T-117:
   - `|` — разделитель активных и завершённых; без `|` все слова активные;
   - fast-access суффиксы отбрасываются;
   - `null`, когда строка не директива; пустой результат — когда директива без
     слов (тогда набор = пустой активный список, файл трактуется как «без
     ключевых слов» — набор пустой).
2. **Приоритет наборов:** `#+TODO:` файла → набор из настройки (передаётся
   параметром) → `TodoKeywordSet.DEFAULT`.
   Реализация — чистая функция в `:core:parser`, например
   `OrgTodoKeywords.effectiveSet(fileSet: TodoKeywordSet?, configured: TodoKeywordSet):
   TodoKeywordSet`.
3. **Применение при разборе:** `OrgDocumentReader.read(input, path, config)`,
   `read(reader, …)` и `readCached(…)` — перед разбором определить набор файла
   по тексту документа (одним проходом по строкам, директива ищется до конца
   файла, но обычно — в первых строках) и передать в движок
   `OrgParseConfig(todoKeywords = effective.all)`.
   `read(path: Path, …)` (через Rust `parse_file`) — тот же порядок: файл
   читается для поиска директивы (первые строки), затем разбирается движком.
4. **Ключ кэша разбора:** `RustParseCache.hashOf(content, todoKeywords)` — в хеш
   входит и набор ключевых слов (например, `SHA-256(содержимое + "\n" +
   список слов)`); `RustOrgParserEngine.parseCached` использует новый хеш.
   Смена набора → промах кэша → переразбор (тот же бюджет, что обычное
   открытие файла).

## Acceptance criteria

- AC-1: `#+TODO: TODO NEXT | DONE CANCELLED` → активные `TODO NEXT`,
  завершённые `DONE CANCELLED`.
- AC-2: `#+TODO: TODO NEXT` (без `|`) → все слова активные, завершённых нет.
- AC-3: директива файла **важнее** набора из настройки; без директивы —
  набор из настройки; без настройки — `DEFAULT`.
- AC-4: документ с `#+TODO:` разбирается с ключевым словом из директивы
  (`* SHIPPED X` → `todoKeyword = "SHIPPED"`), а незнакомое слово ключевым не
  считается.
- AC-5: хеш кэша разбора меняется при смене набора ключевых слов (промах →
  переразбор) и не меняется при том же наборе.
- AC-6: `#+SEQ_TODO:`/`#+TYP_TODO:` — как `#+TODO:`; не-директива → `null`.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.

## Необходимые тесты

- unit (`:core:parser`): `OrgTodoKeywordsTest` (набор из директивы, без `|`,
  fast-access, приоритет), тест кэша (разные наборы → разные хеши; одинаковые →
  одинаковые), тест разбора документа с `#+TODO:` (через
  `RustOrgParserEngine`, если нативная библиотека доступна, иначе — честный
  пропуск, как в существующих тестах парсера).

## Риски

- Двойное чтение файла в `read(path)` (поиск директивы + разбор) → директиву
  ищем только в первых 200 строках, файл уже малый; для больших файлов цена
  одного лишнего открытия приемлема (ADR-0014: эмулятор — не эталон).

## Зависимости

- От: T-117 (модель и разбор Emacs-формата).
- На: T-120 (проводка настройки в приложении).

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgParseConfig.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgDocumentReader.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgParserEngine.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/OrgTodoKeywordsTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано |
| 2026-11-13 | **Сделано:** `OrgTodoKeywords.keywordSetFromLine/effectiveSet`; `OrgDocumentReader.read/readCached` принимают `TodoKeywordSet` и применяют набор файла (`#+TODO:` важнее настроенного); `RustParseCache.hashOf(content, todoKeywords)` — набор в ключе кэша. Тесты: `OrgTodoKeywordsTest` (+4), `TodoKeywordSetTest` (ключ кэша). Риск «двойного чтения» снят: `read(path)` читает файл один раз в Kotlin и разбирает сам (движок `parseFile` остался для прямых вызовов). |
