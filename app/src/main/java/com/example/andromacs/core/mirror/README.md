# com.example.andromacs.core.mirror

Приватное зеркало `.org`-файлов (S-003, M2).

- Файловое хранилище (`MirrorStore`, `rootIdToDirName`, path validation) живёт в
  чистом JVM-модуле `:core:io` (`com.example.andromacs.core.io.mirror`) — ADR-0009,
  поэтому операции с tmp-каталогом тестируются без Android SDK.
- Здесь только Android-обвязка: `AndroidMirrorStore.create(context)` →
  `filesDir/mirror`.
- Структура: `filesDir/mirror/<rootIdToDirName(folder_root_id)>/<relativePath>`;
  пересоздаётся из SAF (ADR-0002/0003).
- Статус: T-016 (M2) — скелет (`ensureDir`, `read`, `writeAtomically`, `deletePath`,
  `clearAll`). Sync/manifest — T-017/T-018.
