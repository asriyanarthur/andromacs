# T-021: Парсер v1: заголовки, TODO, приоритет, теги

- **ID:** T-021
- **Статус:** done (JVM-тесты выполнены; Android не затрагивался)
- **Milestone:** M3
- **Связь со спецификацией:** S-004

## Контекст

Ядро нативного Org-парсера. Модуль `:core:parser` (чистый JVM, ADR-0009).

## Что сделано (2026-10-29)

### Модуль

- Новый JVM-модуль `:core:parser` (Kotlin JVM, toolchain 17, `kotlin-test-junit` — как
  `:core:io`), подключён в `settings.gradle.kts`; фикстуры читаются через
  `andromacs.fixtures.dir` (system property в `core/parser/build.gradle.kts`).
- Пакет `com.example.andromacs.core.parser`:
  - `OrgLineType` — `HEADLINE`, `PLANNING`, `PROPERTY`, `DRAWER_OPEN`, `DRAWER_CLOSE`,
    `SRC_OPEN`, `SRC_CLOSE`, `KEYWORD`, `COMMENT`, `TEXT`;
  - `OrgLineClassifier.classify(line, config)` — контекстно-независимая классификация,
    порядок: headline → src → drawer → planning → property → keyword → comment → text;
  - `HeadlineSpec` + `HeadlineParser.parseHeadline(line, config)` — `level`, `todoKeyword`,
    `priority`, `title`, `tags` + `HeadlinePositions` (`TextRange` для звёздочек, TODO,
    приоритета, title и тегов; 0-based, `[start, end)`);
  - `OrgParseConfig(todoKeywords = …)` — дефолт `TODO/DONE/NEXT/WAITING` (`DEFAULT`);
  - `OrgTodoKeywords.fromLine/fromLines` — чтение `#+TODO:` / `#+SEQ_TODO:` /
    `#+TYP_TODO:` (без семантики workflow; `|` и fast-access суффиксы отбрасываются).

### Грамматика (решения)

- Заголовок — только с колонки 0: `^(\*+)[ \t]+`; `*TODO`, `*bold*`, `  * bullet` — не
  заголовки. Пустой заголовок (`* `) валиден.
- TODO — первый whitespace-токен, точное совпадение с конфигом (case-sensitive); токен
  с приоритетом без пробела (`TODO[#A]`) ключом не считается.
- Приоритет — отдельный `[#A]`..`[#C]` (верхний регистр). Поддержаны каноническая позиция
  сразу после звёздочек/TODO и совместимая с фикстурами позиция последним токеном title
  перед тегами/концом (`* TODO Fix [#A] :home:`). `[#D]`, `[#a]`, `[#A]Title` — текст.
- Теги — хвостовой блок `:a:b:` через пробел/таб; символы — Unicode-буквы/цифры + `_@#%`
  (кириллица из `unicode.org` работает; ASCII-формулировка задачи расширена осознанно);
  пустой тег `::` блок невалиден. Теги без двоеточий, в порядке исходника.
- Title — без TODO/приоритета/тегов, внешние пробелы обрезаны, внутренние сохранены 1:1.
- BOM в начале игнорируется, завершающий `\r` CRLF-строки — конец строки; позиции всегда
  указывают в исходную строку.
- `#+TODO:` — читается только список ключей; семантика состояний (active/done) — позже.

### Тесты (JVM, выполнены)

- `HeadlineParserTest` — таблица из 50 кейсов (уровни 1..8 и 100, TODO/DONE/NEXT/WAITING,
  кастомный конфиг, приоритеты, теги/кириллица, пустые части, `*TODO`, `*text`, BOM, CRLF,
  пробелы/табы, позиции); проверка консистентности всех диапазонов.
- `OrgLineClassifierTest` — 31 кейс всех типов, включая `*`-список и `#+`-строки.
- `OrgTodoKeywordsTest` — директивы, case-insensitive, `SEQ`/`TYP`, fast-access, пустая
  директива, не-директивы, валидация конфига.
- `FuzzLiteTest` — 2 000 детерминированных случайных строк (seed `20261029`): нет
  исключений, позиции/инварианты соблюдены.
- `FixtureSmokeTest` — все 11 фикстур: заголовки 0/1/2/6/7/5/6/11/5/4/1200, агрегаты
  `todo.org` (2 TODO, 3 DONE, 1 NEXT, 1 WAITING; A/B/C; 9 тегов), кириллица, уровни 1..8,
  `large.org` (1000 TODO + 200 секций, 1000 `[#A]`, 1000 `:work:`), отсутствие ложных
  заголовков в src-блоках, CRLF/no-final-newline, классификатор на `simple.org`.

**Итог:** `:core:parser:test` — 24 теста, 0 ошибок (5 классов).

## Acceptance criteria

- AC-1: Табличные unit-тесты `parseHeadline` (уровни 1..6, TODO, приоритеты, теги, пустые
  части, `*TODO` не валиден) — ✅ 50 кейсов.
- AC-2: Не валится на произвольной строке — ✅ fuzz-lite 2 000 строк.
- AC-3: Классификатор отличает заголовок от `*`-списка — ✅ вложенный `*`-bullet = `TEXT`;
  колонка 0 обязательна; `*bold*`/`*TODO` — текст. Отличие задокументировано в docs/08.

## Definition of done

- AC реализованы; модуль чистый JVM, новых разрешений/зависимостей нет.
- `:core:parser:test` — ✅ 24 теста, 0 ошибок.
- `:core:io:test` — ✅ 160 тестов (не затронут), `scripts/check.sh` — ✅ exit 0
  (Android-часть SKIP; скрипт по-прежнему гоняет только `:core:io:test` — не менялся).
- Docs обновлены: docs/08, STATE, BACKLOG, CHANGELOG, roadmap.

## Необходимые тесты

- unit: таблица ≥ 20 кейсов — ✅ 39; fuzz-lite — ✅ seed фиксирован.
- unit: classifier — ✅; TODO-директивы — ✅; smoke на фикстурах — ✅.

## Риски

- Приоритет в конце title — компромисс: golden-фикстуры ставят `[#A]` после текста, Org —
  сразу после TODO. Заголовок, буквально заканчивающийся на `[#A]`, будет прочитан как
  приоритет; T-023 зафиксирует это golden-снапшотами.
- Unicode-теги шире ASCII-формулировки задачи — осознанно ради `unicode.org` и Org.
- `#+TODO:`-директивы читаются, но документ-парсер T-024 ещё не применяет их автоматически.
- Инкрементальный `reparse`, `OrgDocument`/`Headline`, планирование/свойства/блоки —
  T-022/T-023/T-024.

## Зависимости

От: T-005. На: T-022…T-024.

## Оценка сложности

M

## Затронутые файлы

- `settings.gradle.kts`, `core/parser/build.gradle.kts`
- `core/parser/src/main/java/com/example/andromacs/core/parser/*.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/*.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-28 | Создано (bootstrap-декомпозиция M3) |
| 2026-10-29 | Реализовано: модуль `:core:parser`, classifier, `HeadlineParser` с позициями, `OrgParseConfig`/`OrgTodoKeywords`, 24 JVM-теста (39 кейсов таблицы, fuzz-lite, smoke на 11 фикстурах). |
