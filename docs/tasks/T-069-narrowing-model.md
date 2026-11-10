# T-069: Чистая модель narrowing и фокуса на поддереве (`:core:parser`)

- **ID:** T-069
- **Статус:** `done`
- **Milestone:** M12
- **Связь со спецификацией:** S-012 (FR-1…FR-5, AC-1)

## Контекст

S-012 требует нативного сужения outline без Emacs. Сейчас в `:core:parser` есть только
`FoldingState`/`OutlineTree` (сворачивание) — фильтрации по критериям и ограничения
по поддереву нет. Логика должна быть чистой JVM (тесты идут без Android SDK, ADR-0009).

## Описание работы

1. Новый файл `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineNarrowing.kt`:
   - `data class OutlineFilter(todoKeywords: Set<String> = emptySet(), tags: Set<String> = emptySet(),
     priority: Char? = null, text: String? = null)` с `isActive` и `matches(headline: Headline): Boolean`:
     - группы критериев соединяются по AND, значения внутри группы — по OR;
     - `text` — регистронезависимая подстрока заголовка; пустая строка = ограничения нет;
     - TODO-ключевое слово и теги сравниваются точно (как в парсере);
     - `priority` — символ `A`/`B`/`C` (регистр — как в заголовке, сравнение без приведения).
   - `data class OutlineNarrowing(val filter: OutlineFilter = OutlineFilter(),
     val focusStartLine: Int? = null)` с `isActive`, `focused` и чистой функцией
     `narrow(roots: List<Headline>): List<Headline>`:
     - фокус: если задан `focusStartLine`, ищем заголовок с такой `startLine`; найден →
       дерево = этот заголовок и его потомки; не найден → дерево без изменений;
     - фильтр: узел остаётся, если сам совпал или у него есть оставшийся потомок
       (предки совпавших сохраняются); несовпавшие потомки совпавшего узла скрываются;
     - пустой фильтр → дерево без изменений (в том числе сохраняются все дети).
   - Порядок и структура узлов сохраняются; `Headline` не мутируется (новые узлы —
     копии с отфильтрованными `children`).
2. Покрытие тестами: `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineNarrowingTest.kt` —
   unit-тесты на фикстурах (`test-fixtures/org/`) и на синтетических деревьях.
3. Не трогать существующие `FoldingState`/`OutlineTree` — сужение применяется до folding.

## Acceptance criteria

- [x] AC-1: `OutlineFilter.matches` — TODO (OR), теги (OR), приоритет, текст (case-insensitive),
  AND между группами; пустой фильтр совпадает со всем.
- [x] AC-2: `narrow` с фильтром оставляет совпавшие заголовки и их предков, скрывает
  несовпавшие ветки; при отсутствии совпадений результат пуст.
- [x] AC-3: `narrow` с `focusStartLine` оставляет ровно поддерево фокус-заголовка; неизвестная
  строка → дерево без изменений.
- [x] AC-4: комбинация «фокус + фильтр» — фильтр применяется внутри поддерева.
- [x] AC-5: unit-тесты в `:core:parser` зелёные (`:core:parser:test`), без новых зависимостей.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Коммиты — Conventional Commits (см. docs/15-agent-workflow.md).

## Необходимые тесты

- unit (`:core:parser`): `OutlineNarrowingTest` — фильтр, prune, фокус, комбинация,
  пустые значения, неизвестная строка фокуса.

## Риски

- Неоднозначность «совпавший узел с несовпавшими детьми» → зафиксировано в S-012 FR-2
  (поведение `org-sparse-tree`).
- Расхождение с ожиданиями Orgzly (там focus и фильтр — разные экраны) → в UI фокус и
  фильтр складываются, но каждый включается отдельно.

## Зависимости

- От: S-004 (T-026 folding). На: T-070.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineNarrowing.kt` (новый),
  `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineNarrowingTest.kt` (новый),
  `docs/06-data-model.md`, `docs/specs/S-012-narrowing-and-subtree-focus.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Реализовано: `OutlineFilter` + `OutlineNarrowing.narrow` (фокус, prune, комбинация) в `OutlineNarrowing.kt`; `OutlineNarrowingTest` — 20 тестов. `:core:parser:test` — 196 тестов, 0 failures. Статус → `done`. STATE.md/BACKLOG.md/CHANGELOG.md — за primary. |
