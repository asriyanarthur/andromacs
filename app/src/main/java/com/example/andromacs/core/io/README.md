# com.example.andromacs.core.io

Android-специфичный слой ввода-вывода: адаптер над SAF (`DocumentsContract`, `ContentResolver`),
чтение/запись потоков, обёртки разрешений.

Чистая логика (fingerprint, детекция изменений) живёт в JVM-модуле `:core:io`
(ADR-0009) и переиспользуется отсюда.

- Спеки: S-002 (скан), S-003 (потоковое копирование/хэш).
- Статус: T-011/T-012 (M1) — `FolderAccess` (интерфейс) и `SafFolderAccess`:
  persistable READ|WRITE-разрешение, `treeDocumentId` (`folder_root_id`),
  проверка доступности дерева. Обход дерева — через `DocumentsContract`
  (ADR-0011). SAF-скан — T-013 (M1).
