# T-363: mc-клавиши — биндинги пакета, режим MC, реестр M-x и паритет

- **ID:** T-363
- **Статус:** `in-progress` (старт 2026-12-10 после T-362; ядро mc готово,
  вердикты спайка подтверждены — двухступенчатый chordFor + модификаторы
  после префикса обязательны)
- **Milestone:** M85
- **Связь со спецификацией:** [S-064](../specs/S-064-multiple-cursors.md)
  FR-3/FR-8/FR-9, TC-4; [ADR-0025](../adr/0025-multiple-cursors-fanout.md) п.4
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin
  (клавиатурный слой/реестр); Org-семантика не затрагивается (R-ENGINE).

## Контекст

Текущая EDITOR-карта — `app/src/main/java/com/example/andromacs/feature/editor/EditorKeys.kt`
L56–72 (движения, `C-l`, `C-SPC` Space/`2`/`@`, `M-w`, `C-y`, `M-y`);
root — `core/keys/src/main/java/com/example/andromacs/core/keys/Keymap.kt`
`Keymaps.root()` L150–159 (`C-v/M-v/C-s/C-r/C-g/M-x/M-s`, `C-x` пуст).
`chordFor` L108–119: у IME-коммита Shift отбрасывается. Свободны: `C-c`,
`C-S-c`, `C->`, `C-<`, `C-d`; `RET`/`DEL` уходят в поле. Префиксы —
`Binding.Prefix(PrefixMap)`, таймаут 2 с, `C-g` обходит префикс (L71–79).

## Описание работы

1. `core/keys`: `KeyMode.MC`; уточнение `chordFor` — двухступенчатый
   резолв IME-коммита при активном Ctrl (S-064 FR-3, ред. M-1 ревью):
   (1) аккорд с сохранением символа/регистра (`'>'`→PERIOD+shift,
   `'<'`→COMMA+shift — символьная таблица, которой в `Layouts.keyFor`
   сейчас нет; `'C'`→C+shift); (2) shift-аккорд не связан — повтор без
   Shift (Caps Lock/автозаглавные не ломают ctrl-команды). Без Ctrl
   поведение не меняется (тесты-регрессы раскладок/капса).
   Фолбэк-биндинги — только по вердикту T-361.
2. `EditorKeys.kt`: префикс `C-S-c` → `C-S-c` = `mc/edit-lines`;
   `C->` = `mc/mark-next-like-this`; `C-<` = `mc/mark-previous-like-this`;
   префикс `C-c` → `C-<` = `mc/mark-all-like-this`. Режим MC (потомок
   EDITOR): `C-g`→`mc/keyboard-quit`, `RET`→выход (`multiple-cursors-mode`),
   `DEL`→`delete-backward-char`, `C-d`→`delete-char`, `C-j`→newline,
   `C-s`/`C-r`→`Binding.Absorb`.
3. `MxCommands.kt`: 8 команд S-064 FR-8 (`forEditor`); имена = журнальные;
   паритет-страж keymap↔registry (паттерн S-062, whitelist движений —
   новые mc-имена классифицировать, не вакуумное пересечение).
4. Журнал `ui.editor.key command=mc/… source=hardware|ime` — без новых
   форматов. Вне EDITOR mc не биндится/не показывается.

## Acceptance criteria

- AC-1: TC-4 — резолв четырёх аккордов (key-события CTRL|SHIFT и
  ctrl-коммиты `'>'`/`'<'`/`'C'`); двухступенчатый резолв: заглавный
  ctrl-коммит вне mc-хорд (Caps Lock) → прежняя команда; префикс-таймаут/
  `C-g`-обход; режим MC (C-g/RET/DEL/C-d/C-j/C-s); без Ctrl — прежнее
  поведение (регресс-тесты).
- AC-2: 8 команд в реестре `forEditor`, паритет-страж зелёный
  (мутационный контроль: новое имя без биндинга/биндинг без имени — ловится).
- AC-3: `C-c`-префикс только EDITOR; root/AGENDA/OUTLINE/OCCUR/… не
  затронуты (тесты существующих режимов зелёные без правок ожиданий).
- AC-4: `:core:keys:test` и `:app:testDebugUnitTest` зелёные.

## Definition of done

AC выполнены; тесты зелёные; docs обновлены; коммит Conventional;
ревью пакета — T-365. Круги/модель — в историю.

## Dogfood-чек-лист

Не применимо (клавиши без UI-исполнения проверяются в T-364/T-365).

## Необходимые тесты

- unit `:core:keys`: `KeymapTest`-расширение (MC, префиксы, chordFor-коммиты);
- unit `:app`: паритет mc keymap↔MxCommands, классификация имён.

## Риски

- Уточнение `chordFor` ломает капс/авто-заглавные без Ctrl → регресс-тесты
  существующего поведения (без Ctrl — шум раскладки, канон T-326).
- `C-c`-перехват hardware-copy → осознанное отступление (P-009 §3.2),
  проверка флоу в T-365.

## Зависимости

- От: T-361 (вердикт OQ-S064-1), T-362 (имена операций); на: T-364.

## Оценка сложности

M (0,5–1 день)

## Затронутые файлы

- `core/keys/src/main/java/com/example/andromacs/core/keys/Keymap.kt`
- `app/src/main/java/com/example/andromacs/feature/editor/EditorKeys.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- тесты `:core:keys`, `:app` (паритет)

## Точка возобновления

Создан 2026-12-10 (план). Старт — по команде владельца после T-362.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Контракт уточнён по ревью постановки S-064 (M-1): двухступенчатый резолв ctrl-коммита + символьная таблица `'>'`/`'<'`; AC-1 — caps lock-кейс |
