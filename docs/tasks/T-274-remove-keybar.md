# T-274: Удаление клавиатурной панели KeyBar (S-024 FR-E отозваны)

- **ID:** T-274
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «принимаю», M63 закрыт)
- **Milestone / связь:** M63 / [S-024](../specs/S-024-agenda-and-editor-improvements.md) ред., [S-033](../specs/S-033-outline-raw-view-and-org-tables.md) ред., [S-047](../specs/S-047-emacs-cursor-keys.md) ред.
- **Движок:** не применимо (UI-слой, Org-семантика не затрагивается)

## Цель

По запросу владельца (2026-12-02): убрать панель над системной клавиатурой
(кнопки `Esc`, `Ctrl`, `Alt`, `Shift`, `Tab` и стрелки `← ↑ ↓ →`) полностью.
Панель KeyBar (S-024 FR-E) удаляется из редактора вместе с её
эксклюзивными путями ввода; аппаратные Emacs-комбинации (S-047 FR-3) и
курсор-блок (S-047 FR-5) остаются.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/KeyBar.kt` — удалить.
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt` —
  снять вызов панели и её состояние/хелперы (`activeModifiers`, `imeVisible`,
  `shiftActive`, `logKey`, `insertTab`, `shiftTimestamp`,
  `moveCursorHorizontal/Vertical`, `tryEmacsKeybarCombo`, Shift+свайп);
  убрать проводку `onTableTab`/`onTableMoveColumn` из экрана.
- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt` —
  только комментарии: табличные методы остаются (unit-тесты S-033), UI-триггер
  удалён.
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorScreenTest.kt` —
  удалить два KeyBar-теста.
- `.maestro/106_emacs_keys.yaml`, `.maestro/92_table_edit.yaml` — удалить:
  оба флоу управляют панелью, которой больше нет.
- `app/src/main/java/com/example/andromacs/MainActivity.kt`,
  `app/src/main/java/com/example/andromacs/ui/theme/AppMono.kt` — актуализировать
  комментарии, ссылающиеся на KeyBar.
- спеки S-024/S-033/S-047 (ред. 2026-12-02), STATE, BACKLOG, CHANGELOG.

## AC

- AC-1: в редакторе при открытой IME над клавиатурой нет панели и ни одной
  её кнопки; поле редактора не резервирует 64 dp под панель.
- AC-2: аппаратные Emacs-комбинации (S-047 FR-3) и курсор-блок работают как
  раньше (EditorScreenTest без KeyBar-тестов зелёный).
- AC-3: в коде нет ссылок на `KeyBar`, `ModKey`, `ArrowKey`,
  `keybar-*`-testTag'и, `ui.editor.keybar.*`.
- AC-4: `:app:testDebugUnitTest` и EditorScreenTest зелёные; сборка debug APK
  успешна; visual sanity на эмуляторе: IME открыта, панели нет, текст не
  перекрыт, M-x FAB доступен.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
- `./gradlew :app:assembleDebug`
- visual sanity на эмуляторе (IME открыта, скриншот light/dark).

## Запреты

- Не трогать `EmacsMotion.kt`, `EmacsKeys.kt`, core-модули; табличный движок
  `OrgTable` и VM-методы `onTableTab`/`onTableMoveColumn` не удалять.
- Не менять навигацию и диспетчер «Назад».
- Release-сборку не запускать.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано по запросу владельца: «убери панель над клавиатурой с кнопками… полностью убери» |
| 2026-12-02 | Реализовано: `KeyBar.kt` удалён; сняты вызов панели, `activeModifiers`/`shiftActive`/`imeVisible`, Shift+свайп, IME-перехват Ctrl/Alt, Tab-вставка и экранная проводка табличных операций (VM-методы и unit-тесты S-033 сохранены). Флоу `92_table_edit` и `106_emacs_keys` удалены. Проверки: `:app:testDebugUnitTest` SUCCESS (`:app` 1017/0), `EditorScreenTest` 56/0 (удалены 2 KeyBar-теста), `:app:assembleDebug` SUCCESS; visual sanity light/dark на эмуляторе с открытой IME — панели нет, текст не перекрыт, M-x FAB доступен. Круги: 1; DeepSeek V4.1 Flash (primary) |
| 2026-12-02 | Деплой `c437905` (факты — в [реестре деплоев](../history/deployments.md)); владелец: «принимаю» — AC подтверждён, M63 закрыт, архив — [M63](../history/milestones/M63.md) |

### Самопроверка по AC

- AC-1: скриншоты light/dark 2026-12-02 — IME открыта, между текстом и
  клавиатурой панели нет; `uiautomator dump` — `keybar` 0 совпадений.
- AC-2: `EditorScreenTest` 56/0, аппаратные Emacs-тесты (`emacsHardware_*`)
  и курсор-блок зелёные.
- AC-3: `grep -rni keybar app/src` — только исторические комментарии в тесте
  и VM; `ModKey`/`ArrowKey`/`ui.editor.keybar.*` в main-коде отсутствуют.
- AC-4: сборка debug APK успешна; visual sanity + M-x sheet открывается.
