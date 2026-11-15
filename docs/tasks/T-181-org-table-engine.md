# T-181: OrgTable — чистый движок org-таблиц в :core:editor

- **ID:** T-181
- **Статус:** `done` (2026-11-15; `:core:editor:test` зелёный — 247 тестов,
  0 падений, из них 34 в `OrgTableTest`; демоны не останавливались —
  параллельно идёт вторая задача)
- **Milestone:** M40
- **Связь со спецификацией:** [S-033](../specs/S-033-outline-raw-view-and-org-tables.md)
  FR-A1…FR-A5, TC-1…TC-5, edge cases 1–5, 8, 9, 13–15

## Цель

Чистый JVM-движок операций над org-таблицами (обнаружение, выравнивание,
переход к следующей ячейке, перемещение столбца) — без Android-зависимостей,
без UI. Интеграция в редактор — отдельная задача T-183 (её НЕ делать).

## Файлы

- новый: `core/editor/src/main/java/com/example/andromacs/core/editor/OrgTable.kt`
- новый: `core/editor/src/test/java/com/example/andromacs/core/editor/OrgTableTest.kt`

Соседи для стиля: `core/editor/src/main/java/com/example/andromacs/core/editor/PlanningDate.kt`,
`ClockEngine.kt` — object/data-классы с KDoc, чистые функции.

## Контракт API (обязателен)

Модель текста: `lines: List<String>` (строки без разделителей) + `cursor: Int`
— LF-оффсет в `lines.joinToString("\n")`.

```kotlin
object OrgTable {
    data class TableResult(
        val lines: List<String>,
        val cursor: Int,
        val changed: Boolean,
        val columns: Int,
        val tableLines: Int,
    )

    fun isTableLine(line: String): Boolean
    fun isInsideSourceBlock(lines: List<String>, lineIndex: Int): Boolean
    fun tableRange(lines: List<String>, lineIndex: Int): IntRange? // inclusive
    fun inTable(lines: List<String>, cursor: Int): Boolean
    fun alignAt(lines: List<String>, cursor: Int): TableResult
    fun moveColumnAt(lines: List<String>, cursor: Int, delta: Int): TableResult
}
```

## Правила (из S-033 FR-A)

1. Строка таблицы: `trimStart().startsWith("|") && trimEnd().endsWith("|")`.
2. Курсор в src-блоке (нечётное число `#+BEGIN_…`/`#+END_…`-делимиторов выше
   строки, регистронезависимо, `trimStart().startsWith("#+")`, begin/end по
   имени после `#+`) ⇒ НЕ в таблице → no-op.
3. `alignAt`: трим содержимого ячеек (split по `|`, первый/последний пустые
   элементы отбрасываются); ширина колонки = max длины содержимого по данным
   строкам (минимум 1); сепараторные строки (все ячейки из `-`/`:`/пробелов,
   непустые) в подсчёте ширины не участвуют и перегенерируются:
   `|` + `-`×(ширина+2) через `+` + `|`. Данные строки: `| ` + pad-end до
   ширины + ` |`. Рваные строки → max колонок (пустые хвосты). Ведущий отступ
   строки сохраняется. Число строк не меняется. Идемпотентно.
4. Курсор после `alignAt`: начало содержимого следующей ячейки (после `| `;
   для пустой — позиция сразу за `| `); последняя ячейка строки → первая
   ячейка следующей строки таблицы (пропуская сепараторные); последняя
   ячейка последней строки → курсор не двигается. Курсор на сепараторной
   строке → только выравнивание, курсор на месте.
5. `moveColumnAt(delta=±1)`: обмен колонки курсора с соседней во всех строках
   (рваные — добить пустыми), затем перевыравнивание; курсор — начало
   содержимого перемещённой ячейки. Крайние колонки → `changed = false`.
6. Любые выходы за границы/нераспознанный ввод → исходные `lines`, тот же
   `cursor`, `changed = false`, `columns = 0`. Исключений не бросать никогда.

## Acceptance criteria

- [x] TC-1…TC-5 из S-033 §14 покрыты unit-тестами (минимум 15 тестов),
      включая: идемпотентность, рваные строки, сепаратор, навигацию по
      ячейкам (внутри строки / переход на следующую строку / конец таблицы),
      moveColumn
      влево/вправо/края, src-блок, строку без закрывающей `|`, пустую
      таблицу-одиночку `||`, курсор ровно на границе строк.
- [x] `./gradlew :core:editor:test` зелёный (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
      ANDROID_HOME="$HOME/Library/Android/sdk").
- [x] Никаких Android/Compose-импортов в OrgTable.kt.

## История изменений

- 2026-11-15: реализовано. `OrgTable.kt` (object + data-классы, чистый JVM) и
  `OrgTableTest.kt` (34 теста: TC-1…TC-5, edge cases 2–5, 8, 9, 13–15,
  робастность на пустом/битом вводе). Решения, уточнённые по ходу:
  сепаратор детектируется по содержимому между внешними `|` (только
  `-`, `:`, `+`, `|`, пробелы/табы, обязателен хотя бы один `-`), ячейки
  сепаратора делятся по `|` и `+`, данные — только по `|`; ячейка под
  курсором = число `|` строго левее минус один (курсор на `|` принадлежит
  левой ячейке, сразу после `|` — правой), с зажимом в крайние; курсор ровно
  на переводе строки относится к строке слева; `moveColumnAt` кладёт курсор в
  колонку `from + delta` (перемещённое содержимое); на краях и при
  `delta ∉ {±1}` — no-op, причём `columns` на краю возвращается реальное
  (для журнала), а при нераспознанном `delta`/вне таблицы — 0. Вырожденная
  строка `|`, `||`, таблица только из сепараторов — no-op без исключений.

## Не делать

- Не трогать `:app`, EditorViewModel/EditorScreen/KeyBar (T-183), парсер (T-182).
- Не запускать эмулятор/Maestro, не собирать APK.
- Не коммитить (коммитит primary после ревью).
- После тестов остановить демоны: `cd /Users/asriyanarthur/andromacs && ./gradlew --stop`
  НЕ делать, если параллельно работают другие задачи — оставить как есть.
