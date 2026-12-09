# T-351: ListBuffer — чистая модель буфера списка (offset ↔ строка/колонка)

- **ID:** T-351
- **Статус:** `done` (реализация и тесты — 2026-12-09)
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-1; [P-006](../proposals/P-006-everything-is-a-buffer.md) §3
- **Движок (R-ENGINE):** `нативно` (чистый Kotlin, без Android)

## Цель

Неизменяемая модель текста строк с символьными offset-ами для point/mark/региона
на всех списковых поверхностях; фундамент фазы B.

## Файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/ListBuffer.kt` (новый);
- `core/editor/src/test/java/com/example/andromacs/core/editor/ListBufferTest.kt` (новый);
- запрещено: Android-типы, зависимости, существующие типы `core/editor`.

## Контракт

`ListBuffer(lines: List<String>)`: `text` (строки через `\n`), `length`,
`lineCount`, `lineLength(row)`, `offsetOf(row, col)`, `positionOf(offset):
(row, col)`, `text(from, to)`, `rowOf(offset)`, `clamp(offset)`; клампинг
границ; последняя строка без завершающего `\n`; пустой буфер. Регион —
пара offset-ов вне модели (модель не хранит point/mark).

## AC

- AC-1 (TC-1): обратимость offset↔position на наборе буферов (включая пустой,
  одну строку, Unicode-суррогаты не трогаем — offset в UTF-16 code units, как
  Compose); мутационный контроль: сдвиг границы на 1 → тест красный.
- AC-2 (TC-2): `text(from,to)` через границы строк возвращает `\n` между строками.
- AC-3: `:core:editor:test` и `check.sh` зелёные.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:editor:test
./scripts/check.sh
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
| 2026-12-09 | **Реализовано** (primary, glm-5.4): `ListBuffer` (offset↔(row,col), клампинг, текст региона, последняя строка без `\n`, пустой буфер); `ListBufferTest` 6/0. Мутационный контроль: сдвиг границы строки на 1 → 5/6 красных, после возврата — зелёные. `:core:editor:test` зелёный. Круги: 1. |
