# T-285: Agenda M-x — pending-row + 8 строчных команд (S-051)

- **ID:** T-285
- **Статус:** `done`
- **Milestone:** M68
- **Связь со спецификацией:** S-051
- **Обоснование выбора движка:** `Rust/нативно` — TODO/planning/clock/ID
  используют существующие нативные репозитории и save-pipeline; новой
  Org-семантики нет. `org-narrow-to-subtree` — typed-навигация.

## Контекст

Палитра agenda = 7 команд; 8 org-команд для строки доступны только из outline.
Нужен режим «выбери команду → тапни строку» (pending-row) и edit-действия через
существующие репозитории.

## Описание работы

1. `MxCommands`: `AGENDA` в `modes` у `ORG_TODO`, `ORG_SCHEDULE`,
   `ORG_DEADLINE`, `ORG_ID_GET_CREATE`, `ORG_CLOCK_IN`, `ORG_REFILE`,
   `ORG_SET_PROPERTY`, `ORG_NARROW_TO_SUBTREE`; новый параметр
   `forAgenda(..., headingAvailable = false)`.
2. `AgendaRoute`: `pendingCommandId` (rememberSaveable), `headingAvailable`
   по живым колбэкам, `refreshKey` → `viewModel.refresh()`, backGuard pending
   первым; новые колбэки `onCycleTodo`, `onClockIn`, `onCreateId`,
   `onSetPlanning`.
3. `AgendaScreen`: баннер `agenda-mx-target-banner` + «Отмена»; выбор
   строчной команды → pending; тап по строке → execute; DatePicker
   `agenda-mx-date-picker` для schedule/deadline.
4. `AppRoot`: `agendaRefresh`; suspend-вызовы
   `todoCycleRepository.cycle`, `clockRepository.clockIn`,
   `planningRepository.setPlanning`; `createId` через
   `propertiesRepository.load/save` (ID только при отсутствии).
5. Тесты: `MxCommandsTest` 7/15 + диспетчеры; instrumented `AgendaScreenTest`
   (pending, cancel, DatePicker) — по возможности.

## Acceptance criteria

- AC-1: `forAgenda(..., headingAvailable=true)` = 15; при `false` = 7.
- AC-2: pending-row работает; обычный тап без pending не меняется.
- AC-3: todo/clock-in/schedule/deadline/id пишут и обновляют повестку.
- AC-4: refile/properties/narrow открывают существующие переходы.
- AC-5: «Назад»/«Отмена» снимают pending первым.
- AC-6: unit/instrumented зелёные; сборка не сломана.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest

JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
```

## Запреты

- Не добавлять `org-clock-out` (S-052).
- Не менять жесты/панель фильтров/виды повестки.
- Не трогать файлы вне списка.

## Риски

- Строка может исчезнуть после refresh — pending сбрасывается, повторный выбор
  команды безопасен.
- Edit-ошибки в v1 не показываются диалогом (refresh + журнал); пересмотр —
  OQ-S051-2.

## Зависимости

- От: T-282, T-284.
- На: S-052.

## Оценка сложности

L (3+ дней в терминах проекта; фактически — один усиленный прогон primary).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt` (если нужен refreshKey)
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано и реализовано: forAgenda 7→15, pending-row + 8 org-действий, DatePicker, refreshKey, backGuard pending; MxCommandsTest 42/0, AgendaScreenTest 60/0, Maestro 00,70,75,80,85 5/5; деплой — реестр (`bdd822b`); Круги: 1; DeepSeek V4.1 Flash |
