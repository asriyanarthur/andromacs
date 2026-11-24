# T-260: Фикс BufferDrawerFlowTest после T-255 (иконка ✎ вместо текста)

- **ID:** T-260
- **Статус:** `done`
- **Milestone / связь:** M57 хвост / S-043 FR-9 (T-255); тест-онли фикс
- **Исполнитель:** executor (S: тест-онли, R-MODEL)
- **Движок:** `не применимо`.

## Цель

T-255 заменил текстовую кнопку «Редактировать» иконкой ✎
(testTag `outline-edit-action`) в ряду действий OutlineScreen.
`BufferDrawerFlowTest` (6 тестов) ищет старый текст и сломан
(подтверждено T-258 на чистом baseline через stash). Починить тесты
под новый UI, продакшн-код НЕ менять.

## Файлы

- `app/src/androidTest/.../BufferDrawerFlowTest.kt` (и смежные, если
  ищут «Редактировать»/⋮/⌕ outline — grep по androidTest).
- Запрещено: main-код, другие тесты без необходимости, флоу.

## AC

- [x] AC-1: BufferDrawerFlowTest зелёный (14/14, включая 6 ранее падавших);
      смежные затронутые классы зелёные (OutlineScreenTest 70/70).
- [x] AC-2: продакшн-код не менялся (diff только тесты: 1 файл, +14/−6).

## Результат

**Что исправлено** (единственный файл
`app/src/androidTest/java/com/example/andromacs/feature/buffer/BufferDrawerFlowTest.kt`):

- Было: `composeRule.onNodeWithText(context.getString(R.string.outline_edit)).performClick()`
  в 6 тестах (`drawerOpensInEditor_andShowsDirtyBuffer`,
  `killDirtyBuffer_dialogCancelKeepsBuffer`,
  `killDirtyBuffer_discardReleasesAndSwitchesToNextMru`,
  `killDirtyBuffer_saveErrorKeepsBufferOpen`,
  `killDirtyBuffer_saveSuccessClosesBuffer`,
  `mxKillBuffer_dirtyEditor_showsTheDialog_discardSwitchesToNextMru`).
  С T-255 текст «Редактировать» — это `contentDescription` иконки, а не
  видимый текст, поэтому `onNodeWithText` не находил узел.
- Стало: хелпер `openEditorFromOutline()` →
  `onNodeWithTag("outline-edit-action").assertIsDisplayed().performClick()`
  (как в `OutlineScreenTest.editAction_callsCallback`, T-255).

**Grep-аудит androidTest:** других ссылок на «Редактировать»/⋮/⌕ outline нет;
`OutlineScreenTest` уже переведён на `outline-edit-action` в T-255.
Maestro-флоу (`.maestro/92,95,100`) тоже уже используют `outline-edit-action` —
флоу не правились.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.buffer.BufferDrawerFlowTest
```

- `BufferDrawerFlowTest`: **14/14 passed, 0 failed** (BUILD SUCCESSFUL in 3m 10s),
  эмулятор `andromacs_test(AVD) - 15` (emulator-5554, тёплый, не гасился).
- `OutlineScreenTest` (смежный, тот же ✎): **70/70 passed, 0 failed**
  (BUILD SUCCESSFUL in 6m 55s).
- JVM-наборы не запускались: правка тест-онли в androidTest, main-код не менялся.
- `memory_pressure -Q`: free 70% до прогона, 67% после (демоны не останавливались).

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): регресс T-255 найден T-258 на baseline |
| 2026-11-24 | Исполнено: 6 вызовов `onNodeWithText(outline_edit)` → `openEditorFromOutline()` (testTag `outline-edit-action`); BufferDrawerFlowTest 14/14, OutlineScreenTest 70/70. Круги: 1; executor flash |
