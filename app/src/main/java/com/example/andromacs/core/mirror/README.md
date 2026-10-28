# com.example.andromacs.core.mirror

Приватное зеркало `.org`-файлов (S-003, M2).

- Файловое хранилище (`MirrorStore`, `rootIdToDirName`, path validation), `FileStateStore`,
  `MirrorSyncEngine` и orphan-политика живут в чистом JVM-модуле `:core:io`
  (`com.example.andromacs.core.io.mirror`) — ADR-0009.
- Здесь Android-обвязка:
  - `AndroidMirrorStore.create(context)` → `MirrorStore(filesDir/mirror)`;
  - `SafMirrorSyncEngine` (`FolderSync`) — синхронизация уже полученного скана на
    `Dispatchers.IO` (T-018/T-019), плюс convenience `sync(folderUri, rootId)` со
    сканом для T-020;
  - `SafMirrorContentSource` открывает `contentResolver.openInputStream` по
    `documentId` из скана.
- Структура: `filesDir/mirror/<rootIdToDirName(folder_root_id)>/<relativePath>`,
  manifest `state.tsv` в корне; пересоздаётся из SAF (ADR-0002/0003).
- T-019: удалённый снаружи файл остаётся в зеркале один полный sync, затем удаляется
  как сирота; при неполном скане удаления/cleanup не выполняются.
- Статус: T-016…T-019 (M2). Планировщик/WorkManager — T-020. Android-обвязка
  не проверена на устройстве (нет SDK).
