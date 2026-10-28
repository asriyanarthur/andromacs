# com.example.andromacs.feature.files

Экран списка файлов: выбор папки, скан, список, статус синхронизации.

- Спека: S-002 (M1), статус конфликтов — S-003 (M2).
- Статус: T-011 (M1) — выбор папки и заглушка «папка выбрана» реализованы:
  `FolderSetupRoute`, `FolderSetupScreen`, `FolderSetupState`, `FolderSetupViewModel`.
- T-013 — рекурсивный скан; T-014 — список файлов; T-015 — недоступная папка.
