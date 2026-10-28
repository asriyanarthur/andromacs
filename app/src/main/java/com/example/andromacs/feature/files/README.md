# com.example.andromacs.feature.files

Экран списка файлов: выбор папки, скан, список, статус синхронизации.

- Спека: S-002 (M1), статус конфликтов — S-003 (M2).
- Статус: T-011…T-014 (M1).
  - Выбор папки → скан (`FolderSetupViewModel`, `FolderSetupState`).
  - Экран списка: заголовок, счётчик, `last_scan_at`, warnings, `LazyColumn`
    (`relativePath` как ключ), `FileListItem` (имя/путь, размер, mtime),
    сортировка по mtime desc (`OrgFileSorting` из `:core:io`).
  - Тап по файлу — toast-заглушка до M3 (outline).
- T-015 — недоступная папка; отдельный `FilesViewModel` — при появлении навигации (M3).
