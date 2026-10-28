# com.example.andromacs.core.mirror

Приватное зеркало `.org`-файлов (S-003, M2).

- Файловое хранилище (`MirrorStore`, `rootIdToDirName`, path validation) и
  `FileStateStore`/`MirrorSyncEngine` живут в чистом JVM-модуле `:core:io`
  (`com.example.andromacs.core.io.mirror`) — ADR-0009.
- Здесь Android-обвязка:
  - `AndroidMirrorStore.create(context)` → `MirrorStore(filesDir/mirror)`;
  - `SafMirrorSyncEngine` — скан SAF + `SafMirrorContentSource` + sync на
    `Dispatchers.IO` (T-018);
  - `SafMirrorContentSource` открывает `contentResolver.openInputStream` по
    `documentId` из скана.
- Структура: `filesDir/mirror/<rootIdToDirName(folder_root_id)>/<relativePath>`,
  manifest `state.tsv` в корне; пересоздаётся из SAF (ADR-0002/0003).
- Статус: T-016…T-018 (M2). Планировщик/WorkManager — T-020. Android-обвязка
  не проверена на устройстве (нет SDK).
