# T-117: Модель ключевых слов TODO/DONE и её применение (S-021)

- **ID:** T-117
- **Статус:** `done`
- **Milestone:** M23
- **Связь со спецификацией:** S-021 (FR-1, FR-2, FR-3, FR-5, FR-6, FR-7)

## Контекст

Набор ключевых слов зашит в коде: `OrgParseConfig.DEFAULT_TODO_KEYWORDS`
(`TODO`, `DONE`, `NEXT`, `WAITING`), а завершённым считается только `DONE`
(`AgendaSelector`, `AgendaFilters`, `TodoBadges`). Пользователь хочет настраивать
свой workflow (Emacs-формат `org-todo-keywords`) и считать `CANCELLED` ещё одним
`DONE`. Спека: [S-021](../specs/S-021-todo-keywords-config.md).

## Описание работы

В `:core:parser` (чистый JVM, без Android):

1. **Новый файл** `core/parser/src/main/java/com/example/andromacs/core/parser/TodoKeywords.kt`:

   ```kotlin
   data class TodoKeywordSet(
       val active: List<String>,
       val done: List<String>,
   ) {
       val all: List<String> get() = active + done
       val parseConfig: OrgParseConfig get() = OrgParseConfig(all)
       fun isDone(keyword: String?): Boolean      // регистронезависимо
       fun isActive(keyword: String?): Boolean    // регистронезависимо
       fun contains(keyword: String?): Boolean
       companion object {
           val DEFAULT = TodoKeywordSet(
               active = listOf("TODO", "NEXT", "WAITING"),
               done = listOf("DONE", "CANCELLED"),
           )
       }
   }
   ```

   Валидация в `init`: слова непустые, без пробелов, без повторов (внутри своего
   списка и между списками), списки без пустых элементов.

2. **Разбор/формат/валидация** — объект `TodoKeywordSpec`:

   - `parse(text: String): TodoKeywordParseResult` — где результат:
     `Ok(set)` либо `Error(reason: TodoKeywordError)`; причины (enum):
     `EMPTY`, `NO_ACTIVE_KEYWORDS`, `DUPLICATE`, `WHITESPACE_IN_KEYWORD`,
     `TOO_LONG`;
   - формат Emacs: `|` — разделитель активных и завершённых (несколько `|` —
     как один); fast-access суффиксы `TODO(t)`, `DONE(d!)`, `WAITING(w@/!)`
     отбрасываются (как в существующем `OrgTodoKeywords.fromLine`);
   - `format(set: TodoKeywordSet): String` — канонический вид:
     `TODO NEXT WAITING | DONE CANCELLED`;
   - `fromTextOrDefault(text: String?): TodoKeywordSet` — разбор с откатом на
     `DEFAULT` при ошибке/пустом значении (используется приложением);
   - максимальная длина строки — 200 символов.

3. **Повестка** (`AgendaSelection.kt`): `AgendaSelector.select(rows, today,
   weekEnd, keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT)`; кандидат —
   строка с ключевым словом, **не** входящим в завершённые (регистронезависимо);
   неизвестные слова (не входят ни в один список) — активные.

4. **Чипы фильтра** (`AgendaFilter.kt`): `AgendaFilters.availableTodoKeywords(groups,
   keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT)` — скрывает завершённые
   слова.

5. **Бейджи** (`OutlinePresentation.kt`): `TodoBadges.badgeOf(keyword: String?,
   keywords: TodoKeywordSet = TodoKeywordSet.DEFAULT)` — любое завершённое слово
   (`DONE`, `CANCELLED`, …) → `TodoBadge.DONE`; `TODO`/`NEXT`/`WAITING` — как
   раньше; остальное — `OTHER`; `null` → `null`.

## Acceptance criteria

- AC-1: `TodoKeywordSet.DEFAULT` — активные `TODO NEXT WAITING`, завершённые
  `DONE CANCELLED CANCEL`.
- AC-2: разбор `TODO NEXT WAITING | DONE CANCELLED` даёт активные
  `TODO NEXT WAITING` и завершённые `DONE CANCELLED`; `format` возвращает ту же
  строку.
- AC-3: fast-access суффиксы отбрасываются: `TODO(t) NEXT(n) | DONE(d!)` →
  активные `TODO NEXT`, завершённые `DONE`.
- AC-4: ошибки разбора различаются (`EMPTY`, `NO_ACTIVE_KEYWORDS`, `DUPLICATE`,
  `TOO_LONG`).
- AC-5: `AgendaSelector` исключает `CANCELLED` по умолчанию; со своим набором
  исключает своё завершённое слово; неизвестное слово остаётся активным.
- AC-6: `TodoBadges.badgeOf("CANCELLED")` → `TodoBadge.DONE`;
  `badgeOf("PROJ")` → `OTHER`; `badgeOf(null)` → `null`.
- AC-7: существующие тесты не сломаны (сигнатуры расширены значениями по
  умолчанию).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.

## Необходимые тесты

- unit (`:core:parser`): `TodoKeywordSetTest` (модель, валидация, разбор, формат,
  ошибки), дополнения в `AgendaSelectionTest` (исключение `CANCELLED`, свой
  набор, неизвестное слово), `TodoBadgesTest` (`CANCELLED` → `DONE`).

## Риски

- Расширение сигнатур ломает вызовы → все новые параметры со значением по
  умолчанию (`TodoKeywordSet.DEFAULT`), поведение по умолчанию совпадает с
  сегодняшним, кроме `CANCELLED` (это и нужно по запросу).

## Зависимости

- От: S-004 (модель документа), S-007 (повестка).
- На: T-118 (разбор с учётом набора), T-119, T-120.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/TodoKeywords.kt` (новый)
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaSelection.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/AgendaFilter.kt`
- `core/parser/src/main/java/com/example/andromacs/core/parser/OutlinePresentation.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/TodoKeywordSetTest.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/AgendaSelectionTest.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/TodoBadgesTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано |
| 2026-11-13 | **Сделано:** `TodoKeywords.kt` (`TodoKeywordSet`, `TodoKeywordSpec`, `TodoKeywordError`, `TodoKeywordParseResult`); `AgendaSelector.select(..., keywords)`, `AgendaFilters.availableTodoKeywords(..., keywords)`, `TodoBadges.badgeOf(keyword, keywords)`. Тесты: `TodoKeywordSetTest` (11), правки `AgendaSelectionTest`, `AgendaFilterTest`, `TodoBadgesTest`. Ключ кэша разбора с набором — в T-118. |
