# T-064: `file/index` и `file/changed` в мосте (org-element-индекс)

- **ID:** T-064
- **Статус:** `done`
- **Milestone:** M11
- **Связь со спецификацией:** S-011 (Фаза 2, FR-5, FR-6, AC-3)

## Контекст

`MirrorToEngineSync` (T-049) уже отправлял `file/index(path,hash,revision)` и
`file/changed(path,revision)`, но мост отвечал `-32601`; синхронизация писала
`Failed`, а agenda-гейт `isFresh` всегда оставался stale. Содержимое файлов по
протоколу не передаётся (ADR-0006) — движок читает зеркало сам.

## Описание работы

- Мост принимает `path`/`hash`/`revision`, разбирает файл зеркала
  (`org-map-entries`, те же заголовки, что для agenda) и складывает в
  in-memory индекс `path → (:hash :revision :mtime :headlines)`.
- `file/index` → `FileIndexResult{indexed, elapsedMs}` (indexed = число
  заголовков); `file/changed` → перечитывает файл и отвечает `{ok:true}`;
  `status` дополнительно отдаёт `indexedFiles` (поле аддитивное).
- Проверка пути (traversal/absolute/`~`/NUL) — на стороне моста тоже;
  отсутствующий файл → `-32602` без интерактивных промптов (иначе Emacs в
  batch-режиме ждал бы ответа на «создать файл?» — найдено self-тестом).
- Приложение: `EmacsMirrorIndexer.reconcileCurrent()/onMirrorSynced()` теперь
  возвращают `MirrorEngineSyncOutcome`, `AppContainer` логирует
  `mirror reconciled (sync|save): file/index=N file/changed=M`.

## Acceptance criteria

- AC-1: `file/index`/`file/changed` не отвечают `-32601` и возвращают
  ожидаемые кодеки результаты — ✅ (self-test 19–23).
- AC-2: `MirrorToEngineSync` проходит с реальным sidecar (нет Failed) — ✅
  logcat `mirror reconciled: file/index=3`, затем `file/changed=1` после правки
  файла в SAF-папке.
- AC-3: содержимое файлов не передаётся (payload guard/ADR-0006) — ✅ (в запросе
  только path/hash/revision; мост читает зеркало).

## Необходимые тесты

- Elisp self-test: index/changed/status.
- E2E на эмуляторе: logcat-строки reconcile (см. отчёт).

## Риски

- Индекс живёт в памяти процесса; после рестарта движка `MirrorToEngineSync`
  переиндексирует всё (полный проход) — осознанно (T-049).
- Удаления файлов протокол v1 не передаёт (остаётся как было).

## Зависимости

- От: T-062. На: T-065 (`outline/query` использует индекс).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`
- `app/.../core/emacs/EmacsMirrorIndexer.kt`, `app/.../app/AppContainer.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано; реализовано, проверено на эмуляторе (index=3, changed=1) |
