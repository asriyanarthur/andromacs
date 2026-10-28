# com.example.andromacs.feature.files

Экран списка файлов: выбор папки, скан, список, статус синхронизации.

- Спека: S-002 (M1), S-003 (M2).
- Статус: T-011…T-019.
  - Выбор папки → скан (`FolderSetupViewModel`, `FolderSetupState`).
  - Экран списка: заголовок, счётчик, `last_scan_at`, warnings, `LazyColumn`
    (`relativePath` как ключ), `FileListItem` (имя/путь, размер, mtime),
    сортировка по mtime desc (`OrgFileSorting` из `:core:io`).
  - Тап по файлу — toast-заглушка до M3 (outline).
  - «Папка недоступна» (`FolderUnavailable`): причина, «Повторить», «Выбрать другую папку».
  - T-019: после каждого скана — sync зеркала; `MirrorStatus` показывает copied/unchanged,
    «Изменено снаружи: N» с раскрывающейся секцией (путь, old/new hash/size/mtime),
    deleted/orphans/warnings. Действий «Моя/Внешняя/Копия» нет — M4.
- T-020 — WorkManager/фоновая синхронизация; отдельный `FilesViewModel` — при навигации (M3).
