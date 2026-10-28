# com.example.andromacs.core.settings

Настройки приложения: DataStore Preferences (folder_uri, root id, статус синхронизации, флаги движка M8+).

- Спеки: S-002 (T-011/T-012), S-003 (статус sync).
- Статус: `FolderSettingsRepository` (интерфейс) + `DataStoreFolderSettingsRepository`
  с ключом `folder_uri` реализованы в T-011. `folder_root_id` и `last_scan_at`
  (T-012/T-013) ещё не добавлены.
- Файл DataStore: `settings`.
