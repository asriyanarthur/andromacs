# T-119: Настройка ключевых слов TODO в «Настройках» (S-021)

- **ID:** T-119
- **Статус:** `done`
- **Milestone:** M23
- **Связь со спецификацией:** S-021 (FR-2, FR-3, FR-8)

## Контекст

Настройки приложения живут в DataStore (`settings`) и читаются в одном экране
«Настройки» (`feature/settings`), который сейчас умеет только движок Emacs.
Пользователь хочет задать свои workflow-ключи (S-021 FR-8). Разбор и валидация
формата уже есть в `:core:parser` (T-117: `TodoKeywordSpec`).

Спека: [S-021](../specs/S-021-todo-keywords-config.md).

## Описание работы

В `:app`:

1. **Хранение:**
   - `FolderSettings` — новое поле `todoKeywords: String?` (сырая строка
     настройки; `null`/пусто = умолчание), с обновлённым KDoc;
   - `FolderSettingsRepository` — новый метод
     `suspend fun writeTodoKeywords(text: String?)` (документировать: `null` или
     пустая строка = умолчание);
   - `DataStoreFolderSettingsRepository` — ключ `todo_keywords`
     (`stringPreferencesKey`), запись/чтение; при `null`/пустом — ключ
     удаляется;
   - `readFolderSettings()` возвращает сохранённую строку как есть.
2. **Экран настроек** (`SettingsViewModel` + `SettingsScreen`):
   - состояние: `todoKeywordsDraft: String`, `todoKeywordsError: String?`
     (текст ошибки из `TodoKeywordSpec.parse`), `todoKeywordsSaved: String?`;
   - `onTodoKeywordsChanged(text)` — обновляет черновик, пересчитывает ошибку
     (пустая строка — без ошибки, это «умолчание»);
   - `saveTodoKeywords()` — валидирует; при ошибке — показывает её и **не
     сохраняет**; при успехе — `settingsRepository.writeTodoKeywords(...)`,
     событие в журнал (`ui.settings.todo_keywords_save`), уведомление
     «Сохранено»;
   - `resetTodoKeywords()` — черновик = строка по умолчанию
     (`TodoKeywordSpec.format(TodoKeywordSet.DEFAULT)`), затем сохранение;
   - UI: раздел «Ключевые слова TODO» — `OutlinedTextField` (одна строка,
     `testTag = "settings-todo-keywords"`), подсказка формата
     («Формат Emacs: `TODO NEXT | DONE CANCELLED CANCEL` — `|` отделяет
     завершённые»), под полем — текст ошибки (если есть) или «Сейчас: …»
     (действующий набор, когда поле пустое), кнопки «Сохранить ключевые
     слова» (`testTag = "settings-todo-keywords-save"`) и «Сбросить»
     (`testTag = "settings-todo-keywords-reset"`).
   - строки — в `app/src/main/res/values/strings.xml` (без новых зависимостей).
3. Разбор/формат берутся из `:core:parser` (`TodoKeywordSpec`), логика
   ViewModel — чистая и тестируемая на JVM.

## Acceptance criteria

- AC-1: строка `TODO NEXT WAITING | DONE CANCELLED` сохраняется в DataStore и
  читается обратно без изменений.
- AC-2: пустая строка = умолчание (ключ не хранится, чтение даёт `null`).
- AC-3: некорректная строка (нет активных слов, повтор, пробел в слове) **не**
  сохраняется, в UI показывается причина.
- AC-4: «Сбросить» возвращает строку по умолчанию и сохраняет её.
- AC-5: настройка переживает перезапуск приложения (DataStore).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.

## Необходимые тесты

- unit (`:app`): `SettingsViewModelTest` — валидация, сохранение, отказ на
  некорректном вводе, сброс (фейковый репозиторий);
- unit (`:app`): `DataStoreFolderSettingsRepositoryTest` (если есть аналог в
  проекте — см. существующие тесты настроек) — чтение/запись `todo_keywords`.

## Риски

- Экран настроек уже большой → раздел добавляется компактным блоком, без
  новых экранов и без новых зависимостей.

## Зависимости

- От: T-117 (модель и разбор), T-119 использует существующий
  `SettingsViewModel`/`SettingsScreen`.
- На: T-120 (проводка настройки в разбор/индекс/повестку).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/settings/FolderSettings.kt`
- `app/src/main/java/com/example/andromacs/core/settings/FolderSettingsRepository.kt`
- `app/src/main/java/com/example/andromacs/core/settings/DataStoreFolderSettingsRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/settings/SettingsViewModelTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-13 | Создано |
| 2026-11-13 | **Сделано:** `FolderSettings.todoKeywords` + `FolderSettingsRepository.writeTodoKeywords` + ключ DataStore `todo_keywords`; `SettingsViewModel` (`onTodoKeywordsChanged`, `saveTodoKeywords`, `resetTodoKeywords`, ошибка под полем, `SettingsNotice.TODO_KEYWORDS_SAVED`); раздел «Ключевые слова TODO» в `SettingsScreen` (+ строки в `strings.xml`). Тесты: `SettingsViewModelTest` (+6), `DataStoreFolderSettingsRepositoryTest` (+1). |
