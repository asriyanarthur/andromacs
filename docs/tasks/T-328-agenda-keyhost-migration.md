# T-328: Повестка на KeyHostView — атомарная миграция

- **ID:** T-328
- **Статус:** `todo`
- **Milestone:** M81
- **Связь со спецификацией:** [S-060](../specs/S-060-unified-input-layer.md)
  FR-8/FR-10 (повестка), S-058, S-053, S-059
- **Движок:** `нативно`

## Цель

Повестка первой мигрирует на KeyHostView (T-327): один атомарный коммит —
KeyHostView + удаление невидимого поля (`agenda-ime-field`), пары
`imeFocus`/`rootFocus`, фокусных `LaunchedEffect` и таблиц
`AgendaKey`/`ListKey`; все клавиши повестки — биндинги Keymap (режим
AGENDA). Клавиши работают на входе без тапа — OQ-055 закрывается на
повестке.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` —
  KeyHostView вместо: `imeFocus`/`rootFocus` (~:718–720), поля
  `agenda-ime-field` (~:1424–1429), preview-слушателя корня (~:1278–1281),
  `LaunchedEffect` фокуса/клавиатуры (~:751, :860, :879–912, цикл ×6);
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaKeys.kt`,
  `app/src/main/java/com/example/andromacs/ui/list/ListCursor.kt` (`ListKey`
  ~:151) — команды (n/p/f/b/t/RET/C-l, C-SPC/M-w/M-< M->, C-v/M-v,
  C-s/C-r/C-g, Alt+x, M-s o) переезжают в биндинги Keymap; файлы/энумы
  удаляются, если не осталось потребителей (проверить grep);
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaCursorFocusTest.kt`,
  `AgendaScreenTest.kt`, `AgendaFocusRestorationTest.kt` — миграция на
  `performKeyInput` (FR-11);
- Запрещённые к правке: `AgendaViewModel.kt` (семантика не меняется),
  `PageScroll.kt`, `Recenter.kt`, `AgendaRowSearch.kt` (поведение сохраняется).

## Контракт

1. Атомарный коммит: замена хоста + удаление поля/эффектов/таблиц +
   миграция тестов повестки в одном коммите; поведение клавиш повестки —
   без изменений (S-053/S-058/S-059: список выше).
2. Клавиатура: на входе — фокус KeyHostView без `show()`; подъём — как
   сейчас (повестка поднимает клавиатуру на входе), но одним `show()`;
   панели/диалоги владеют клавиатурой, экранные `C-s`/`C-r`/`C-g` —
   форвардер (FR-6).
3. Back-гейт (instrumented, обязательный): панель открыта → первый Back
   закрывает панель (фокус жив), повторный — диспетчер ADR-0019;
   повестка не закрывается вместо панели.
4. Журнал `ui.agenda.key command=<emacs-имя> source=hardware|ime` —
   формат прежний.

## AC

- AC-1: все клавиши повестки работают с аппаратной и экранной (латиница)
  через Keymap; состав не уже текущего (S-053/S-058/S-059).
- AC-2: невидимого поля, `imeFocus`/`rootFocus`, фокусных `LaunchedEffect`
  и цикла ×6 в `AgendaScreen.kt` нет (grep-проверка в ревью).
- AC-3: клавиши на входе без тапа (экранная уже поднятая и аппаратная) —
  тест с инъекцией до первого тапа.
- AC-4: Back-гейт зелёный (п.3 контракта); поворот/диалог — фокус
  возвращается.
- AC-5: затронутые instrumented зелёные (R-INSTR); `:app` unit зелёный;
  визуально повестка не изменилась (visual sanity).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.*
scripts/visual-sanity.sh
```

## Dogfood

- См. сводный чек-лист T-331 (пункты повестки); до гейта — быстрая
  проверка владельцем: повестка, вход без тапа → `n`/`p`/`f`/`b`/`t`,
  `C-v`/`M-v`, `C-s`, `M-w`, «Назад» с открытой панелью.

## Запреты

- Не трогать семантику команд/фильтров/сохранения; save-pipeline не меняется.
- Не оставлять двух каналов ввода на повестке (атомарность).
- `focusable()`-корень не возвращается (урок T-310).

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: повестка — единственная поверхность с собственным слоем, не через `EmacsKeyboardHost`. |
