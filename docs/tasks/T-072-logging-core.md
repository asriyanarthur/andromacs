# T-072: Чистое ядро диагностики в `:core:logging`

- **ID:** T-072
- **Статус:** `done`
- **Milestone:** M13
- **Связь со спецификацией:** S-013 (FR-1…FR-4, AC-1), ADR-0013

## Контекст

S-013 требует два контура наблюдаемости: журнал событий и счётчики
производительности. Ядро должно быть чистым JVM (ADR-0009), чтобы тестироваться
без Android SDK, и не тянуть внешних зависимостей (правило 5 из
docs/15-agent-workflow.md).

Gradle-обвязка модуля уже создана (см. «Затронутые файлы»): `settings.gradle.kts`
подключает `:core:logging`, `app/build.gradle.kts` зависит от него.

## Описание работы

Создать пакет `com.example.andromacs.core.logging` в `core/logging/src/main/java/`:

1. **`LogRecord.kt`** — sealed-иерархия записей:

   ```kotlin
   enum class EventKind { USER_ACTION, NAVIGATION, LIFECYCLE, ERROR }

   enum class TimingOutcome { SUCCESS, FAILURE }

   sealed interface LogRecord {
       val name: String
       val timestampMillis: Long
       val attributes: Map<String, String>

       data class Event(
           override val name: String,
           val kind: EventKind = EventKind.USER_ACTION,
           override val timestampMillis: Long,
           override val attributes: Map<String, String> = emptyMap(),
       ) : LogRecord

       data class Timing(
           override val name: String,
           val durationMillis: Long,
           val outcome: TimingOutcome = TimingOutcome.SUCCESS,
           override val timestampMillis: Long,
           override val attributes: Map<String, String> = emptyMap(),
       ) : LogRecord

       data class Counter(
           override val name: String,
           val delta: Long,
           val total: Long,
           override val timestampMillis: Long,
           override val attributes: Map<String, String> = emptyMap(),
       ) : LogRecord
   }
   ```

2. **`LogSink.kt`** — `interface LogSink { fun onRecord(record: LogRecord) }`.

3. **`PerformanceCounters.kt`**:

   ```kotlin
   data class TimingStat(
       val name: String,
       val count: Long,
       val totalMillis: Long,
       val minMillis: Long,
       val maxMillis: Long,
       val lastMillis: Long,
   ) {
       val averageMillis: Long get() = if (count == 0L) 0L else totalMillis / count
   }

   class PerformanceCounters {
       fun record(name: String, durationMillis: Long)
       fun stat(name: String): TimingStat?
       fun stats(): List<TimingStat>   // отсортированы по имени
       fun reset()
   }
   ```

   Потокобезопасно (`synchronized` или `ConcurrentHashMap` + `AtomicLong`).

4. **`EventLog.kt`** — фасад:

   ```kotlin
   class EventLog(
       private val clock: () -> Long = System::currentTimeMillis,
       private val recentCapacity: Int = 500,
   ) {
       fun addSink(sink: LogSink)
       fun removeSink(sink: LogSink)

       fun event(
           name: String,
           kind: EventKind = EventKind.USER_ACTION,
           attributes: Map<String, String> = emptyMap(),
       )

       fun counter(
           name: String,
           delta: Long = 1L,
           attributes: Map<String, String> = emptyMap(),
       )

       fun <T> measure(
           name: String,
           attributes: Map<String, String> = emptyMap(),
           block: () -> T,
       ): T

       suspend fun <T> measureSuspend(
           name: String,
           attributes: Map<String, String> = emptyMap(),
           block: suspend () -> T,
       ): T

       fun recentRecords(): List<LogRecord>   // от старых к новым
       fun stats(): List<TimingStat>
       fun stat(name: String): TimingStat?
       fun clearRecent()
       fun resetCounters()
   }
   ```

   Требования к поведению:
   - `event`/`counter`/`measure` **не бросают** исключения из-за sink'ов: ошибка
     sink'а гасится (S-013 FR-2) — внутри достаточно `runCatching`;
   - `measure` пишет `Timing` всегда: при исключении — `outcome = FAILURE`,
     исключение пробрасывается дальше; `CancellationException` тоже
     пробрасывается (не глотается);
   - `counter` поддерживает счётчик с накоплением: `Counter.total` — суммарное
     значение по имени (внутри — отдельный `ConcurrentHashMap<String, Long>`);
   - кольцо `recentRecords` ограничено `recentCapacity` (при 0 — не хранить);
   - потокобезопасно (запись из любого потока);
   - `measure`/`measureSuspend` измеряют wall-clock через `System.nanoTime()`,
     а в запись кладут миллисекунды.

