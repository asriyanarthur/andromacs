# T-237: Чистое ядро M54 — OccurScan + MRU-модель буферов (S-041)

- **ID:** T-237
- **Статус:** `done`
- **Milestone / связь:** M54 / [S-041](../specs/S-041-occur-and-buffer-list.md)
  FR-O2, FR-B1 (TC-1, TC-2)
- **Исполнитель:** executor (flash; S — чистые новые файлы, без UI/навигации)
- **Движок:** `Rust/нативно` — построчное сопоставление и MRU-список не
  являются Org-семантикой; Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Цель

Чистые JVM-функции для occur (скан строк буфера по regex) и списка буферов
(MRU-порядок, маркеры, лимит/вытеснение) — фундамент T-238/T-239.

## Файлы

Создать (все НОВЫЕ, существующие не править):
- `core/parser/src/main/java/com/example/andromacs/core/parser/OccurScan.kt`
- `core/parser/src/test/java/com/example/andromacs/core/parser/OccurScanTest.kt`
- `app/src/main/java/com/example/andromacs/feature/buffer/BufferListModel.kt`
- `app/src/test/java/com/example/andromacs/feature/buffer/BufferListModelTest.kt`

Запрещено править: всё остальное (UI, AppRoot, MxCommands, ContentSearch,
TextFind, навигация, фикстуры, .maestro).

## Контракт

### OccurScan (`:core:parser`)

Переиспользует существующие `ContentSearch.matcher(query): ContentMatcher`
и `ContentMatch` (`Found(spans: List<SearchHighlightSpan>)` /
`InvalidRegex(pattern, message)` / `NotFound`) — `ContentSearch.kt:40-83`,
`SearchHighlightSpan(start, endExclusive)` — `SearchHighlight.kt:7`.

```kotlin
data class OccurMatch(val line: Int, val text: String, val spans: List<SearchHighlightSpan>)
sealed interface OccurScanResult {
    data class Success(val matches: List<OccurMatch>, val truncated: Boolean) : OccurScanResult
    data class InvalidRegex(val message: String) : OccurScanResult
}
object OccurScan {
    fun scan(
        lines: List<String>,
        query: String,
        startIndex: Int = 0,          // диапазон narrowing (0-based, включительно)
        endIndex: Int = lines.size,   //-exclusive
        limit: Int = 1000,
    ): OccurScanResult
}
```

- `line` — АБСОЛЮТНЫЙ 0-based индекс строки в буфере (startIndex + offset).
- Пустой query → `Success(emptyList(), false)` (UI gardeит, скан не падает).
- Некорректный regex → `InvalidRegex(message)` (без исключения).
- Совпадение — ВХОЖДЕНИЕ в строку (семантика `ContentMatcher.match`),
  несколько совпадений в строке → все spans одной строки.
- `truncated=true`, если совпадений больше limit (вернуть первые limit).
- Диапазон клампится к `[0, lines.size]`; startIndex ≥ endIndex → пусто.
- Чистая синхронная функция; отмена — ответственность вызывающего
  (корутина), внутри не блокировать.

### BufferListModel (`:app`, чистый класс без Android-зависимостей)

```kotlin
enum class BufferView { OUTLINE, EDITOR }
data class BufferEntry(val path: String, val lastView: BufferView)
class BufferListModel(private val capacity: Int = 20) {
    val entries: List<BufferEntry>            // MRU: текущий первый
    val dirtyPaths: Set<String>
    val hasOccur: Boolean                     // специальный буфер *Occur*
    fun touch(path: String, view: BufferView) // открыть/переключить: в начало, lastView обновляется
    fun setDirty(path: String, dirty: Boolean)
    fun kill(path: String): Boolean           // false — не было
    fun setOccur(present: Boolean)            // один *Occur*: замена, MRU-touch при present=true
    fun killOccur()
    fun evictOverflow(): List<String>         // LRU-вытеснение ЧИСТЫХ сверх capacity; dirty не трогает
}
```

- `touch` существующего — переместить в начало, обновить lastView; нового —
  добавить в начало, затем `evictOverflow`.
- Capacity считается по файловым буферам (`*Occur*` — сверх лимита).
- `kill` dirty-буфера допустим (решение о сохранении — UI, T-238); модель
  просто удаляет и забывает dirty-флаг.
- Вытеснение: самые старые чистые, пока файловых буферов > capacity;
  если все dirty — не вытеснять (список может превышать capacity).
- Модель НЕ хранит состояние UI (folding/скролл) — это кэш реестра (T-238).

## AC

- AC-1: `OccurScan` покрыт ≥8 JVM-тестами: несколько совпадений в строке;
  абсолютные номера строк со startIndex; spans корректны; пустой
  текст/запрос; неверный regex → типизированная ошибка; limit+truncated;
  клампинг диапазона; юникод/кириллица.
- AC-2: `BufferListModel` покрыт ≥10 JVM-тестами: MRU-порядок touch
  (новый/существующий); смена lastView; kill (есть/нет); dirty-флаг
  set/reset; kill dirty забывает флаг; capacity+LRU-вытеснение чистых;
  dirty не вытесняется; `*Occur*` replace/touch/kill; evict при всех dirty.
- AC-3: существующие тесты `:core:parser` и `:app` не сломаны; новых
  зависимостей нет; Android-импортов в обоих классах нет.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :app:testDebugUnitTest
```

НЕ запускать: эмулятор/Maestro/connected, полный check.sh, lint.

## Запреты

- Не коммитить (коммиты — primary после ревью, R-REVIEW).
- Не править существующие файлы (контракт — только 4 новых).
- Не останавливать демоны (тёплый контур, RAM-политика AGENTS.md).
- В отчёте: `memory_pressure -Q` (free %).

## Результат

- [x] AC-1: `OccurScanTest` — 14 JVM-тестов (несколько совпадений в строке,
  абсолютные номера со `startIndex`, spans, пустой/пробельный запрос и пустой
  буфер, неверный regex → `InvalidRegex` без исключения, в т.ч. при пустом
  диапазоне, limit+`truncated`, ровно limit, клампинг диапазона, `start >= end`,
  кириллица/юникод, регистрозависимость).
- [x] AC-2: `BufferListModelTest` — 17 JVM-тестов (MRU нового/существующего,
  обновление `lastView`, kill есть/нет, dirty set/reset, kill забывает флаг,
  capacity+LRU чистых, dirty не вытесняется, переполнение при всех dirty,
  `*Occur*` add/replace/touch/kill, `*Occur*` сверх лимита, `evictOverflow`
  возвращает пути oldest-first, дефолтный capacity 20).
- [x] AC-3: `:core:parser` 363 → 377 тестов, `:app` 671 → 688, 0 failures;
  новых зависимостей нет, Android-импортов в классах нет.
- Проверка: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk"
  ./gradlew :core:parser:test :app:testDebugUnitTest` — BUILD SUCCESSFUL.
- Примечание к контракту: `entries` включает запись `*Occur*`
  (`BufferListModel.OCCUR_PATH`) в MRU-порядке — иначе «MRU-touch» occur
  ненаблюдаем; в лимит `capacity` она не входит (считаются только файловые
  буферы). Текущий (первый) буфер и `*Occur*` вытеснению не подлежат.

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted («apply. дефолты подходят.»), контракт по разведке кода |
| 2026-11-23 | Реализовано: `OccurScan`+`OccurScanTest`, `BufferListModel`+`BufferListModelTest`; тесты зелёные, задача `done`. Круги: 1; executor flash |
