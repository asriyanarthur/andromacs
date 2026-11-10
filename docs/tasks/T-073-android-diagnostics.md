# T-073: Android-обвязка диагностики: sinks, `AppLog`, экран «Диагностика»

- **ID:** T-073
- **Статус:** `done`
- **Milestone:** M13
- **Связь со спецификацией:** S-013 (FR-5, FR-6, AC-2, AC-3), ADR-0013

## Контекст

T-072 даёт чистое ядро `:core:logging` (`EventLog`, `LogSink`, `LogRecord`,
`PerformanceCounters`, `LogFormatter`). Нужна Android-обвязка: запись в Logcat и в
файл (чтобы отчёт можно было забрать без adb) и экран, где пользователь видит
агрегаты и последние события.

## Описание работы

### 1. `app/src/main/java/com/example/andromacs/core/logging/`

1. **`AppLog.kt`** — process-wide реестр (ADR-0013, п. 3):

   ```kotlin
   object AppLog {
       @Volatile
       private var delegate: EventLog = EventLog()

       val log: EventLog get() = delegate

       fun install(log: EventLog) { delegate = log }
       fun reset() { delegate = EventLog() }

       fun event(name: String, kind: EventKind = EventKind.USER_ACTION, attributes: Map<String, String> = emptyMap()) =
           delegate.event(name, kind, attributes)

       fun counter(name: String, delta: Long = 1L, attributes: Map<String, String> = emptyMap()) =
           delegate.counter(name, delta, attributes)

       fun <T> measure(name: String, attributes: Map<String, String> = emptyMap(), block: () -> T): T =
           delegate.measure(name, attributes, block)

       suspend fun <T> measureSuspend(name: String, attributes: Map<String, String> = emptyMap(), block: suspend () -> T): T =
           delegate.measureSuspend(name, attributes, block)
   }
   ```

   Установка и сброс — только из `AndromacsApplication` и тестов.

2. **`LogcatSink.kt`** — `class LogcatSink(private val statOf: (String) -> TimingStat? = { null }) : LogSink`:
   - `Event` → `Log.i("AndromacsEvent", line)`;
   - `Timing` → `Log.i("AndromacsPerf", line)`, а если `durationMillis >= slowThresholdMillis`
     (по умолчанию 500) → `Log.w`;
   - `Counter` → `Log.i("AndromacsCount", line)`;
   - строка — `LogFormatter.format(record, statOf(record.name))`;
   - ошибки `android.util.Log` гасятся.

3. **`FileLogSink.kt`** — `class FileLogSink(private val file: File, private val maxBytes: Long = 512L * 1024L, private val async: Boolean = true) : LogSink`:
   - дописывает строку + `\n` в UTF-8;
   - ротация: при превышении `maxBytes` текущий файл переименовывается в
     `<name>.1` (старый `.1` удаляется);
   - при `async = true` запись уходит в single-thread executor (UI-поток не ждёт
     диск); при `async = false` — синхронно (для тестов);
   - ошибки I/O гасятся (приложение не должно падать из-за журнала);
   - `fun close()` — закрывает executor.

4. **Сборка в `:app`:** `AndromacsApplication.onCreate` создаёт `EventLog`,
   ставит `LogcatSink` + `FileLogSink` (файл —
   `File(context.getExternalFilesDir(null) ?: context.filesDir, "diagnostics.log")`)
   и вызывает `AppLog.install(eventLog)`. `AppContainer` отдаёт тот же `eventLog`
   (`val eventLog: EventLog`) для явного DI.

### 2. Экран «Диагностика»

- `app/src/main/java/com/example/andromacs/feature/diagnostics/DiagnosticsViewModel.kt`:
  - `data class DiagnosticsUiState(val stats: List<TimingStat>, val recent: List<LogRecord>, val logPath: String?)`;
  - `fun refresh()` — перечитывает `AppLog.log.stats()` и `recentRecords()`;
  - `fun clear()` — `AppLog.log.clearRecent()` + `resetCounters()`;
  - `fun report(): String` — текстовый отчёт (сводка + последние записи) для
    копирования;
  - агрегаты отсортированы по `totalMillis` (по убыванию).
