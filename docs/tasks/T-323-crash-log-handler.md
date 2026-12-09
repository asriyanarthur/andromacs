# T-323: Краш-лог — необработанное исключение в файл (диагностика dogfood)

> S-задача: перехватчик + проводка + JVM-тест.

- **ID:** T-323
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08; проводка сработала
  при разборе T-335 — [архив M80](../history/milestones/M80.md))
- **Milestone / связь:** M80 (сопровождение dogfood) / [S-013](../specs/S-013-event-log-and-performance-counters.md) FR-5
- **Движок:** `не применимо`

## Цель

Dogfood 2026-12-07: «после 4–5 попыток вставить через C-y приложение
закрывается» — краш на устройстве владельца без следов: `diagnostics.log`
показывает только события ПОСЛЕ перезапуска (копия с экрана — хвост нового
процесса), стек краша живёт только в logcat, которого у владельца нет.
Сделать краш самодокументируемым: необработанное исключение + хвост журнала
пишутся в `diagnostics-crash.log` (файл переживает процесс, как
`diagnostics.log`), системный flow краша (убийство процесса, диалог)
сохраняется.

## Файлы

- `app/src/main/java/com/example/andromacs/core/logging/CrashLogHandler.kt`
  (новый) — `Thread.UncaughtExceptionHandler`: одна EVENT-строка
  `crash.uncaught` (kind=ERROR), полный стек, последние 50 записей журнала
  (через `LogFormatter`, по строке на запись); синхронная запись на падающем
  потоке; ротация `.1` (паттерн `FileLogSink`); ошибки записи глотаются
  (S-013 §8); затем делегирование прежнему обработчику.
- `app/src/main/java/com/example/andromacs/AndromacsApplication.kt` —
  установка в `installDiagnostics()` (файл рядом с `diagnostics.log`).
- `app/src/test/java/com/example/andromacs/core/logging/CrashLogHandlerTest.kt`
  (новый) — JVM: стек+журнал+делегирование; отказ записи не ломает
  делегирование.
- `app/src/androidTest/java/com/example/andromacs/feature/review/SharedKillRingFlowTest.kt`
  (новый, из расследования того же dogfood-шага) — route-level покрытие
  «повестка M-w → редактор C-y» (оба маршрута, один инстанс ring, как
  AppRoot), включая windowed-вход из повестки и повторные C-y.

## AC

- AC-1: необработанное исключение на любом потоке → в
  `diagnostics-crash.log` есть строка `crash.uncaught`, полный стек и хвост
  журнала; процесс умирает штатно (делегирование прежнему обработчику).
  **Выполнено** — JVM `writes the crash event stack and recent records then
  delegates` (стек, EVENT-строка, 50 записей, делегирование того же
  исключения тому же потоку).
- AC-2: недоступный файл/ошибка записи не мешают делегированию и не
  поднимают второе исключение. **Выполнено** — JVM `io failure does not
  break delegation` (цель-каталог).
- AC-3: route-level проводка общего kill-ring покрыта instrumented-тестом
  (повестка → редактор, вставка строк, повторные C-y — стабильно).
  **Выполнено** — `SharedKillRingFlowTest` (обе вариации: plain и
  windowed-вход из повестки, 5×C-y). Проводка обработчика в реальном
  процессе — `CrashHandlerInstallTest` (`am crash` на образе эмулятора
  заблокирован, поэтому установка проверена instrumentation-контекстом,
  поведение — JVM-тестами).
- AC-4: `diagnostics.log`/`FileLogSink` не изменяются; формат строк —
  `LogFormatter` (без новых форматов). **Выполнено** (только новый файл
  рядом; формат переиспользован).

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest   # 1273/0 (+3 CrashLogHandlerTest)
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.review.SharedKillRingFlowTest   # 1/1
# com.example.andromacs.core.logging.CrashHandlerInstallTest  # 1/1
```

## Dogfood

1. Воспроизвести шаг «повестка M-w → редактор C-y» — если приложение
   закроется, взять файл
   `/storage/emulated/0/Android/data/com.example.andromacs/files/diagnostics-crash.log`
   (плюс `diagnostics.log` целиком — там события упавшей сессии) и
   прислать: стек покажет причину.
2. Если шаг прошёл на новой сборке — подтвердить п.2 чек-листа T-322.

## Запреты

- Не менять `EventLog`/`LogFormatter`/`FileLogSink`; не глотать краш
  (делегирование прежнему обработчику обязательно); без UI-изменений.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по итогам dogfood T-322 (краш без следов в журнале). Круги: 1; GLM-5.3. |
| 2026-12-07 | Реализовано. JVM `:app` 1273/0; `SharedKillRingFlowTest` зелёный (route-level «повестка → редактор», plain+windowed). Попутно найдено: dogfood-крушение T-322 п.2 не воспроизводится ни в одном пути эмулятора — ждём `diagnostics.log`/`diagnostics-crash.log` с устройства. Круги: 1 (2 правки ожиданий теста: имя потока escape, сетка маршрутов в одном setContent); GLM-5.3. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
