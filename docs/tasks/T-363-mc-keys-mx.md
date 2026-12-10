# T-363: mc-клавиши — биндинги пакета, режим MC, реестр M-x и паритет

- **ID:** T-363
- **Статус:** `done` (клавишный слой `f370617`; AC-2 реестр+паритет закрыт
  атомарно с T-364 2026-12-10; ревью пакета — T-365)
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

## Отчёт о реализации — клавишный слой (2026-12-10, коммит `f370617`)

- `core/keys`: `KeyMode.MC`; двухступенчатый резолв ctrl-коммита
  (`chordForShiftVariant` + `resolveChord`): shift-вариант первым
  (символьная таблица `'>'`/`'<'`, заглавная буква), fallback без Shift
  при Unbound (Caps Lock/автозаглавные). Без Ctrl поведение прежнее.
- `EditorKeys`: четыре биндинга пакета в EDITOR (`C-S-c`-префикс →
  `mc/edit-lines`, `C->`/`C-<`, `C-c`-префикс → `C-<` = mark-all);
  `mcKeymap` (потомок EDITOR): `C-g`→mc/keyboard-quit, `RET`→
  multiple-cursors-mode, `DEL`→delete-backward-char, `C-d`→delete-char,
  `C-j`→newline, `C-s`/`C-r`→Absorb. Константы имён — `MxCommands.MC_*`.
- Тесты: `KeymapShiftChordTest` (TC-4 core: двухступенчатость, caps,
  `'>'`/`'<'`/`'C'`/`'Ю'`, префикс-таймаут/C-g-обход), `EditorMcKeysTest`
  (четыре аккорда key+коммит, режим MC, `C-c` только EDITOR, mc не
  биндится вне EDITOR). `:core:keys` 44/0, `:app` unit зелёный,
  check.sh SUCCESS.

### Coupling: реестр M-x атомарно с T-364

AC-2 (8 команд в `forEditor` + паритет-страж) ОТЛОЖЕН до T-364: тест
`MxCommandsTest.editor registry matches the live dispatchers exactly`
требует диспетчер в `EditorScreen.runEditorCommand` для каждой команды
реестра. Диспетчеры mc-команд и их исполнение (fan-out через
`MultiCursorState` в VM) — предмет T-364. Реестр без диспетчеров ломает
паритет (мёртвые пункты палитры), поэтому реестр + диспетчеры +
VM-исполнение + паритет-страж лендятся атомарно в T-364. Константы
`MxCommands.MC_*` и строки `mx_desc_mc_*` добавлены (задел). Находка
спайка 1 (модификаторы после префикса) — в адаптере EditorScreen (T-364).

### Самопроверка по AC (клавишный слой)

- AC-1 (TC-4): `KeymapShiftChordTest` + `EditorMcKeysTest` ✓.
- AC-2: отложен до T-364 (атомарно с диспетчерами).
- AC-3: `ctrlCPrefixIsEditorOnly`, `mcMarkingCommandsAreNotBoundOutsideEditor` ✓.
- AC-4: `:core:keys:test` 44/0, `:app:testDebugUnitTest` зелёный, check.sh SUCCESS ✓.

### Отчёт AC-2 (2026-12-10, атомарно с T-364, коммит `167d885`)

- Реестр `forEditor`: 8 записей S-064 FR-8 (`mc/edit-lines`,
  `mc/mark-next/previous-like-this`, `mc/mark-all-like-this`,
  `mc/keyboard-quit`, `multiple-cursors-mode`, `mc/mark-next/previous-lines`
  — последние две `mxOnly`); описания `mx_desc_mc_*` (задел T-363).
- Диспетчеры: `runEditorCommand` (клавиши) + `runMxCommand` (палитра) —
  общие `runMcMarking`/mc-ветки; паритет registry↔dispatcher —
  `MxCommandsTest.editor registry matches the live dispatchers exactly`
  (editorDispatchers +8) ✓.
- Паритет keymap↔registry: `EditorKeymapParityTest` — полный перебор
  аккордов EDITOR/MC + префиксов, whitelist движений/фундаментальных
  команд (не вакуумное пересечение), мутационный контроль в обе стороны
  (левое имя вне реестра ловится; mc-команда без биндинга ловится) ✓.
- Смежное: `AgendaKeymapParityTest.mxOnlyMarks…` расширен двумя mc-именами
  (mxOnly-страж всего реестра).
- Круги: 1 (AC-2 landed в круге T-364). Модель: primary (qwen4-max).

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

**T-363 закрыт 2026-12-10**: клавишный слой (`f370617`) + AC-2
(реестр/диспетчеры/паритет) атомарно с T-364. Все AC зелёные
(`EditorMcKeysTest`, `EditorKeymapParityTest`, `MxCommandsTest`).
Далее — T-365: независимое ревью пакета T-363/T-364, гейт M85, деплой,
dogfood.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Контракт уточнён по ревью постановки S-064 (M-1): двухступенчатый резолв ctrl-коммита + символьная таблица `'>'`/`'<'`; AC-1 — caps lock-кейс |
| 2026-12-10 | Клавишный слой реализован (`f370617`): chordFor/KeyMode.MC/биндинги/тесты, check.sh SUCCESS. AC-2 (реестр+паритет) отложен до T-364 — coupling реестр↔диспетчер (атомарно). Круги: 1. Модель: primary (qwen4-max) |
| 2026-12-10 | AC-2 закрыт атомарно с T-364: реестр 8 команд, диспетчеры клавиши+M-x, паритет-стражи с мутационным контролем; задача done. Круги: 1. Модель: primary (qwen4-max) |
