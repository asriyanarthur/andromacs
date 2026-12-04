# T-297: OrgTagsExclusion — модель списка не наследуемых тегов (S-054 FR-1)

- **ID:** T-297
- **Статус:** `done`
- **Milestone / связь:** M73 / [S-054](../specs/S-054-tags-exclude-from-inheritance.md) FR-1
- **Движок:** `Rust/нативно` (чистая JVM-модель org-синтаксиса, без Android и
  без движка; семантика наследования применяется движком в T-299 — R-ENGINE)

## Цель

Чистые функции разбора/валидации/форматирования списка тегов
`org-tags-exclude-from-inheritance` (строка через пробел) — основа настройки
S-054 и валидации wire-параметров T-298.

## Файлы

- NEW `core/parser/src/main/java/com/example/andromacs/core/parser/OrgTagsExclusion.kt`
- NEW `core/parser/src/test/java/com/example/andromacs/core/parser/OrgTagsExclusionTest.kt`
- Запрещено: всё остальное (включая `TodoKeywords.kt` — только образец паттерна).

## Контракт

Паттерн — `TodoKeywordSpec` (`core/parser/.../TodoKeywords.kt:139`), но с
другой семантикой пустого значения (S-054 FR-2: пустой список валиден):

- `object OrgTagsExclusion`:
  - `val DEFAULT: List<String> = listOf("ARCHIVE")` — дефолт org;
  - `const val MAX_LENGTH: Int = 200` — защитная граница строки;
  - `fun isValidTag(tag: String): Boolean` — `Regex("^[\\p{L}\\p{N}_@#%]+$")`
    (org-tag-re; кириллица допустима);
  - `fun parse(text: String): TagsExclusionParseResult`:
    - trim + split по `\s+`; пустая/blank строка → `Ok(emptyList())`;
    - длина > MAX_LENGTH → `Error(TOO_LONG)`;
    - любой токен не проходит `isValidTag` → `Error(INVALID_CHAR)`;
    - дубликаты схлопываются с сохранением порядка первого вхождения (НЕ ошибка);
    - регистр сохраняется;
  - `fun fromStorageOrDefault(text: String?): List<String>`:
    `null` → DEFAULT; blank → emptyList; иначе parse, при ошибке → DEFAULT
    (защитный fallback, как `TodoKeywordSpec.fromTextOrDefault`);
  - `fun format(tags: List<String>): String` — `joinToString(" ")`.
- `enum class TagsExclusionError { INVALID_CHAR, TOO_LONG }`
- `sealed interface TagsExclusionParseResult { Ok(tags); Error(reason) }`
- Никаких Android-зависимостей (ADR-0009).

## AC

- AC-1: `parse("ARCHIVE project")` → `Ok(["ARCHIVE","project"])`;
  `parse("")`/`parse("   ")` → `Ok([])`; `parse("a a b")` → `Ok(["a","b"])`.
- AC-2: `parse("bad:tag")`, `parse("a+b")`, `parse("a|b")`, `parse("{x}")`
  → `Error(INVALID_CHAR)`; строка длиннее 200 символов → `Error(TOO_LONG)`.
- AC-3: `fromStorageOrDefault(null)` → `["ARCHIVE"]`;
  `fromStorageOrDefault("")` → `[]`; `fromStorageOrDefault("дом работа")` →
  `["дом","работа"]`; невалидное значение → DEFAULT.
- AC-4: `isValidTag` принимает `_@#%`, буквы (включая кириллицу), цифры;
  отклоняет `:`, пробел, `+ - | { }`, пустую строку.
- AC-5: `:core:parser:test` зелёный (существующие тесты не сломаны).

## Проверки

- `. scripts/env.sh && ./gradlew :core:parser:test`
- НЕ запускать: полный check.sh, connected, Maestro (быстрый режим, docs/15).

## Dogfood

Не применимо (модель без UI; деплой — T-301).

## Запреты

- Не менять `TodoKeywordSpec`/другие файлы модуля; не добавлять зависимости.
- Не менять wire-контракт и спеки (R-DISCIPLINE).

## История

| Дата | Что |
|---|---|
| 2026-12-04 | Создано (S-054 accepted; исполнитель — deepseek 4.1 flash, selectel, по решению владельца) |
| 2026-12-04 | Реализовано (круг 1): `OrgTagsExclusion` + `OrgTagsExclusionTest` (12 тестов). `:core:parser:test` зелёный (BUILD SUCCESSFUL, весь модуль). Других файлов не тронуто. |

## Проверки (факт)

- `. scripts/env.sh && ./gradlew :core:parser:test` — BUILD SUCCESSFUL;
  `OrgTagsExclusionTest` — 12 тестов, 0 падений; остальные тесты модуля не
  сломаны (задача `:core:parser:test` — up-to-date после прогона класса,
  затем полный прогон модуля — зелёный).
- Круги: 1; deepseek 4.1 flash (selectel).

## Самопроверка по AC (R-REVIEW)

- AC-1: `parses tags separated by whitespace` (accepted/expected `Ok(["ARCHIVE","project"])`), `empty and blank strings are a valid empty list`, `duplicates collapse keeping the first occurrence` — `OrgTagsExclusionTest`.
- AC-2: `invalid characters are rejected` (`bad:tag`, `a+b`, `a|b`, `{x}` → `Error(INVALID_CHAR)`), `too long strings are rejected` (>200 → `Error(TOO_LONG)`).
- AC-3: `fromStorageOrDefault distinguishes null from empty` (null → DEFAULT, "" → [], кириллица, невалидное → DEFAULT).
- AC-4: `isValidTag accepts org tag characters` / `isValidTag rejects forbidden input` (`_@#%`, кириллица, цифры; `:`, пробел, `+ - | { }`, пустая строка).
- AC-5: `:core:parser:test` — BUILD SUCCESSFUL (весь модуль).

Отклонений от контракта нет: созданы ровно 2 файла из раздела «Файлы».
