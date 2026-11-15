# T-182: Грань OrgFace.TABLE — сканер + палитра

- **ID:** T-182
- **Статус:** `done` (2026-11-15)
- **Milestone:** M40
- **Связь со спецификацией:** [S-033](../specs/S-033-outline-raw-view-and-org-tables.md)
  FR-C1, FR-C2, TC-6, TC-7, edge case 10

## Цель

Строки org-таблиц подсвечиваются гранью `TABLE` везде, где работает
`OrgFaceScanner.scanBlock` (редактор и будущая сырая строка outline). Палитра
`OrgFaces` получает цвет `table` (light/dark как в Emacs `org-table`).

## Файлы

1. `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFace.kt`
   — добавить элемент `TABLE` (KDoc в стиле соседних; разместить после
   `VERBATIM`, до `LIST_BULLET`).
2. `core/parser/src/main/java/com/example/andromacs/core/parser/OrgFaceScanner.kt`
   — в `scanBlock`, ветка `else -> scanNormalLine(...)`: ПЕРЕД обычным
   разбором строки проверить «строка таблицы» (`line.trimStart().startsWith("|")`)
   → один span `TABLE` на всю строку, `scanInline`/`scanNormalLine` для неё
   НЕ вызывать. Приоритет состояний сохраняется: `blockDepth > 0` и
   `drawer.open` обрабатываются раньше (таблица внутри src-блока → BLOCK_BODY,
   внутри drawer → как сейчас).
3. `app/src/main/java/com/example/andromacs/ui/theme/OrgFaces.kt`
   — поле `val table: Color` (KDoc `@property table`), light
     `Color(0xFF0000CD)`, dark `Color(0xFF87CEFA)`; в `spanStyle` добавить
     ветку `OrgFace.TABLE -> SpanStyle(color = table)` (`when` обязан остаться
     исчерпывающим).
4. Тесты:
   - `core/parser/src/test/java/com/example/andromacs/core/parser/OrgFaceScannerTest.kt`
     — дополнить (TC-6): строка `| x | y |` → ровно один span TABLE
     [0, длина), inline-граней нет; внутри `#+BEGIN_EXAMPLE … #+END_EXAMPLE`
     → BLOCK_BODY; внутри `:PROPERTIES:` → прежнее поведение (DRAWER-логика);
     строка `|x|` после заголовка не ломает scan заголовка.
   - `app/src/test/java/com/example/andromacs/...` — найти существующий тест
     палитры (grep `OrgFaces.light(` в app/src/test) и добавить проверки
     цвета `table` light/dark + `spanStyle(TABLE)`.

## Acceptance criteria

- [x] `./gradlew :core:parser:test :app:testDebugUnitTest --tests '*OrgFace*' --tests '*OrgFaces*'`
      зелёный (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
      ANDROID_HOME="$HOME/Library/Android/sdk"); затем полный `:app:testDebugUnitTest`.
      Выполнено: `:core:parser:test` 287 тестов, `:app:testDebugUnitTest`
      432 теста, 0 failures/0 errors — оба набора полные.
- [x] `when` в spanStyle исчерпывающий (компиляция без else).
- [x] Сканер остаётся чистым/не бросающим (S-030 NFR-3).

## Не делать

- Не трогать `OrgTable`/core:editor (T-181), редактор и outline (T-183/T-184).
- Не менять остальные грани и палитру.
- Не запускать эмулятор/Maestro; не коммитить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано |
| 2026-11-15 | Выполнено: `OrgFace.TABLE` (+KDoc, после `VERBATIM`); `scanBlock` в состоянии «обычная строка» отдаёт одну грань TABLE на строку `|…` без inline-скана (блоки/drawer по-прежнему приоритетнее); `OrgFaces.table` (light `0xFF0000CD`, dark `0xFF87CEFA`) + ветка `spanStyle(TABLE)`; тесты TC-6 в `OrgFaceScannerTest` (6 кейсов) и TC-7 в `OrgFacesTest`. Единственный исчерпывающий `when` по `OrgFace` — `OrgFaces.spanStyle` (grep `when (face)`), обновлён. |
