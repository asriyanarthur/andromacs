# T-049: Ревизии зеркала и закрытие M8 (M8)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-049
- **Статус:** done (JVM-логика проверена; Android-обвязка/реальный движок не проверялись — нет SDK)
- **Milestone:** M8
- **Связь со спецификацией:** S-008

## Контекст

Перед запросами движку нужны актуальные sha/revision; движок не должен получать
содержимое файлов (ADR-0006). Это последняя задача M8.

## Политика синхронизации (решение)

**Источник истины — manifest зеркала.** `MirrorToEngineSync` держит в памяти только
«известные движку ревизии» (`path → revision`) и при каждом вызове сравнивает их с
текущим `FileState`:

- путь неизвестен движку → `file/index(path, hash, revision)`;
- путь известен, ревизия изменилась → `file/changed(path, revision)`, **без**
  `range`/`patch` (у mirror-sync нет строчного патча; движок перечитывает файл из
  зеркала сам);
- ревизия совпадает → ничего;
- удалённый файл → забывается локально, протокол v1 не имеет `file/delete`
  (ограничение задокументировано);
- путь вне зеркала (`..`, absolute, `~`) → не отправляется.

**События не накапливаются.** Если движок не AVAILABLE, `reconcile` возвращает
`EngineUnavailable`, ничего не отправляя. При следующем успешном вызове (после sync,
сохранения, включения/перезапуска движка) manifest-дифф досылает ровно расхождения —
включая полный `file/index` после рестарта процесса (known-карта пуста — безопасный
дефолт). Ошибка/таймаут одного вызова останавливает проход; уже подтверждённые пути
остаются в known, следующий проход продолжит с неудачного файла. Все вызовы
сериализованы `Mutex`.

**Свежесть для agenda:** `isFresh(manifest)` = все ревизии manifest известны движку.
`EmacsAgendaSource` проверяет свежесть после availability: stale → `Stale` → нативный
agenda + метка «движок не синхронизирован», движок не опрашивается (AC-1).

## Что сделано (2026-10-29)

### `:core:emacs`

- `MirrorToEngineSync(engine, timeout = 5 s)`:
  - `reconcile(manifest): MirrorEngineSyncOutcome` — `Synced(indexed, changed)` /
    `EngineUnavailable` / `Failed(reason)`;
  - `isFresh(manifest): Boolean`;
  - payload — только `path/hash/revision`; `FileChangedParams` с `patch = null`,
    `range = null`; всё проходит `PayloadGuard`.
- `EmacsAgendaSource(..., freshness)`: `EmacsAgendaLoad.Stale` (новый исход),
  `AgendaLoadResult.engineStale`; ошибка чтения настроек/manifest → stale (fail-safe).

### `:app`

- `EmacsMirrorIndexer` (новый): читает настройки + manifest (`FileStateStore`),
  вызывает `MirrorToEngineSync`; работает только при `emacs_engine_enabled`, при
  отсутствии root id и для чужого root — no-op; ошибки глотаются (sync/save не падают);
  `isAgendaFresh()` для `EmacsAgendaSource`.
- `SafMirrorSyncEngine`: новый `onSynced(rootId)` после успешного sync (оба входа —
  ViewModel и WorkManager); хук best-effort.
- `SafSavePipeline`: новый `onMirrorChanged(rootId, relativePath)` после успешных
  save/saveCopy/resolve(Mine/Theirs/Copy)/capture; `Prepared.Ready` несёт `rootId`.
- `AppContainer`:
  - `applicationScope` — фоновые уведомления (fire-and-forget, не задерживают UI);
  - `emacsMirrorIndexer`, `emacsAgendaSource(freshness = indexer::isAgendaFresh)`;
  - `refreshEmacsEngine`/`restartEmacsEngine` после смены движка делают `hello`
    (2 с) и `reconcileCurrent()` — лечит «STARTING» и досылает ревизии после
    включения/рестарта;
  - `MirrorSyncEngine.onSynced` и `SafSavePipeline.onMirrorChanged` запускают
    индексатор в `applicationScope`.
- `AgendaUiState.engineStale` + строка `agenda-source` («движок не синхронизирован»).

### Тесты

- `MirrorToEngineSyncTest` — **8** (JVM, выполнены): первый полный index, идемпотентность,
  `file/changed` без patch/range, unavailable → skip + догоняющий index, ошибка/таймаут
  посередине → resume, удаление/возврат файла, unsafe-пути, payload без content.
- `EmacsAgendaTest` +**2** (stale → native без запроса, fresh → engine) → всего 14.
- `:core:emacs:test` — **84 теста, 0 ошибок** (было 74; +10).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- `:app`: `AgendaViewModelTest` +1 (stale) — **не запускался** (нет SDK); новых
  instrumented-тестов нет, реальный E2E с движком — вручную (Android/Emacs unverified).

## Acceptance criteria

- AC-1: revision mismatch не приводит к stale-запросу — ✅ `isFresh`-гейт до
  `agenda/build`; `file/index`/`file/changed` всегда строятся из текущего manifest.
- AC-2: изменения движка доходят до SAF через обычный sync — движок пишет только в
  зеркало, SAF-запись остаётся за `SafSavePipeline`/sync (без прямых SAF-записей из
  движка); файлы не удаляются (удаление движку в v1 не передаётся).
- AC-3: базовые сценарии без движка — все хуки no-op при `emacs_engine_enabled=false`;
  agenda/поиск/редактор работают нативно.
- AC-4: JVM-тесты реально выполнены; реальный Emacs/Android — вручную (не проверено).

## Definition of done

- M8 закрыт (docs/09/S-008/roadmap/STATE/BACKLOG/CHANGELOG с оговоркой Android).
- `./scripts/check.sh` ✅; дерево чистое.

## Риски

- Реальный процесс/транспорт на устройстве не проверены (OQ-001).
- Known-карта живёт в памяти: после рестарта приложения — полный re-index (может быть
  заметным на больших зеркалах); ревизии передаются без дельт.
- Удаление файлов движку не сообщается (нет метода в v1) — возможны устаревшие записи
  до перезапуска движка.
- Уведомление асинхронное (fire-and-forget): при мгновенном открытии agenda после sync
  freshness может быть ещё false → нативный результат в первый раз.
- Каждый `file/index`/`file/changed` может занимать до 5 с; проход останавливается на
  первой ошибке.

## Зависимости

От: T-048. На: M9 (T-050…).

## Оценка сложности

M

## Затронутые файлы

- `core/emacs/.../{MirrorToEngineSync,EmacsAgenda}.kt` (+тесты)
- `app/.../core/emacs/EmacsMirrorIndexer.kt` (новый)
- `app/.../core/mirror/{SafMirrorSyncEngine,SafSavePipeline}.kt`
- `app/.../app/AppContainer.kt`, `AndromacsApplication.kt`
- `app/.../feature/agenda/{AgendaViewModel,AgendaScreen}.kt`, strings
- docs/09, S-008, roadmap, STATE, BACKLOG, CHANGELOG, M9-спека/задачи

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M8 по S-008) |
| 2026-10-29 | Реализовано: manifest-дифф → file/index/file/changed (без содержимого), freshness-гейт agenda, хуки sync/save, hello+reconcile при включении; +10 JVM-тестов (emacs 84). M8 закрыт с оговоркой. |
