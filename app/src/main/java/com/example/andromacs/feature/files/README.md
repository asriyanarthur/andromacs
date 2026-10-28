# com.example.andromacs.feature.files

Экран списка файлов: выбор папки, скан, список, статус синхронизации.

- Спека: S-002 (M1), статус конфликтов — S-003 (M2).
- Статус: T-011…T-015 (M1, завершён с оговоркой — устройство не проверено).
  - Выбор папки → скан (`FolderSetupViewModel`, `FolderSetupState`).
  - Экран списка: заголовок, счётчик, `last_scan_at`, warnings, `LazyColumn`
    (`relativePath` как ключ), `FileListItem` (имя/путь, размер, mtime),
    сортировка по mtime desc (`OrgFileSorting` из `:core:io`).
  - Тап по файлу — toast-заглушка до M3 (outline).
  - «Папка недоступна» (`FolderUnavailable`): причина, «Повторить», «Выбрать другую папку»;
    настройки/файлы не стираются (OQ-011).
- T-015 закрыл M1; M2/T-016 — зеркало. Отдельный `FilesViewModel` — при появлении навигации (M3).
