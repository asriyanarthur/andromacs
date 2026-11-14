# T-167: OrgFaceScanner — чистый сканер org-лиц (`:core:parser`)

- **ID:** T-167
- **Статус:** `done` (2026-11-15 — `OrgFace.kt` (26 лиц) + `OrgFaceScanner.kt`
  (673 стр., автомат block/drawer/properties, ручной inline-скан без regex —
  ReDoS исключён, DoS-guard `MAX_EMPHASIS_BODY=2000`) + 41 тест;
  `:core:parser:test` 259/0; отклонения от Org задокументированы в KDoc:
  `_underline_` border-правила, emphasis в пределах строки, HEADING-спаны
  сегментами (инвариант непересечения), LINK покрывает конструкцию целиком)
- **Milestone:** M38
- **Связь со спецификацией:** [S-030](../specs/S-030-org-faces-and-highlighting.md) FR-A (§5.1), edge cases §8

## Контекст

Подсветка редактора и outline строится на одном чистом сканере (вариант E1,
решение пользователя). Модуль `:core:parser` — чистый JVM (ADR-0009), там уже
живут `SearchHighlighter`, `OrgLink`/`OrgLinkParser`, `TodoKeywordSet`.
Android/Compose-зависимости запрещены.

## Описание работы

1. Новый файл `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFace.kt`:
   ```kotlin
   enum class OrgFace {
       HEADING, TODO_KEYWORD, DONE_KEYWORD, TAGS, TIMESTAMP, SPECIAL_KEYWORD,
       LINK, COMMENT, META_LINE, DRAWER, BLOCK_DELIM, BLOCK_BODY, CODE,
       VERBATIM, LIST_BULLET, PRIORITY, BOLD, ITALIC, UNDERLINE, STRIKE,
       // UI-only лица (сканер их не выдаёт; палитра S-030/S-031 использует):
       HEADLINE_DONE, WARNING, SCHED, UPCOMING_DEADLINE, AGENDA_STRUCTURE,
   }

   data class OrgFaceSpan(val start: Int, val end: Int, val face: OrgFace, val level: Int = 0)
   data class OrgInlineLink(val start: Int, val end: Int, val target: String)
   ```
2. Новый файл `OrgFaceScanner.kt` (object):
   - `fun scanBlock(lines: List<String>, todoKeywords: TodoKeywordSet = TodoKeywordSet.DEFAULT): List<OrgFaceSpan>`
     — текст мысленно `lines.joinToString("\n")`; построчный автомат
     (block/drawer/properties-состояния) по S-030 FR-A2/FR-A3; быстрый путь по
     первому значимому символу; planning-ключи регистронезависимы.
   - `fun scanInline(text: String): List<OrgFaceSpan>` — emphasis/ссылки/
     таймстампы по FR-A4 (правила границ Org; маркеры в спан не входят;
     без вложенности).
   - `fun links(text: String): List<OrgInlineLink>` — targets для кликабельных
     ссылок (`[[t][label]]`, `[[t]]`, `<http…>`, голый http(s)).
3. Тесты `core/parser/src/test/java/com/example/andromacs/core/parser/OrgFaceScannerTest.kt`:
   минимум 25 кейсов — все типы строк FR-A3, все emphasis FR-A4, ссылки/
   таймстампы, состояния блоков (закрытый/незакрытый), drawer, edge cases §8
   (незакрытый emphasis, `*bold*` как вся строка — НЕ заголовок, уровень >8,
   пустой вход, CRLF), инварианты FR-A5 + fuzz (500 случайных строк,
   детерминизм, отсутствие пересечений, < 100 мс).

## Acceptance criteria

- AC-1: `:core:parser:test` — 0 failures, ≥ 25 новых тестов.
- AC-2: API точно как в п.1 (контракт для T-168/T-169/T-170).
- AC-3: нет Android/Compose-импортов; существующие тесты модуля не сломаны.
- AC-4: fuzz-инварианты: спаны не пересекаются, offsets в пределах, без
  исключений на любом входе.

## Definition of done

- AC-1…AC-4; статус `done`; коммит — primary.

## Риски

- ReDoS в emphasis-регулярках: использовать явные классы границ
  (`(^|[\s(\[{<'"])` / `($|[\s)\]}'".,;:!?\\-])`) и ленивые кванторы; fuzz обязателен.
- Правила Org для `_underline_` (word-boundary) — приблизить, задокументировать
  отклонения в KDoc.

## Зависимости

- От: — (независима, параллельно с T-165); на: T-168, T-169, T-170, T-173.

## Оценка сложности

L

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFace.kt` (новый)
- `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFaceScanner.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/OrgFaceScannerTest.kt` (новый)

## Проверка

```bash
cd /Users/asriyanarthur/andromacs
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:parser:test
```

## Запреты

- Не коммитить. Не трогать UI/Rust/существующие файлы модуля (только новые).
  Не запускать `scripts/check.sh` (достаточно `:core:parser:test`).
