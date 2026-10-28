# T-031: Undo/redo в редакторе

- **ID:** T-031
- **Статус:** done (JVM-модель проверена; Compose/UI не запускались — нет SDK)
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

Пользователь должен отменять правки без выхода из файла (US-12). `EditorBuffer` immutable,
поэтому история — стек ссылок на предыдущие состояния.

## Что сделано (2026-10-29)

### Чистая модель (`:core:editor`)

`EditHistory(initial, capacity = 100, maxBytes = 16 MiB)`:

- `record(next)` сохраняет **предыдущий** буфер как undo-шаг, очищает redo, возвращает
  новый current;
- `undo()`/`redo()` двигают снапшоты; `canUndo`/`canRedo`;
- лимиты: 100 шагов и ~16 MiB сериализованного содержимого (память больших файлов).
  Current не вытесняется; минимум один undo-шаг сохраняется даже при превышении бюджета;
- `markSaved()` делает dirty-baseline текущих байтов и **перебазирует все снапшоты**:
  undo к сохранённому состоянию — clean, undo дальше — dirty;
- `reset(buffer)` — при загрузке/external reload;
- `EditorBuffer.withSavedBaseline(...)` (internal) — техническая операция rebase.

Решение: после **save история сохраняется** (не чистится), точка сохранения — маркер
dirty. Это позволяет отменить правку, сделанную после сохранения, и вернуться к clean
состоянию через redo. `KEEP_THEIRS` — исключение: внешняя версия заменяет буфер и
историю (`reset`), иначе undo вернул бы отвергнутые локальные правки.

Ограничение M4: восстанавливается текст, но **не курсор/выделение** — UI использует
`BasicTextField(String)`, позиция не входит в снапшот. Это зафиксировано в docs/10.

### UI

- `EditorViewModel`: `historyState` (`canUndo/canRedo`), `undo()/redo()`; история
  создаётся после загрузки, каждый `onTextChanged` пишет снапшот; success save делает
  `markSaved`, KEEP_THEIRS — `reset`.
- `EditorScreen`: кнопки `↶`/`↷` в TopAppBar с contentDescription «Отменить»/«Повторить»,
  disabled по `canUndo/canRedo` и во время сохранения. Новых иконок/зависимостей нет.

### Тесты (факт)

- `EditHistoryTest` — **9 тестов**: цепочка undo/redo, ветвление, byte-exact CRLF/BOM,
  лимит 100, byte-budget, dirty после save, undo к saved = clean, no-op и reset.
- Итог: `:core:editor:test` — **41 тест, 0 ошибок** (было 25; +9 history, +7 capture T-032).
- App-тесты (написаны, **не запускались**): `EditorViewModelTest` +3 (всего 17),
  `EditorScreenTest` +1 (всего 8, instrumented).
- `:core:io:test` 200, `:core:parser:test` 106 — зелёные.

## Acceptance criteria

- AC-1: undo/redo восстанавливает текст; позиция/выделение — **осознанно не
  восстанавливаются** (M4-ограничение, UI `String`). ✅ с оговоркой.
- AC-2: dirty корректен: undo к сохранённому → clean, redo → clean. ✅ JVM.
- AC-3: лимит 100 + 16 MiB, unit-тесты; OOM на большом файле не гарантирован, но
  история ограничена. ✅ JVM.

## Definition of done

- JVM-тесты; UI помечен unverified без SDK; история описана в docs/05 и docs/10.
- `:core:editor` 41, `:core:io` 200, `:core:parser` 106 — ✅; `./scripts/check.sh` ✅
  (Android SKIP).
- docs/T-031, STATE, BACKLOG, CHANGELOG, roadmap обновлены.

## Необходимые тесты

- unit: цепочки, ветвление, лимит, dirty — ✅.
- instrumented: кнопки/состояние — заготовка, не запускалась.

## Риски

- Snapshot-история хранит до 100 ссылок; для файла ~1 МБ byte-budget сокращает глубину,
  но каждый снапшот всё равно содержит полный список строк.
- Курсор/selection не восстанавливаются.
- История in-memory: process death/уход с экрана теряет её (осознанно для M4).

## Зависимости

От: T-027, T-028. На: завершение M4.

## Оценка сложности

M

## Затронутые файлы

- `core/editor/.../EditHistory.kt`, `EditorBuffer.kt` (+тесты)
- `app/.../feature/editor/{EditorViewModel,EditorScreen}.kt`, `res/values/strings.xml`
- app tests, docs/05, docs/10

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
| 2026-10-29 | Реализовано: `EditHistory` (snapshot, 100/16 MiB, save-rebase), VM/UI undo/redo; +9 JVM-тестов (editor 41). Android/UI не проверены (нет SDK). |
