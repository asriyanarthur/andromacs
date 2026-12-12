# T-386: Чистая VisibleProjection и projected-edit compiler

- **ID:** T-386
- **Статус:** `todo` (старт только после accepted ADR-0027 и закрытия T-385)
- **Milestone:** M87 (S-066, этап 3)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §5/§8,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin`; существующий Rust parser остаётся
  derived-structure engine. Новых зависимостей нет.

## Цель и текущая база

Реализовать production pure model без Compose/UI: source/visible runs, narrowing +
fold ranges + visible window, identity/editCount/projectionVersion, canonical absolute
selection и projected-diff→`RangeEdit`. Спайк под `app/src/androidTest` — только
behavioral oracle, не класс для копирования целиком.

Текущие примитивы:

- `core/editor/.../EditorBuffer.kt`: `RangeEdit(start,end,replacement)` и
  `replaceRanges(edits)` уже работают в абсолютных LF-offsets.
- `core/editor/.../EditWindowController.kt`: `WindowDocument`, `visibleRange`,
  `toLocalOffset/toAbsoluteOffset` — переиспользовать, не создавать второй window model.
- Production `VisibleProjection` отсутствует.

## Файлы

- Новые `core/editor/src/main/java/com/example/andromacs/core/editor/VisibleProjection.kt`
  и `VisibleProjectionEditCompiler.kt`.
- Новые `core/editor/src/test/java/com/example/andromacs/core/editor/VisibleProjectionTest.kt`
  и `VisibleProjectionEditCompilerTest.kt`.
- При необходимости минимальные fixtures под `test-fixtures/org/`; пользовательские
  `.org` запрещены.

## Acceptance criteria

- **AC-1 mapping.** Round-trip start/end каждого run, joints, EOF, empty/all-hidden,
  reversed selection, START/END affinity; BOM/CRLF/final newline не нормализуются.
- **AC-2 edits.** Insert использует explicit joint affinity; non-empty diff принадлежит
  одному containing run и сохраняет source/visible diff length. Cross-run/joint/
  clamped-caret ambiguity возвращает `RevealReject` до `RangeEdit`/source mutation.
- **AC-3 versions.** identity/editCount/projectionVersion и same-frame base chains;
  stale/external candidate отклоняется до mutation. View-only reissue не создаёт
  source/dirty/undo операцию.
- **AC-4 composition model.** Ordinary direct prefix отдельно от atomic composing suffix;
  observer-timing варианты дают одинаковые edits; empty cancel=0, committed prefix
  переживает cancel; deferred visibility применяется один раз.
- **AC-5 mutation order.** nextSource/ranges/token/projection и candidate consistency
  проверяются до публикации нового состояния; exceptions не оставляют partial edit.
- **AC-6 tests.** Профильные JVM tests и `:core:editor:test` зелёные; mutation controls
  доказывают hidden-delete/stale/selection guards. UI/production Editor не подключён.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:editor:test
./gradlew :core:editor:test --tests 'com.example.andromacs.core.editor.VisibleProjection*'
```

## Запреты

Нет Compose/Android dependencies в core, нового save-path, parser rewrite, Outline/B/C,
production feature-toggle и копирования Android test harness в app main.

## Dogfood

Не применимо до интеграции T-387; APK не деплоится на pure-этапе.

## Точка возобновления

Контракт создан после GO T-385. Старт — только после ADR-0027 accepted. Следующая
задача T-387 использует эти pure primitives и не реализует собственный compiler в UI.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
