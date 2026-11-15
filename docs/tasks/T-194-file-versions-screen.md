# T-194: Экран «История версий» — список, просмотр, восстановление

- **ID:** T-194
- **Статус:** `done` (2026-11-15; check.sh SUCCESS, +16 тестов VM, +3
  ScreenCodec round-trip в NavStateTest; отклонения: round-trip в
  NavStateTest вместо отсутствующего ScreenCodecTest; интерфейс
  `VersionHistory` + `GitVersioning.status()` вместо `isHistoryAvailable`;
  Robolectric-тест экрана не добавлялся — compose-ui-test только в androidTest)
- **Milestone:** M42
- **Связь со спецификацией:** S-035 (FR-E, FR-F, FR-G, FR-H; TC-4; AC-4 частично, AC-7 частично)

## Контекст

T-192 дал `:core:git`, T-193 — `GitVersioning` в `AppContainer`
(публичные методы `history/content/commitNowSync/resetHistory`, автокоммиты,
настройка `git_history_enabled`). Эта задача — UI: вход из меню outline,
экран списка версий файла, просмотр текста версии, восстановление через
`SafSavePipeline.save()` (конфликт-детекция сохраняется), сброс истории при
повреждении. Навигация — типизированный стек ADR-0019 (без Compose
Navigation).

Точки, найденные разведкой (проверить чтением кода):
- Роуты: `app/.../ui/navigation/Screen.kt:27-121` — sealed interface; пример
  `data class Outline(val path: String, val initialStartLine: Int? = null, val initialFocus: Boolean = true) : Screen`
  (:45-49); `ScreenCodec` — теги :144-155, `encode` :160-196, `decode`
  :199-247; `NavState`/`NavStateSaver` — `ui/navigation/NavState.kt:18-89`.
- Диспетчер экранов: `app/.../ui/AppRoot.kt:255-425` — `when (val screen =
  navState.top)`; пример ветки `is Screen.Outline -> OutlineRoute(...)`
  (:395-424); drawer показывается для Outline/Agenda/Search (:126-128);
  back-guard/AppLog `ui.<x>.back` (:241-248).
- Меню «⋮» outline: `app/.../feature/outline/OutlineScreen.kt:438-492` —
  пункты «Свернуть всё» (:446), «Развернуть всё» (:454), «Сужение» (:462,
  testTag `outline-narrow`), «Запрос к движку» (:472), «Clock out» (:480,
  условный) — образец условного пункта.
- Save-контур: `SafSavePipeline.save(relativePath, bytes): SaveOutcome`
  (`core/mirror/SafSavePipeline.kt:59`); `SaveOutcome.Saved/Conflict/Error`
  (`core/io/.../save/SavePipeline.kt:45-60`); после `Saved` ворота
  `onMirrorChanged`/`onIndexInvalidated` уже вызваны внутри pipeline —
  индекс/повестка обновятся сами.
- Моноширинный шрифт: `app/.../ui/theme/AppMono.kt` (ADR-0021).
- Журнал: `AppLog.event/measureSuspend` (`core/logging/AppLog.kt:11-49`).

## Описание работы

1. **Навигация** (ADR-0019, 4 правки):
   - `Screen.kt`: `data class FileVersions(val path: String) : Screen` и
     `data class VersionView(val path: String, val hash: String) : Screen`
     (или один экран с внутренним состоянием — на усмотрение, но «Назад» из
     просмотра версии должен возвращать в список, а из списка — в outline;
     со стеком Screen это два роута);
   - `ScreenCodec`: новые теги + encode/decode (паттерн существующих);
   - `AppRoot.kt`: ветки `when` → `FileVersionsRoute(...)`/`VersionViewRoute(...)`;
     drawer для этих экранов НЕ показывать; back — штатный pop стека;
   - переход из outline: callback `onOpenVersions(path)` из `OutlineRoute`
     в `AppRoot` (push `Screen.FileVersions`).
2. **Вход в outline**: пункт «История версий» (testTag `outline-versions`)
   в меню «⋮» `OutlineScreen.kt:438-492`; виден, когда история доступна
   (зеркало включено, папка выбрана, `git_history_enabled` — доступность
   спросить у `GitVersioning`, например `isHistoryAvailable(): Boolean`);
   событие `ui.versions.open` при тапе.
3. **`FileVersionsViewModel`** (`feature/versions/`):
   - `UiState`: `Loading` / `Versions(path, List<VersionItem(hash, shortHash,
     dateText, message)>)` / `Empty(path)` / `Disabled` (история выключена —
     с действием «Включить» → push `Screen.Settings`) / `Unavailable`
     (зеркало/папка) / `Error(message, canReset=true)`;
   - загрузка: `gitVersioning.history(path, limit=100)`; `Corrupt` →
     `Error`; `Failed` → `Error`; пустой список → `Empty` (текст «История
     пока пуста — появится после первого сохранения или синхронизации»);
   - `restore(hash)`: (1) `gitVersioning.commitNowSync(trigger="pre-restore")`
     — флаш текущего состояния; (2) `content(path, hash)` → `Missing` →
     ошибка «В этой версии файла нет»; (3)
     `saveRepository.save(path, bytes)` (вне UI-потока, ioDispatcher);
     (4) `Saved` → `AppLog.event("ui.versions.restore")`, результат
     «Восстановлено» (экран закрывается возвратом в outline; outline
     перечитывает файл — тем же механизмом, что после редактора,
     `MainActivity`/`AppRoot` — проверить, как outline обновляется после
     возврата из Editor, и переиспользовать); `Conflict` →
     `ui.versions.restore_conflict` + сообщение «Файл изменён вне
     приложения — выполните синхронизацию и повторите» (без записи);
     `Error` → текст ошибки; (5) после успеха — коммит
     `restore: <path> @ <shortHash>` (`commitNowSync`);
   - `resetHistory()`: `gitVersioning.resetHistory()` → `ui.versions.reset`
     → перезагрузка списка;
   - диалог подтверждения — состояние VM (`confirmRestore: VersionItem?`).
