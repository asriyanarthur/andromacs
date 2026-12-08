# T-328: Повестка на KeyHostView — атомарная миграция

- **ID:** T-328
- **Статус:** `done` (2026-12-08 — закрыт вместе с M81: dogfood п.1 «принимаю»,
  п.2 «работает», ревью пакета 0 blocker/0 major)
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

## AC — статус

- AC-1: все клавиши повестки работают с аппаратной и экранной (латиница)
  через Keymap; состав не уже текущего (S-053/S-058/S-059).
  **Выполнено** — биндинги `agendaKeymap()`/`agendaImeKeymap()` (JVM
  `AgendaKeymapTest` 6/6: f/b/n/p/t/RET/C-l/C-v/M-v/M-« M-»/C-SPC/C-2/M-w/
  C-s/C-r/C-g/M-x, ЙЦУКЕН-позиции); instrumented: `AgendaScreenTest`
  89/89, `AgendaCursorFocusTest` 19/19 (включая `imeRussianLayout…`).
- AC-2: невидимого поля, `imeFocus`/`rootFocus`, фокусных `LaunchedEffect`
  и цикла ×6 в `AgendaScreen.kt` нет. **Выполнено** (grep — только
  комментарии-истории).
- AC-3: клавиши на входе без тапа. **Выполнено** —
  `agendaTakesKeyboardFocusWithoutATap` +
  `AgendaFocusRestorationTest.rootIsFocusedOnEntry` (фокус-семантика
  `agenda-key-host`); OQ-055 на повестке закрыт.
- AC-4: Back-гейт зелёный; поворот/диалог — фокус возвращается.
  **Выполнено** — FocusRestoration 6/6; **найден и закрыт регресс**:
  активная InputConnection хоста держала первый Back за IME (`ImeTracker:
  HIDE_SOFT_INPUT_BY_BACK_KEY`, воспроизведено adb на эмуляторе) — фикс:
  при открытии диалога хост гасит клавиатуру И фокус (`clearFocus()`),
  IME-связь деактивируется; проверено живым нажатием — палитра
  закрывается первым Back.
- AC-5: затронутые instrumented зелёные (R-INSTR) — 125/125 (включая
  `SharedKillRingFlowTest` через хук инъекции); `:app` unit зелёный;
  Maestro 00,70 — PASS; visual light/dark сняты, иерархии совпадают —
  визуального изменения нет (поле 1 dp ↔ вид 1 dp). **Выполнено.**

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.*
scripts/visual-sanity.sh
```

## Dogfood (R-DEPLOY, сборка `4101888` — в папке тестирования)

1. Вход в повестку → клавиатура поднялась сама; без тапа: `n`/`p` двигают
   строку, `f`/`b` листают неделю, `t` — TODO, RET открывает строку.
2. ЙЦУКЕН: `а`/`и` = недели, `т`/`з` = строки, `е` = TODO — без тапа.
3. Хорды: `C-v`/`M-v` листают окно (курсор остаётся видимым); `C-ф`
   (Ctrl + «а» в ЙЦУКЕН) двигает строку; `ч` под Alt = палитра M-x.
4. `C-s` → панель isearch; повторный `C-s` листает матчи, `C-g` закрывает
   и возвращает курсор; буквы идут в поле запроса.
5. Back: палитра/панель фильтров закрываются ПЕРВЫМ «Назад» (не выходом);
   повторный — по диспетчеру, как раньше.
6. Поворот: клавиши и клавиатура живут; `C-l` — центр/верх/низ как раньше.
7. Журнал (Диагностика): `ui.agenda.key command=<имя> source=…` прежнего
   формата; `ui.mx.open screen=agenda` для Alt+x.

## Запреты

- Не трогать семантику команд/фильтров/сохранения; save-pipeline не меняется.
- Не оставлять двух каналов ввода на повестке (атомарность).
- `focusable()`-корень не возвращается (урок T-310).

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: повестка — единственная поверхность с собственным слоем, не через `EmacsKeyboardHost`. |
| 2026-12-07 | Круг 1 (`4101888`): повестка атомарно на KeyHostView — поле 1 dp, `imeFocus`/`rootFocus`, preview-слушатель корня, цикл ×6, таблицы `AgendaKey`/`ListKey` и разбор IME-коммитов удалены; `agendaKeymap()`/`agendaImeKeymap()` (легаси-псевдонимы `ime-*` только для коммитов); диспетчер `onHostCommand` (имена = прежние logName, журнал прежний); панельный preview корня — только экранные C-s/C-r/C-g при фокусе в поле панели. Ядро: `Binding.Absorb` (M-s повестке не принадлежал), коммиты регистронезависимы (регистр — шум раскладки), `'\n'`→ENTER (T-293). **Регресс найден и закрыт**: активная InputConnection держала первый Back за IME (ImeTracker: HIDE_SOFT_INPUT_BY_BACK_KEY) — при открытии диалога хост делает `clearFocus()` (IME-связь гаснет, Back доходит до диспетчера). Гейт: unit `:app`/`:core:keys` зелёные; instrumented 125/125 (Agenda 89, CursorFocus 19, FocusRestoration 6, SharedKillRing 1, KeyHost 10); Maestro 00,70 PASS; visual light/dark; живой adb-прогон Back. Деплой `4101888` в папку (реестр). Круги: 1. Модель: primary (glm-5.3). |
| 2026-12-07 | **Dogfood владельца: пункты 1–6 работают** («работает 1-6 все пункты», 2026-12-07): клавиши с входа без тапа, ЙЦУКЕН, хорды, isearch-панель, Back закрывает панель/палитру первым нажатием, поворот/`C-l`. AC подтверждены; журнал (п.7) отдельно не проверялся — снимается на гейте T-331 с полным регрессом. |