5. **`LogFormatter.kt`** — `object LogFormatter { fun format(record: LogRecord, stat: TimingStat? = null): String }`:
   - формат: `<ISO-8601 UTC> <TYPE> <поля>`;
   - примеры:
     - `2026-11-10T09:15:22.345Z EVENT action=ui name=ui.editor.save file=notes/a.org`
     - `2026-11-10T09:15:22.345Z PERF name=outline.load duration=123ms outcome=success count=4 avg=110ms max=300ms`
     - `2026-11-10T09:15:22.345Z COUNT name=ui.editor.save delta=1 total=7`
   - ISO-время — через `java.time.Instant` (доступно на JVM и на Android API 26+,
     minSdk = 26);
   - атрибуты печатаются в порядке `attributes.keys` (сортировка) как `k=v`;
   - значения с пробелами/переводами строк экранируются (пробел → `_`, CR/LF → ` `).

6. **Тесты** `core/logging/src/test/java/com/example/andromacs/core/logging/`:
   - `EventLogTest` — событие попадает в кольцо и в sink; `counter` копит `total`;
     `measure` пишет `Timing` с `SUCCESS` и корректной длительностью; исключение
     внутри `measure` → `FAILURE` + пробрасывание; `measureSuspend` + отмена
     (`CancellationException` пробрасывается, запись `FAILURE`); ошибка sink'а не
     ломает вызов; кольцо ограничено `recentCapacity`; `clearRecent`/`resetCounters`.
   - `PerformanceCountersTest` — count/total/min/max/last/average; несколько имён;
     `reset`.
   - `LogFormatterTest` — формат строк (событие/тайминг/счётчик), стабильность
     ISO-времени (через фиксированный `clock`), экранирование значений.

## Acceptance criteria

- AC-1: модуль `:core:logging` компилируется и проходит JVM-тесты без Android SDK
  (`./gradlew :core:logging:test`).
- AC-2: публичный API точно соответствует контракту выше (имена, сигнатуры,
  значения по умолчанию) — от него зависит T-073.
- AC-3: ни одна операция журналирования не бросает исключение из-за sink'а.
- AC-4: `measure`/`measureSuspend` пишут запись даже при исключении и пробрасывают
  его (в т.ч. `CancellationException`).
- AC-5: кольцо последних записей ограничено, счётчики корректны.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (если заметное изменение).
- Коммиты — Conventional Commits (см. docs/15-agent-workflow.md).

## Необходимые тесты

- unit (`:core:logging`, kotlin-test-junit) — по списку выше; минимум 15 тестов.

## Риски

- API должен совпасть с ожиданиями T-073 → контракт зафиксирован выше, отклонения
  только с обновлением этой задачи и S-013.

## Зависимости

- От: — . На: T-073, T-074.

## Оценка сложности

S (полдня)

## Затронутые файлы

- `core/logging/src/main/java/com/example/andromacs/core/logging/{LogRecord,LogSink,PerformanceCounters,EventLog,LogFormatter}.kt`
- `core/logging/src/test/java/com/example/andromacs/core/logging/*Test.kt`
- `core/logging/build.gradle.kts` (уже создан)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Выполнено: модуль `:core:logging` (LogRecord/LogSink/PerformanceCounters/EventLog/LogFormatter) + 26 JVM-тестов (EventLog 14, PerformanceCounters 5, LogFormatter 7), `:core:logging:test` — BUILD SUCCESSFUL, 0 failures. Отклонение: агрегаты счётчиков учитывают и неуспешные измерения (запись `Timing` пишется всегда). |