- `app/src/main/java/com/example/andromacs/feature/diagnostics/DiagnosticsScreen.kt`:
  - `DiagnosticsRoute(...)` + `DiagnosticsScreen(...)` (Material3, как остальные экраны);
  - секция «Производительность»: строки `имя — вызовов: N, среднее: X мс, макс: Y мс`;
  - секция «Последние события»: время, вид, имя, атрибуты (одна строка на запись);
  - кнопки: «Обновить», «Скопировать отчёт» (в буфер обмена через
    `LocalClipboardManager`), «Очистить»;
  - пустое состояние: «Пока нет данных»;
  - показывает путь к файлу журнала.
- Точка входа: в `SettingsScreen` — пункт «Диагностика» (кнопка
  `onOpenDiagnostics`), в `MainActivity` — состояние `diagnostics` и показ
  `DiagnosticsRoute`; кнопка «Назад» в экрана диагностики возвращает в настройки.
- Строки — в `app/src/main/res/values/strings.xml` (без хардкода в UI).

### 3. Тесты `app/src/test/java/com/example/andromacs/core/logging/`

- `FileLogSinkTest` — запись строк в файл; ротация при превышении лимита;
  синхронный режим (`async = false`) — детерминированно; ошибки не бросаются.
- `AppLogTest` — `install`/`reset`, запись через глобальный фасад попадает в
  установленный `EventLog`.
- `app/src/test/java/com/example/andromacs/feature/diagnostics/DiagnosticsViewModelTest.kt` —
  состояние из агрегатов и последних записей; сортировка по суммарному времени;
  `clear()` очищает кольцо и счётчики.

## Acceptance criteria

- AC-1: события/тайминги видны в Logcat (теги `AndromacsEvent`/`AndromacsPerf`)
  и в файле `diagnostics.log`.
- AC-2: файл ротируется по размеру; запись не блокирует вызывающий поток.
- AC-3: экран «Диагностика» доступен из настроек, показывает агрегаты, последние
  записи, путь к файлу; работают «Обновить», «Скопировать отчёт», «Очистить».
- AC-4: unit-тесты на `FileLogSink`, `AppLog`, `DiagnosticsViewModel` — зелёные.
- AC-5: `:app` компилируется, lint — без новых ошибок.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (если заметное изменение).
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit (`:app`, Robolectric не нужен для файлового sink'а — обычные JVM-тесты).

## Риски

- Зависимость от точного API T-072 → контракт зафиксирован в T-072; при
  расхождении — правится T-072, а не тут.
- Глобальный `AppLog` — состояние между тестами → каждый тест обязан делать
  `AppLog.reset()` в `@Before`/`@After`.

## Зависимости

- От: T-072. На: T-074, T-075.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/logging/{AppLog,LogcatSink,FileLogSink}.kt`
- `app/src/main/java/com/example/andromacs/feature/diagnostics/{DiagnosticsViewModel,DiagnosticsScreen}.kt`
- `app/src/main/java/com/example/andromacs/{AndromacsApplication,MainActivity}.kt`
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/core/logging/*Test.kt`,
  `app/src/test/java/com/example/andromacs/feature/diagnostics/DiagnosticsViewModelTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Выполнено: `AppLog` (process-wide реестр), `LogcatSink` (теги `AndromacsEvent`/`AndromacsPerf`/`AndromacsCount`, warning ≥ 500 мс), `FileLogSink` (ротация 512 КБ, фоновая запись), `DiagnosticsViewModel` + `DiagnosticsScreen`, вход из настроек (`onOpenDiagnostics`), установка журнала в `AndromacsApplication`. Тесты `:app`: FileLogSink 6, AppLog 4, DiagnosticsViewModel 3. Отклонение: текст отчёта для буфера обмена собирается в ViewModel (без `Context`). |
