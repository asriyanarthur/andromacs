# T-269: Курсор-блок + тумблер настройки (S-047 FR-5)

- **ID:** T-269
- **Статус:** `done` (2026-12-02)
- **Milestone / связь:** M62 / [S-047](../specs/S-047-emacs-cursor-keys.md) FR-5/FR-5a/FR-5b
- **Движок:** нативно

## Цель

Курсор редактора — полупрозрачный блок на символе (как в Emacs), тумблер
«Курсор блоком (как в Emacs)» в настройках (дефолт ON, OQ-S047-2 принят
спекой). OFF — текущая палочка 1:1.

## Файлы

- `app/src/main/java/com/example/andromacs/core/settings/FolderSettings.kt`
  (+`emacsBlockCursor: Boolean = true`)
- `app/src/main/java/com/example/andromacs/core/settings/FolderSettingsRepository.kt`
  (+`writeEmacsBlockCursor`)
- `app/src/main/java/com/example/andromacs/core/settings/DataStoreFolderSettingsRepository.kt`
  (ключ `emacs_block_cursor`; дефолт true = ключ отсутствует, паттерн
  `writeFontSize`)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
  (+`blockCursorChanges: Flow<Boolean>`, паттерн `fontSizeChanges`)
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`
  (state-поле + `onBlockCursorChange`, паттерн `onGitHistoryEnabledChange`)
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`
  (Switch-строка в секции Appearance, testTag `settings-block-cursor`)
- `app/src/main/res/values/strings.xml` (+лейбл/хинт; проверить values-en)
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (collect →
  `EditorRoute`)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
  (prop `blockCursorEnabled: Boolean = true` через Route/Screen/Content;
  draw-слой)
- тесты: `EditorScreenTest` (рендер ON/OFF), unit настроек (паттерн
  существующих тестов `fontSize`/репозитория)
- запрещены: `KeyBar.kt`, VM, core-модули, `EmacsMotion.kt`, `EmacsKeys.kt`.

## Контракт рендера

- `cursorBrush = SolidColor(if (blockCursorEnabled) Color.Transparent else
  MaterialTheme.colorScheme.primary)` — палочка скрыта при ON.
- `Modifier.drawWithContent` на BasicTextField ПОСЛЕ `.padding(...)` (draw
  в координатах текста, скроллится вместе с содержимым): при ON —
  `drawRect(primary.copy(alpha = 0.35f))` по `layout.getBoundingBox(offset)`,
  offset = `fieldValue.selection.start`, кламп `offset.coerceAtMost(
  text.length - 1)` (прецедент T-235); offset == text.length — блок справа
  от последнего символа; пустой текст — узкая полоса (ширина ~2 dp, высота
  строки); нулевая ширина box (позиция `\n`) — минимальная ширина ~2 dp.
  Затем `drawContent()`. При OFF — слой не рисует ничего.
- Блок рисуется ПОД текстом/выделением (до `drawContent()`), скругление 2 dp.
- Моргания нет (FR-5a). Тумблер применяется сразу (DataStore flow) и
  переживает смерть процесса.

## AC

- AC-1: ON — блок на символе курсора; OFF — палочка как до спеки
  (instrumented-тест рендера, паттерн OccurVisualTest).
- AC-2: пустой текст / курсор в конце текста / конец строки — без краша
  (тесты, прецедент T-235).
- AC-3: тумблер в настройках работает, персистируется (unit репозитория/VM),
  testTag `settings-block-cursor`.
- AC-4: visual sanity на эмуляторе: скриншоты light+dark с IME, блок читаем,
  текст не перекрыт; `:app:testDebugUnitTest` + затронутые instrumented —
  зелёные.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
- visual sanity: установка APK, скриншоты light+dark (docs/15 § «Режимы» п.2).
- НЕ запускать: полный сьют/check.sh (T-270).

## Запреты

- Не менять поведение клавиш (T-268 готово); не трогать faces/find-подсветку
  (блок — отдельный слой под текстом).
- Не добавлять зависимостей.

## История

| Дата | Что |
|---|---|
| 2026-12-01 | Создано (S-047 accepted) |
| 2026-12-02 | Реализовано: `emacs_block_cursor` (FolderSettings/репозиторий/DataStore-ключ, absent=ON), `blockCursorChanges` в AppContainer, тумблер в SettingsScreen (testTag settings-block-cursor), drawWithContent-слой + cursorBrush Transparent при ON; `cellAdvance` — ширина ячейки у `\n`/пустых строк (visual-фикс: блок не вырождается в палочку). Интерфейс репозитория: +метод, обновлены 8 test-fake'ов (прецедент writeFontSize). Проверки: DataStore-тест + SettingsViewModelTest 2 новых, :app:testDebugUnitTest зелёный; EditorScreenTest+SettingsScreenTest 66/0 (рендер-тесты: toggle-diff, pixel-width у \n, empty/end); visual sanity light+dark с IME — блок читаем, KeyBar/faces целы, тумблер ниже статус-бара (uiautomator bounds [42,820][656,883]). Круги: 1; qwen4-max (primary) |
