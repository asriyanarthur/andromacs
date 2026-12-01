# T-266: EmacsMotion — чистые функции перемещения point (S-047 FR-1)

- **ID:** T-266
- **Статус:** `done` (2026-12-01)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-1/FR-1a
- **Движок:** нативно (UI-слой, не Org-семантика; R-ENGINE — не применимо)

## Цель

Чистая JVM-логика 12 команд перемещения point из таблицы S-047 FR-1 в
`:core:editor` — без Android, юнит-тестируемая. Основание для `movePoint` VM
(T-267).

## Файлы

- новый `core/editor/src/main/java/com/example/andromacs/core/editor/EmacsMotion.kt`
- новый `core/editor/src/test/java/com/example/andromacs/core/editor/EmacsMotionTest.kt`
- запрещены к правке: все прочие файлы (особенно `EditorBuffer.kt`,
  `EditWindowController.kt` — контракт не менять).

## Контракт API

```kotlin
interface MotionDocument {
    val lineCount: Int
    val endsWithNewline: Boolean
    fun line(index: Int): String
    /** Абсолютное LF-смещение начала строки (кламп к документу). */
    fun lineStartOffset(index: Int): Int
    /** Строка документа, содержащая LF-смещение (кламп). */
    fun lineOfOffset(offset: Int): Int
    /** Смещение сразу за последним символов (включая финальный \n). */
    fun documentLength(): Int
}

class ListMotionDocument(lines: List<String>, endsWithNewline: Boolean) : MotionDocument
// кэш префикса начал строк при construction; lookup O(1)/O(log n)

data class PointMotion(val offset: Int, val goalColumn: Int?)

object EmacsMotion {
    enum class Command(val logName: String) {
        FORWARD_CHAR("forward-char"), BACKWARD_CHAR("backward-char"),
        NEXT_LINE("next-line"), PREVIOUS_LINE("previous-line"),
        BEGINNING_OF_LINE("beginning-of-line"), END_OF_LINE("end-of-line"),
        FORWARD_WORD("forward-word"), BACKWARD_WORD("backward-word"),
        SCROLL_UP("scroll-up-command"), SCROLL_DOWN("scroll-down-command"),
        BEGINNING_OF_BUFFER("beginning-of-buffer"), END_OF_BUFFER("end-of-buffer"),
    }
    fun move(
        document: MotionDocument, offset: Int, command: Command,
        pointMin: Int = 0, pointMax: Int = document.documentLength(),
        goalColumn: Int? = null, pageLines: Int = 1,
    ): PointMotion
}
```

Семантика (S-047 FR-1, LF-пространство `EditorBuffer.editableText`):

- `FORWARD_CHAR`/`BACKWARD_CHAR`: ±1 с клампом `[pointMin, pointMax]`
  (переход через `\n` автоматический).
- `NEXT_LINE`/`PREVIOUS_LINE`: ±1 логическая строка; goal = `goalColumn ?:
  текущая колонка`; колонка цели = `min(goal, длина строки)`; на последней
  строке — её конец (если point уже за финальным `\n` — no-op), на первой —
  её начало. Возвращают сохранённый goal.
- `BEGINNING_OF_LINE`/`END_OF_LINE`: начало/конец текущей логической строки
  (конец — перед `\n`), кламп.
- `FORWARD_WORD`/`BACKWARD_WORD`: слово = непрерывная последовательность
  `Char.isLetterOrDigit()` (Unicode BMP; суррогатные пары — не слова, v1);
  пропуск не-слов, затем слова; переход через границы строк (перенос —
  не-слово); если слов в остатке буфера нет — pointMax/pointMin.
- `SCROLL_UP`/`SCROLL_DOWN`: ±`pageLines` строк с goal column; кламп по
  строкам документа и `[pointMin, pointMax]`; возвращают goal.
- `BEGINNING_OF_BUFFER`/`END_OF_BUFFER`: pointMin/pointMax.
- Пустой документ (`lineCount == 0`): все команды → `PointMotion(pointMin, null)`
  без краша. Все результаты клампятся в `[pointMin, pointMax]`.
- Goal column возвращается ТОЛЬКО вертикальными/страничными командами;
  остальные — `null` (сброс, FR-1a).

## AC

- AC-1: все 12 команд реализованы по семантике выше; `move` не мутирует
  документ, не аллоцирует полный текст документа.
- AC-2: unit-тесты покрывают: переходы через `\n` (char), концы буфера,
  пустой документ/строку, goal column через короткие/длинные строки и сброс,
  Unicode-слова (`перевод`, `café`, `слово123`), слова через границы строк и
  пунктуацию, page с `pageLines`, narrowing-кламп через `pointMin/pointMax`,
  финальный `\n` (point за ним).
- AC-3: `:core:editor:test` — зелёный, существующие тесты не сломаны.

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :core:editor:test`
- НЕ запускать: полный check.sh, connected, Maestro (этап гейта T-270).

## Запреты

- Не менять файлы вне списка; не менять wire-контракт/спеки.
- Не добавлять зависимостей.

## История

| Дата | Что |
|---|---|
| 2026-12-01 | Создано (S-047 accepted, «принимаю» владельца) |
| 2026-12-01 | Реализовано: `EmacsMotion.kt` (MotionDocument/ListMotionDocument/PointMotion/12 команд), `EmacsMotionTest.kt` 26 тестов. Проверки: `:core:editor:test` BUILD SUCCESSFUL, EmacsMotionTest 26/0 (включая cross-check offset-пространства с EditorBuffer.editableText). Самопроверка AC: AC-1 — код move() чистый, только line-lookup; AC-2 — все перечисленные кейсы в тестах; AC-3 — модуль зелёный. Круги: 1; qwen4-max (primary) |