4. **`FileVersionsScreen` / `VersionViewScreen`** (Compose):
   - список: строка версии — «<dd.MM.yyyy HH:mm> · #<shortHash>» +
     сообщение (`bodySmall`, `onSurfaceVariant`); testTag `versions-item-<index>`,
     список `versions-list`; тап → `VersionView`;
   - `VersionView`: шапка «Версия от <дата> (#<short>)», текст — `AppMono`,
     вертикальный скролл, testTag `version-view`; кнопка «Восстановить эту
     версию» (`version-restore`) → диалог («Заменить текущее содержимое
     <path> версией от <дата>?», «Отмена»/«Восстановить», testTag
     `version-restore-confirm`);
   - состояния `Empty/Disabled/Unavailable/Error` — тексты + действия
     (`versions-empty`, `versions-disabled`, `versions-error`,
     `versions-reset`); снэкбар/сообщение результата восстановления;
   - строки — в строковые ресурсы (ru).
5. **Тесты** (TC-4) — `app/src/test/java/.../feature/versions/FileVersionsViewModelTest.kt`
   (+ Robolectric-тест экрана, если паттерн `SettingsScreenTest`/`OutlineScreenTest`
   применим): фейк `GitVersioning`-контракта (или интерфейс) + фейк
   `EditorSaveRepository`:
   - загрузка → `Versions` (порядок, формат даты), `Empty`, `Disabled`,
     `Error(canReset)` для Corrupt;
   - restore Saved → save вызван с байтами версии, событие restore, коммит
     `restore:`;
   - restore Conflict → save-запись не повторена, сообщение конфликта,
     событие restore_conflict;
   - restore Missing → ошибка «В этой версии файла нет»;
   - pre-restore флаш вызывается до save;
   - resetHistory → список пересоздан;
   - `ScreenCodec`: encode/decode `FileVersions`/`VersionView` round-trip
     (существующий контур тестов навигации — найти `ScreenCodecTest` и
     дополнить).

## Acceptance criteria

- AC-1: пункт «История версий» в меню «⋮» outline открывает экран списка
  версий текущего файла; «Назад» из списка → outline, из просмотра версии →
  список (типизированный стек, drawer не показывается).
- AC-2: список — дата/время, сообщение, короткий hash, новые первыми,
  лимит 100; состояния Empty/Disabled/Unavailable/Error с текстами и
  действиями; все testTag'и из п.4 на месте.
- AC-3: просмотр версии — текст моноширинно (`AppMono`), read-only.
- AC-4: восстановление: флаш → save через `SafSavePipeline` → успех
  закрывает экран, outline показывает восстановленный текст, индекс/повестка
  обновляются существующими воротами; Conflict — честное сообщение, файл не
  тронут; после успеха — коммит `restore: …`.
- AC-5: Error+«Сбросить историю» пересоздаёт репозиторий (reset из T-192/193).
- AC-6: `scripts/check.sh` SUCCESS; новые unit-тесты зелёные (≥12);
  `ScreenCodec` round-trip покрыт.

## Definition of done

- AC выполнены; `./scripts/check.sh` зелёный
  (`JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk"`).
- CHANGELOG.md обновлён (пользовательская фича).
- **НЕ редактировать** `docs/STATE.md`, `docs/BACKLOG.md`, `docs/tasks/*`,
  `docs/specs/*`; **не коммитить**; **не запускать** Maestro/эмулятор
  (E2E — T-195/tester); демоны Gradle не останавливать.

## Необходимые тесты

- Unit/Robolectric `:app` (п.5). E2E-флоу пишет T-195.

## Риски

- Outline может не перечитать файл после возврата с экрана версий →
  проверить существующий механизм возврата из Editor (`MainActivity`/
  `AppRoot`, T-129) и переиспользовать; иначе восстановление «не видно».
- `Screen`-стек: не сломать `rememberSaveable`/`ScreenCodec` (round-trip
  тест обязателен).
- Длинные тексты версий (home.org ~400 КБ) в Compose — простой
  `Text`+verticalScroll может тормозить; приемлемо для v1 (просмотр редкий),
  при деградации — ленивая нарезка (не делать сразу).

## Зависимости

- От: T-192, T-193; на: T-195.

## Оценка сложности

L (3+ дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/navigation/Screen.kt`, `ScreenCodec`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt` (+ViewModel-колбэк)
- `app/src/main/java/com/example/andromacs/feature/versions/*` (новые)
- строковые ресурсы; тесты `app/src/test/java/...`
- `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary, по S-035/ADR-0022) |
| 2026-11-15 | Реализовано executor'ом: Screen.FileVersions/VersionView, экран+VM, пункт меню outline, restore по FR-G; 19 новых тестов; статус done |
