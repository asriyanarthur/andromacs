# com.example.andromacs.core.io

Android-специфичный слой ввода-вывода: адаптер над SAF (`DocumentsContract`, `ContentResolver`),
чтение/запись потоков, обёртки разрешений.

Чистая логика (fingerprint, детекция изменений) живёт в JVM-модуле `:core:io`
(ADR-0009) и переиспользуется отсюда.

- Спеки: S-002 (скан/доступ), S-003 (потоковое копирование/хэш).
- Статус: T-011…T-015 (M1, завершён с оговоркой — устройство не проверено).
  - `FolderAccess`/`SafFolderAccess` — persistable READ|WRITE, `treeDocumentId`,
    `checkAccess` с причинами (`FolderAccessCheck`: доступ отозван / папка отсутствует /
    ошибка провайдера; классификация — чистый `FolderAccessErrors` в `:core:io`).
  - `FolderScanner`/`SafFolderScanner` — рекурсивный скан на `Dispatchers.IO`:
    `SafDocumentTreeSource` (один cursor-запрос на директорию) + чистая логика
    `FolderTreeScanner` из `:core:io` (ADR-0011).
