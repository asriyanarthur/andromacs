# T-197: `:core:parser` — чистая модель выделения строк outline

- **ID:** T-197
- **Статус:** `done` (2026-11-15)
- **Milestone:** M43
- **Связь со спецификацией:** S-036 (FR-B3/B5, FR-C3, TC-1…TC-3)

## Контекст

S-036 убирает шеврон из строк outline и вводит Emacs-подобное управление:
выбранная строка (аналог point) + `Tab` (свёртка выбранного поддерева) +
`Shift+Tab` (глобальный цикл). Логика должна жить в чистом ядре (ADR-0009),
VM и UI приходят в T-198/T-199.

Существует: `core/parser/src/main/java/com/example/andromacs/core/parser/OutlinePresentation.kt`
(`OutlineEntry(headline, hasChildren)`, `OutlineTree.flatten(roots, collapsed)`),
`FoldingState.kt` (`collapsed: Set<FoldingKey>`, `toggle`, `collapseAll(document)`,
`expandAll()`, приватный `flattenParents`).

## Описание работы

1. Новый файл `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineSelection.kt`:

   ```kotlin
   /** Чистая модель «выбранной строки» outline (S-036 FR-B). */
   object OutlineSelection {

       /**
        * Перемещение на [delta] (±1 и больше) по видимым строкам.
        * Если selectedLine не в entries — сначала resolveVisible.
        * На границах остаётся на месте (не циклится). Пустой список → null.
        */
       fun move(entries: List<OutlineEntry>, selectedLine: Int?, delta: Int): Int?

       /**
        * Переразрешение выделения, когда строка скрылась (FR-B5):
        * - selectedLine виден в entries → он же;
        * - иначе ближайший видимый ПРЕДОК (по дереву [roots]: цепочка
        *   parent→child, первый из предков, чей startLine есть в entries);
        * - иначе первая видимая строка; пустой entries → null.
        */
       fun resolveVisible(roots: List<Headline>, entries: List<OutlineEntry>, selectedLine: Int?): Int?

       /** Начальное выделение (FR-B2): точный initialStartLine, иначе первая
        * строка с startLine >= initialStartLine, иначе первая; null → первая. */
       fun initial(entries: List<OutlineEntry>, initialStartLine: Int?): Int?
   }
   ```

   `resolveVisible` ищет заголовок с `startLine == selectedLine` в дереве
   `roots` вместе с цепочкой предков (рекурсивный обход с аккумуляцией пути).
2. В `FoldingState` (файл `FoldingState.kt`) добавить:

   ```kotlin
   /** Все заголовки с детьми свёрнуты — для глобального цикла S-036 FR-C3. */
   fun allParentsCollapsed(document: OrgDocument): Boolean
   ```

   Реализация: `flattenParents` по roots → каждая `FoldingKey.of(h)` ∈ collapsed
   (пустое множество родителей → true).
3. Тесты `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineSelectionTest.kt`
   (новый) и дополнение `FoldingStateTest.kt`.

## Acceptance criteria

- AC-1: `move` — вниз/вверх по видимым строкам, остановка на первой/последней,
  null при пустом entries, корректен при selectedLine=null (→ первая при delta>0?
  НЕ ЦИКЛИТСЯ: null → `initial`-строка, зафиксируй поведением в тесте).
- AC-2: `resolveVisible` — скрытая свёрткой строка → ближайший видимый предок;
  нет видимых предков → первая видимая; видимая → без изменений.
- AC-3: `initial` — точное совпадение / первое >= / первая строка / null.
- AC-4: `allParentsCollapsed` — true только когда все родители свёрнуты;
  документ без заголовков с детьми → true.
- AC-5: TC-1…TC-3 спеки покрыты; `:core:parser:test` зелёный.

## Definition of done

- AC выполнены; `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:parser:test` зелёный.
- Обновлены: этот файл (статус/история), CHANGELOG.md (строка Unreleased).
- Коммит: `feat(parser): чистая модель выделения outline (S-036, T-197)`.

## Необходимые тесты

- JVM unit (`:core:parser:test`): OutlineSelectionTest (≥8 кейсов), FoldingStateTest (+2 кейса).

## Риски

- Обход дерева в `resolveVisible` на больших файлах → вызывается только при
  изменении folding/narrowing/rows, O(n) приемлемо (NFR-3).

## Зависимости

- От: —; на: T-198 (VM), T-199 (UI).

## Оценка сложности

S

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineSelection.kt` (новый)
- `core/parser/src/main/java/com/example/andromacs/core/parser/FoldingState.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineSelectionTest.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/FoldingStateTest.kt`

## Запреты

- Не трогать `app/` (VM/UI — задачи T-198/T-199).
- Не менять существующие сигнатуры `OutlineTree`/`FoldingState` (только добавления).
- Не запускать E2E/Maestro/эмулятор; демоны Gradle после прогона остановить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано (executor): `OutlineSelection` (`move`/`resolveVisible`/`initial`), `FoldingState.allParentsCollapsed`, тесты `OutlineSelectionTest` (15) и +2 кейса в `FoldingStateTest`; `:core:parser:test` — 304 теста, 0 падений. Статус → `done`. |
