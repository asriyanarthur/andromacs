# T-284: M-x редактора — 20→29 команд (S-050)

- **ID:** T-284
- **Статус:** `done`
- **Milestone:** M67
- **Связь со спецификацией:** S-050
- **Обоснование выбора движка:** `Rust/нативно` — narrowing/clocking/refile/
  properties используют существующие чистые движки и save-pipeline;
  `org-export` — существующий Emacs-sidecar flow (S-016/ADR-0023), новой
  семантики не добавляет.

## Контекст

После S-049/T-282 реестр единый, но `forEditor()` = 20. В редакторе нет
локальных org-команд (narrow/clock-in/out) и cross-screen действий, которые
уже работают в outline. Цель — 29 применимых команд.

## Описание работы

1. `MxCommands`: добавить `MxMode.EDITOR` в `modes` у
   `ORG_NARROW_TO_SUBTREE`, `ORG_CLOCK_IN`, `ORG_CLOCK_OUT`, `ORG_REFILE`,
   `ORG_SET_PROPERTY`, `ORG_VERSION_HISTORY`, `ORG_AGENDA_LIST`,
   `ORG_CAPTURE`, `ORG_EXPORT`. `ORG_QUERY` не добавлять (OQ-S050-1).
2. `EditorViewModel`:
   - `mxNarrowToSubtree(offset): Boolean` — окно поддерева, `widen` снимает;
   - `mxClockIn(offset): MxClockResult` — `ClockEngine.clockIn` + `applyMxEdit`;
   - `mxClockOut(): MxClockResult` — `ClockEngine.clockOut` + `applyMxEdit`.
3. `EditorScreen`/`EditorRoute`:
   - новые колбэки `onOpenAgenda`, `onOpenCapture`, `onRefile`,
     `onProperties`, `onOpenVersions`, `onExport`;
   - clean-only гейт (`dirty == true` → баннер `editor_mx_save_first`);
   - экспорт-VM + `EmacsExportDialogs` (копия outline-паттерна) при живом
     `exportRepository`;
   - баннер `editor-mx-message` для ошибок clock/dirty.
4. `AppRoot`: проводка `push(Screen.Refile/Properties/FileVersions/Capture)`,
   `navState.openAgenda()`, `container.emacsExportRepository`/`emacsEngine`.
5. Тесты: `MxCommandsTest` (29 + диспетчеры), `EditorViewModelTest` (narrow/
   clock), instrumented `EditorScreenTest` (палитра/гейт).

## Acceptance criteria

- AC-1: `forEditor()` = 29, канонический порядок, все id имеют диспетчер.
- AC-2: narrow/widen работают; буфер не меняется.
- AC-3: clock-in/out меняют буфер одним undo-шагом; ошибки — баннеры.
- AC-4: cross-screen при dirty не выполняются; при чистом — работают.
- AC-5: export flow открывается; без движка — объяснение.
- AC-6: unit/instrumented зелёные; сборка не сломана.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest \
  --tests com.example.andromacs.feature.editor.EditorViewModelTest

JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
```

## Запреты

- Не добавлять `org-query` в редактор (OQ-S050-1).
- Не менять agenda/occur/clocktable составы.
- Не трогать файлы вне списка.

## Риски

- Cross-screen при dirty: выбран безопасный дефолт «сначала сохраните»;
  бесшовный save-and-go — отдельное решение.
- Экспорт-VM дублирует outline-паттерн; при третьем использовании вынести
  в общий composable.

## Зависимости

- От: T-282.
- На: S-051 (agenda), S-052 (clock-out/isearch).

## Оценка сложности

M (1–2 дня).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
- `app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано и реализовано: forEditor 20→29; narrow/clock-in/out в VM; cross-screen clean-only; export flow; MxCommandsTest 41/0, EditorViewModelTest 71/0, EditorScreenTest 67/0, Maestro 00,100,106,107 4/4; деплой — реестр (`d535711`); Круги: 1; DeepSeek V4.1 Flash |
