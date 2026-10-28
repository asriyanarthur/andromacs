# com.example.andromacs.core.io

Android-специфичный слой ввода-вывода: адаптер над SAF (`DocumentsContract`, `ContentResolver`),
чтение/запись потоков, обёртки разрешений.

Чистая логика (fingerprint, детекция изменений) живёт в JVM-модуле `:core:io`
(ADR-0009) и переиспользуется отсюда.

- Спеки: S-002 (скан), S-003 (потоковое копирование/хэш).
- Статус: T-011/T-012/T-013 (M1).
  - `FolderAccess`/`SafFolderAccess` — persistable READ|WRITE, `treeDocumentId`,
    проверка доступности дерева.
  - `FolderScanner`/`SafFolderScanner` — рекурсивный скан на `Dispatchers.IO`:
    `SafDocumentTreeSource` (один cursor-запрос на директорию) + чистая логика
    `FolderTreeScanner` из `:core:io` (ADR-0011).
