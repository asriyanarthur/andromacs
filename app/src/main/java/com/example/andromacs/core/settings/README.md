# com.example.andromacs.core.settings

Настройки приложения: DataStore Preferences (folder_uri, root id, статус синхронизации, флаги движка M8+).

- Спеки: S-002 (T-011/T-012), S-003 (статус sync).
- Статус: `FolderSettingsRepository` (интерфейс) + `DataStoreFolderSettingsRepository`
  с ключами `folder_uri`, `folder_root_id`, `last_scan_at` (T-012).
  `FolderSettings` — снапшот настроек; `saveFolder` сбрасывает `last_scan_at`,
  `writeLastScanAt` вызывается сканером (T-013).
- T-046: `emacs_engine_enabled` (Boolean, default `false`) +
  `emacs_engine_command` (String, default `null`); пишутся через
  `writeEmacsEngineEnabled`/`writeEmacsEngineCommand`, движок пересоздаётся
  `AppContainer.refreshEmacsEngine()`. Android-часть не проверялась (нет SDK).
- Файл DataStore: `settings`.
