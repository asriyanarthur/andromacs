# T-050: Refile заголовка между файлами (M9)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-050
- **Статус:** done (чистая логика и two-file commit проверены JVM; Compose/SAF не проверялись — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

Первая задача M9: перенос поддерева заголовка в другой файл/под заголовок. Движок
остаётся опциональным (ADR-0005), содержимое файлов ему не передаётся (ADR-0006).

## Решение по слоям

- **Чистая трансформация** — `:core:editor/RefileEngine` (работает с `EditorBuffer`,
  поэтому CRLF/BOM/финальный newline сохраняются бесплатно).
- **Двухфайловая запись** — `:core:io/save/RefileCommit` + `SavePipeline.preflight`
  (чистый JVM, fake-targets в тестах).
- **Android/UI** — `:app` (`MirrorRefileRepository`, `SafSavePipeline.refile`,
  `feature.refile`).
- **Движковый `refile/run` не используется**: сайдкар не реализован, а нативный путь
  безопаснее (движок не пишет файлы напрямую). Зафиксировано как отложенная опция.

## Алгоритм refile

1. Диапазон `[startLine, endLine)` берётся у парсера (planning/properties/drawers уже
   внутри). Хвостовые пустые строки блока отбрасываются, чтобы не тащить разделители.
2. `delta = (target.level + 1) - source.level` (для корня файла `target.level = 0` →
   новый уровень 1). Каждая строка-заголовок поддерева (`^\*+ `) сдвигается на `delta`;
   уровень < 1 → отказ `INVALID_LEVEL`.
3. Вставка — в конец поддерева цели (`endLine`): существующий пустой разделитель цели
   остаётся **перед** блоком; пустая строка добавляется только если соседняя строка
   непустая (до и/или после). Так повторные refile не плодят пустые строки.
4. Same-file: сначала вырезаем блок, затем пересчитываем индекс вставки
   (`target.endLine - removed`, если цель была ниже). Цель == источник или внутри
   поддерева → `TARGET_IS_SOURCE`/`TARGET_INSIDE_SOURCE` без записи.
5. Пустой целевой файл: вставка в корень (уровень 1), `EditorBuffer` создаёт строки.

## Атомарность (два файла)

- `SavePipeline.preflight` — read-only проверка manifest↔SAF (conflict/missing/error).
- `RefileCommit.commit`: preflight **обоих** файлов → любая проблема → `Rejected`,
  ни один файл не записан. Затем source → target; если target упал, source
  восстанавливается исходными байтами (`Partial.rolledBack`). SAF не даёт настоящей
  транзакции, поэтому «идеальная» атомарность недостижима — политика best-effort
  задокументирована и видна в UI.
- `SafSavePipeline.refile` держит общий mirror-mutex на обе записи (sync не вклинится)
  и после успеха/rollback инвалидирует индекс и уведомляет движок (T-049).
- Перед трансформацией проверяется, что байты зеркала совпадают с manifest
  (`MIRROR_STALE` иначе) — не пишем по устаревшему зеркалу.

## UI

- Outline: долгий тап по заголовку → меню «Перенести…» (`outline-refile-<line>`).
- `feature.refile`: `RefileRoute`/`RefileScreen`/`RefileViewModel` — выбор файла
  (`refile-file-*`), затем заголовка в дереве (`refile-target-*`) или «В корень файла»
  (`refile-root`), подтверждение (`refile-confirm`), отмена/ошибки/частичная запись.
- После успеха — назад к списку файлов с `refresh()`; после отмены — назад к outline.
- UI **не компилировался и не проверялся** (нет SDK); instrumented-заготовка
  `RefileScreenTest` (4 теста).

## Тесты

- `RefileEngineTest` — **10** (JVM, выполнены): между файлами + сдвиг уровней,
  same-file вниз/вверх, корень файла, сдвиг на +2, self/descendant, invalid range,
  CRLF/BOM/без финального newline, пустые строки, фикстуры `todo.org → simple.org`
  (planning/содержимое соседей байт-в-байт).
- `RefileCommitTest` — **7** (JVM): оба ready → порядок source→target, конфликт
  source/target → ничего не записано, rollback source при ошибке target, failed
  rollback, ошибка source, `preflight` ready/conflict/missing/unsafe.
- `:core:editor:test` — **51** (было 41; +10), `:core:io:test` — **207** (было 200; +7).
- `:app`: `RefileViewModelTest` (7) и instrumented `RefileScreenTest` (4) — **не
  запускались** (нет SDK).

## Acceptance criteria

- AC-1: структура/planning/properties сохранены; остальной файл байт-в-байт —
  ✅ JVM (fixture + inline).
- AC-2: источник и назначение обновляются атомарно; конфликт → диалог/ошибка без
  записи — ✅ JVM-commit; UI-диалог конфликта не реализован (показ ошибки CONFLICT).
- AC-3: движок недоступен → нативный refile работает — ✅ нативный путь единственный.
- AC-4: JVM-тесты трансформации — ✅ 17 новых; UI не проверен без SDK.

## Definition of done

- S-009/docs/10/07/STATE/BACKLOG/CHANGELOG обновлены.
- `./scripts/check.sh` ✅ (Android SKIP); дерево чистое.

## Риски

- SAF/Compose/устройство не проверялись (нет SDK).
- Двухфайловая запись best-effort: при падении target source восстанавливается, но при
  отказе restore возможна частичная запись (UI сообщает).
- `:ID:`/ссылки при refile не обновляются (OQ-013).
- Движковый `refile/run` и разрешение конфликтов «выбрать версию» для refile — позже.
- Имена конкурирующих копий/внешние изменения между preflight и записью покрываются
  повторной проверкой в `SavePipeline.save`, но не транзакцией.
- Сдвиг уровней выполняется по строкам `^\*+ `; строка `* ` внутри src-блока в
  переносимом поддереве тоже сдвинется (редкий кейс, поведение совпадает с Org).

## Зависимости

От: T-049. На: T-051, T-056.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../RefileEngine.kt` (+тест, build.gradle test-dep на `:core:parser`)
- `core/io/.../save/{SaveDecision,SavePipeline,RefileCommit}.kt` (+тест)
- `app/.../feature/refile/*`, `core/mirror/SafSavePipeline.kt`,
  `feature/outline/OutlineScreen.kt`, `MainActivity.kt`, `AppContainer.kt`, strings
- docs/tasks/T-050, S-009, docs/10, docs/07, STATE, BACKLOG, CHANGELOG

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Реализовано: `RefileEngine`, `RefileCommit`+preflight, `MirrorRefileRepository`, UI выбора цели; +17 JVM-тестов. UI/SAF не проверены. |
