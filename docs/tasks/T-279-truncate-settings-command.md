# T-279: toggle-truncate-lines — настройка и команда M-x

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-279
- **Статус:** `done` (2026-12-02)
- **Milestone:** M65
- **Связь со спецификацией:** [S-048](../specs/S-048-toggle-truncate-lines.md)
  (FR-1, FR-1a, FR-1b, FR-3, FR-3a, FR-6; AC-1…AC-3)
- **Обоснование выбора движка:** `Rust/нативно` — UI-слой отображения и
  настройка приложения, Org-семантика не затрагивается; Emacs-sidecar не
  требуется (ADR-0005, R-ENGINE не применим к Org-фиче).

## Контекст

S-048 принята 2026-12-02 («apply»). Нужна команда M-x `toggle-truncate-lines`
в палитре редактора и персистентная настройка (паттерн
`emacs_block_cursor`, S-047 FR-5/T-269). Задача 1/2: реестр, настройка,
проводка до экрана. Сам рендер (softWrap/горизонтальный скролл) — T-280.

## Описание работы

1. `FolderSettings`: поле `truncateLines: Boolean = false` + KDoc (ключ
   `truncate_lines`, S-048 FR-3).
2. `FolderSettingsRepository`: `suspend fun writeTruncateLines(enabled: Boolean)`.
3. `DataStoreFolderSettingsRepository`: чтение `preferences[Keys.TRUNCATE_LINES]
   ?: false`; запись — `true` ставит ключ, `false` удаляет (дефолт стирает
   ключ, паттерн `writeEmacsBlockCursor`); KDoc списка ключей + `Keys`.
4. `AppContainer`: `truncateLinesChanges: Flow<Boolean>` (map + 
   `distinctUntilChanged`, паттерн `blockCursorChanges`).
5. `MxCommands`: `const val TOGGLE_TRUNCATE_LINES = "toggle-truncate-lines"`;
   запись в `EDITOR_FILE` (`kind = FILE`,
   `descriptionRes = R.string.mx_desc_toggle_truncate_lines`,
   `aliases = listOf("перенос строк", "обрезать строки", "truncate", "wrap")`);
   `forEditor()` 19→20, KDoc-счётчики; `ALL`/`forAgenda`/`forOccur`/
   `forClocktable` — без изменений.
6. `strings.xml`: `mx_desc_toggle_truncate_lines` —
   «Обрезать длинные строки (без переноса)».
7. `AppRoot`: `collectAsState(initial = false)` потока; в `EditorRoute` —
   `truncateLinesEnabled` и `onToggleTruncateLines = { scope.launch {
   container.folderSettingsRepository.writeTruncateLines(!truncateLinesEnabled) } }`
   (`rememberCoroutineScope`).
8. `EditorScreen.kt`: `EditorRoute`/`EditorScreen`/`EditorContent` получают
   `truncateLinesEnabled: Boolean = false` и `onToggleTruncateLines: () -> Unit = {}`;
   диспетчер `runMxCommand`: `MxCommands.TOGGLE_TRUNCATE_LINES ->
   onToggleTruncateLines()`. Рендер не меняется (T-280).

## Acceptance criteria

- **AC-1.** `MxCommands.forEditor()` = 20 команд, `EDITOR_FILE` = 5;
  `toggle-truncate-lines` присутствует (kind FILE, описание ≠ 0, алиасы ≠
  пусто); отсутствует в `ALL`, `forAgenda`, `forOccur`, `forClocktable`.
- **AC-2.** DataStore: отсутствие ключа = `truncateLines=false`; запись
  `true`/`false` читается обратно; `false` стирает ключ (unit).
- **AC-3.** `:app:testDebugUnitTest` зелёный; сборка не сломана; палитра
  редактора показывает команду и вызывает колбэк (instrumented — T-280).
- **AC-4.** Журнал: исполнение логируется существующим `ui.mx.command`
  (target=buffer) — проверяется в T-280.

## Проверки

- `./gradlew :app:testDebugUnitTest` (JAVA_HOME/ANDROID_HOME — AGENTS.md).
- `./gradlew :app:assembleDebug` перед деплоем.
- R-INSTR: instrumented-тесты в этой задаче не меняются — не гоняются.
- R-REVIEW: `git diff --stat` + ключевые ханки до коммита.
- Деплой (R-DEPLOY): build после коммита → cp в папку тестирования → shasum
  → строка в `docs/history/deployments.md`.

## Запреты

- Не менять рендер `BasicTextField` (softWrap/horizontalScroll) — это T-280.
- Не менять `ALL`/`forAgenda`/`forOccur`/`forClocktable` и их тесты.
- Не менять схему Room, save-pipeline, `:core:editor`.
- Не добавлять зависимости.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано (S-048 accepted 2026-12-02 «apply») |
| 2026-12-02 | Выполнено: настройка `truncate_lines` + `writeTruncateLines` + поток `truncateLinesChanges`; команда `toggle-truncate-lines` в `EDITOR_FILE`/`forEditor` (20), строка описания; проводка AppRoot→EditorRoute→EditorContent + диспетчер; unit-фейки дополнены. Проверки: `:app:testDebugUnitTest` — 1026/0. Деплой — в этом же цикле (R-DEPLOY). |

> Круги: 1; модель основной сессии (deepseek-flash).
