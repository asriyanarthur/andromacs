# T-100: `OutlineFocus` — устойчивый якорь фокуса в `:core:parser`

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-100
- **Статус:** `done`
- **Milestone:** M17
- **Связь со спецификацией:** S-017 (FR-2, AC-1, TC-1, TC-2), amend S-012 FR-6

## Контекст

Сужение в outline (S-012) сейчас идентифицирует фокус **номером строки**
(`OutlineNarrowing.focusStartLine: Int?`). Это не переживает перезагрузку
документа: строки смещаются, и якорь указывает на другой заголовок (или ни на
какой). S-017 FR-2 требует устойчивого якоря, который пере-разрешается после
перезагрузки: заголовок + уровень + номер строки как подсказка.

Термин «поддерево» тут означает диапазон строк `[startLine, endLine)`
сфокусированного заголовка (модель `Headline`, exclusive `endLine` — docs/06).

## Описание работы

1. В `:core:parser` (файл рядом с `OutlineNarrowing.kt` или в нём) добавить
   якорь фокуса:
   ```kotlin
   data class OutlineFocus(
       val title: String,
       val level: Int,
       val startLine: Int,   // подсказка: где заголовок был в прошлый раз
   )
   ```
2. Добавить чистое разрешение якоря по дереву заголовков:
   - точное совпадение по `startLine` **и** заголовку **и** уровню → берём его;
   - иначе — ближайший заголовок с тем же `level` и `title` (при нескольких
     одинаковых — ближайший по `startLine`) → берём его;
   - иначе — якорь не разрешается (фокус сбрасывается).
   API: `fun resolveFocus(roots: List<Headline>, focus: OutlineFocus): Headline?`
   (возвращает заголовок, чтобы вызывающая сторона знала и `startLine`, и
   `endLine` диапазона).
3. Перевести `OutlineNarrowing` на якорь:
   - `focusStartLine: Int?` → `focus: OutlineFocus?`;
   - `narrow(roots)` внутри разрешает якорь через `resolveFocus` и, если он не
     разрешился, оставляет дерево без фокуса (как сейчас для неизвестной
     строки — S-012 edge cases);
   - `focused` = `focus != null` (запрос фокуса, даже если не разрешился).
4. Обновить использование в `:app` (`OutlineViewModel`, `OutlineScreen`):
   - `focusTo(headline)` / `toggleFocus(headline)` → строят `OutlineFocus` из
     заголовка;
   - `focusToStartLine(startLine)` / авто-фокус из `initialStartLine` (S-012
     FR-9) → находят заголовок по строке и строят якорь; если строки нет —
     ничего не делают (как сейчас);
   - баннер «Фокус: <заголовок>» берёт заголовок **из якоря** (без поиска по
     дереву) — так баннер корректен и до пере-разрешения.
5. Никаких новых зависимостей и модулей; логика — чистый JVM (ADR-0009).

## Обоснование выбора движка (ADR-0017 §4)

**Rust/нативно.** Семантика (поддерево = заголовок + диапазон строк) описана в
модели v1; операция обязана работать без Emacs (ADR-0005). Sidecar не
используется.

## Acceptance criteria

- AC-1: фокус хранится как якорь (заголовок + уровень + строка) и
  пере-разрешается после перезагрузки документа: совпадение по строке, затем
  ближайшее совпадение по заголовку, иначе сброс с пояснением (FR-2).
- TC-1 покрыт unit-тестами `:core:parser`: точное совпадение по строке;
  совпадение по заголовку после сдвига строк; два одинаковых заголовка →
  ближайший по строке-подсказке; нет совпадения → `null`.
- TC-2 покрыт: `narrow(roots)` с якорем даёт то же дерево, что прежний
  `focusStartLine` (паритет S-012); неразрешимый якорь → полное дерево;
  фильтр и фокус сочетаются как раньше (S-012 FR-4).
- Существующие тесты `:core:parser` и `:app` (VM/UI) переведены на новый API и
  зелёные; поведение outline для пользователя не изменилось.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md (если заметное), спека S-017 §11/§13 —
  при необходимости.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit `:core:parser`: `OutlineNarrowingTest` — новые кейсы разрешения якоря и
  паритета `narrow()`.
- unit `:app`: `OutlineViewModelTest` — `focusTo`/`toggleFocus`/`focusToStartLine`
  на новом API.
- JVM-прогон: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ./gradlew :core:parser:test`.

## Риски

- Смена публичного API `OutlineNarrowing` ломает вызывающий код (`:app`, тесты)
  → митигация: правка всех использований в этой же задаче; внешних
  потребителей API нет.
- Неоднозначные одинаковые заголовки → детерминированный выбор по строке-
  подсказке; при равных расстояниях — первый по порядку в дереве.

## Зависимости

- От: T-069 (S-012, модель narrowing). На: T-101, T-102, T-103.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/OutlineNarrowing.kt`
  (+ возможно новый `OutlineFocus.kt`)
- `core/parser/src/test/java/com/example/andromacs/core/parser/OutlineNarrowingTest.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`

## Ход выполнения

- [x] `OutlineFocus(title, level, startLine)` в `:core:parser` (новый `OutlineFocus.kt`).
- [x] `resolveFocus(roots, focus)` — точное совпадение по строке+заголовку+уровню;
  иначе ближайший по строке-подсказке заголовок с тем же `level`+`title` (при
  равном расстоянии — первый в порядке дерева); иначе `null`.
- [x] `OutlineNarrowing.focusStartLine: Int?` → `focus: OutlineFocus?`; `narrow(roots)`
  разрешает якорь сам, неразрешимый → полное дерево; `focused` = `focus != null`.
- [x] `:app`: `OutlineViewModel` строит якорь в `focusTo`/`toggleFocus`/
  `focusToStartLine`/авто-фокусе; `OutlineScreen` берёт заголовок баннера из якоря,
  подсветка строки — по пере-разрешённому якорю.
- [x] Тесты `:core:parser` (разрешение якоря + паритет `narrow()`) и `:app`
  (`OutlineViewModelTest`) переведены на новый API.
- [x] Верификация: `:core:parser:test` и `:app:testDebugUnitTest` — зелёные.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-11 | Создано (спека S-017 принята) |
| 2026-11-11 | Реализовано: `OutlineFocus` + `resolveFocus`, `OutlineNarrowing` на якоре, обновлены `:app` и тесты; статус `done` |
