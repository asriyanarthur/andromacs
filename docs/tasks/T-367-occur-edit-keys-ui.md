# T-367: occur-edit клавиши/UI — режим OCCUR_EDIT, рендер строки, ввод

- **ID:** T-367
- **Статус:** `todo` (S-065 accepted 2026-12-10 «ок по постановке»;
  старт — команда владельца 2026-12-10 «приступай к реализации», порядок
  M85→M86; после T-366)
- **Milestone:** M86
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  FR-1/FR-3/FR-4/FR-8, TC-3/TC-5; [ADR-0026](../adr/0026-occur-edit-batch-apply.md)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin
  (клавиатурный слой/UI); Org-семантика не затрагивается (R-ENGINE).

## Контекст

`OccurScreen.kt` (~1150 стр.): `ListBuffer` + `LazyColumn/itemsIndexed`
(~L815–870), `OccurMatchRow` (~L981+, `highlightedText(match.text,
match.spans, …)`), point/mark hoisted (~L430–431), тап→point (~L465–470),
RET/двойной тап→jump, `occurKeymap()` L1129–1150 (занято: `n`/`p`, `C-n/p`,
`C-f/b`, `C-a/e`, `M-f/b`, `M-<`/`M->`, `C-SPC`/`C-@`, `M-w`, `RET`,
`M-s`=Absorb; **свободны `e`, `C-c`, `C-c C-c`, `C-c C-k`**). Ввод —
`KeyHostView` (`app/.../ui/keys/KeyHostView.kt`): `commitText` L139,
`setComposingText` L146 поглощён (остаётся), `deleteSurroundingText` L148.
Ядро edit-состояния — T-366.

## Описание работы

1. `core/keys`: `KeyMode.OCCUR_EDIT`; read-only OCCUR: `e` →
   `occur-edit-mode`, `C-c C-c` → `occur-mode-goto-occurrence` (прыжок,
   как RET). OCCUR_EDIT: голые символы — self-insert (коммиты и key-события
   без модификаторов), `n`/`p`/`e`/`r` — текст; хорды движений наследуются;
   `C-c C-c` → `occur-cease-edit`, `C-c C-k` → `occur-abort-edit`, `C-g` →
   `keyboard-quit` (режим жив), `RET` — newline-обрезка (FR-2), `DEL` —
   удаление назад внутри строки.
2. UI: строка под point в edit-режиме — отредактированный текст +
   курсор-спан; dirty-индикатор строки; modeline «Occur-Edit» + dirty-счётчик;
   подсказка входа «Editing: C-c C-c применить, C-c C-k отменить»;
   пересборка одной строки (гибрид S-061). Тап в edit-режиме → point внутри
   строки (`TextLayoutResult.getOffsetForPosition`, урок T-315).
   Модель point (ред. F-3 ревью): `OccurEditState` живёт в
   `OccurViewModel` (единственный владелец текстов; поворот экрана —
   правки сохраняются, ред. F-9); в OCCUR_EDIT `ListBuffer` пересобирается
   из отредактированных текстов на каждое изменение текста (исключение
   из S-061 FR-2, снапшот ≤1000 строк); point/mark — offset'ы этого
   буфера, `M-w`/регион копируют отредактированный текст; при укорачивании
   строки mark/point клампятся, offset'ы остальных строк пересчитываются.
   Find-панель в edit-режиме ищет по отображаемому тексту (ред. F-7).
3. Ввод: `commitText`/`deleteSurroundingText` в OCCUR_EDIT маршрутизируются
   в `OccurEditState` (не в командный резолв); `setComposingText` поглощён
   как сегодня (не-цель S-065).
4. Instrumented: расширение `OccurScreenTest` (инъекция `KeyInput`,
   S-060 FR-11) — вход/набор/обрезка newline/no-join/тап/выходы;
   visual sanity light/dark.

## Acceptance criteria

- AC-1: TC-3 — резолв режима (self-insert голых, `n`/`p`/`e` текст, хорды,
  `C-c C-c`/`C-c C-k`/`C-g`, read-only `e`/`C-c C-c`); существующие режимы
  не затронуты (тесты зелёные без правок ожиданий).
- AC-2: TC-5 — сценарии S-065 §4 (шаги ввода/рендера) на эмуляторе через
  инъекцию; dirty-индикатор и modeline видны; testTags `occur-*` сохранены.
- AC-3: пересобирается одна строка, не список (проверка по коду/тесту);
  visual light/dark читаемы.
- AC-4: read-only occur вне edit-режима ведёт себя прежне (кроме новых
  `e`/`C-c C-c`); `ListBuffer` immutable.

## Definition of done

AC выполнены; unit + connected затронутых классов (R-INSTR); visual sanity
до коммита; docs обновлены; коммит Conventional; ревью пакета — T-369.

## Dogfood-чек-лист

Не применимо (продуктовый dogfood — T-369).

## Необходимые тесты

- unit `:core:keys` (OCCUR_EDIT), unit `:app` (маршрутизация ввода);
- instrumented `OccurScreenTest`-расширение.

## Риски

- Голые буквы раньше были командами (`n`/`p`) → режим строгий: вне
  OCCUR_EDIT поведение прежнее (тесты-регрессы).
- IME-эхо на KeyHostView → маршрутизация коммитов только в edit-режиме,
  журнал сырых событий — спайк-паттерн T-325 при необходимости.

## Зависимости

- От: T-366; на: T-368.

## Оценка сложности

L (1,5–2 дня)

## Затронутые файлы

- `core/keys/src/main/java/com/example/andromacs/core/keys/Keymap.kt` (KeyMode)
- `app/src/main/java/com/example/andromacs/feature/occur/OccurScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/occur/OccurViewModel.kt`
  (OccurEditState-владелец, пересборка ListBuffer)
- `app/src/androidTest/java/com/example/andromacs/feature/occur/OccurScreenTest.kt`
- unit-тесты `:core:keys`, `:app`

## Точка возобновления

Создан 2026-12-10 (план); S-065 accepted 2026-12-10. Старт — по команде владельца.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
| 2026-12-10 | Контракт уточнён по ревью постановки S-065 (F-3/F-7/F-9): OccurEditState в OccurViewModel, пересборка ListBuffer из отредактированных текстов, point/mark-модель, find-панель по отображаемому тексту, поворот |
