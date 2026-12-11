# T-378: Outline — кнопка Tab (org-cycle) + кнопка клавиатуры

- **ID:** T-378
- **Статус:** `in-progress`
- **Milestone:** вне milestone (dogfood-запрос владельца)
- **Связь со спецификацией:** S-036 §17 (FR-G, правка 2026-12-11, круг 2:
  FR-G6 — Tab); S-032 FR-C3 amend
- **Обоснование выбора движка:** `не применимо` — UI-аффордансы свёртки и
  подъёма IME; org-семантика, folding-модель не меняются; keymap += Tab.

## Контекст

Dogfood владельца 2026-12-11 (сборка `e93b1ce`, home.org): «в outline первая
задача в свёрнутом виде, развернуть не могу; клавиатуры тоже нет. Добавь
клавиатуру и кнопки управления, как минимум expand».

Root-cause (журнал 09:57:17–09:57:27: между открытием outline и уходом в
редактор НИ одного события строки):
1. Свёртка пальцем — только пункт меню строки (S-036 §3), меню открывается
   ДВОЙНЫМ тапом (S-061 FR-4). Одиночный тап ставит point — визуального
   отклика почти нет, владелец не находит путь развёртки.
2. Экранная клавиатура поднимается тапом по зазорам списка (S-058 FR-2,
   `detectTapGestures` на LazyColumn): строки потребляют тап, при полном
   экране свёрнутых строк (145) зазоров нет — клавиатура недостижима.

**Круг 2 (dogfood первой сборки T-378, `2417796`):** владелец отменил
шевроны «▸/▾» в строках и слот 32 dp («визуальный шум», «отступы
появляются», «сделай как в Emacs, ничего лишнего») — вместо них кнопка
**Tab** (org-cycle на строке под point). Кнопка «⌨» и быстрая панель
сохраняются. FR-G1 отменён, FR-G6 добавлен (S-036 §17).

## Описание работы

1. `OutlineScreen`: `foldAtPoint()` — `org-cycle` на строке под point
   (`rowIndexOf(point)` → `onToggleFolding(entry.headline)` если
   `hasChildren`; лист — no-op; point не двигается). Keymap outline +=
   `KeyCode.TAB` → команда `org-cycle` (аппаратный Tab = кнопка);
   диспетчер `onHostCommand` → `foldAtPoint()` (не при диалоге).
2. `OutlineActionRow`: кнопка **«Tab»** (testTag `outline-tab-action`,
   contentDescription «Свернуть/развернуть поддерево», строка
   `outline_key_tab`) → `foldAtPoint()`; кнопка **«⌨»**
   (`outline-keyboard-action`, «Клавиатура») → `showKeyboardFromTap()`
   (P-003). Строки БЕЗ шевронов и слотов (FR-A1 действует).
3. `MxCommands.QUICK_OUTLINE` += `byId(ORG_SHOW_SUBALL)`,
   `byId(OUTLINE_HIDE_SUBALL)` (быстрая панель, существующие команды).
4. `strings.xml`: `outline_keyboard`, `outline_key_tab`.
5. Тесты Robolectric + Maestro-флоу 30c (трассировка R-TRACE в комментариях).

Запреты: не менять жесты текстовой части строки (тап=point, двойной=меню,
долгий=narrowing); НЕ возвращать шевроны/отступы строк (отменены владельцем);
не трогать редактор/повестку/персистентность folding/STARTUP; не поднимать
IME при входе на экран (P-003); не добавлять зависимостей.

## Acceptance criteria

- AC-1: кнопка «Tab» в ряду действий (Loaded) переключает свёртку поддерева
  строки под point (журнал `ui.outline.fold`); на листе — no-op; point не
  двигается; аппаратный Tab — тот же путь. Строки без шевронов/отступов.
- AC-2: тап по тексту строки по-прежнему ставит point, двойной — меню,
  долгий — сужение; «…» у свёрнутых появляется/исчезает.
- AC-3: кнопка «⌨» поднимает экранную клавиатуру (`keyboardShownByTap`),
  клавиши outline работают без дополнительных тапов.
- AC-4: быстрая панель содержит «Развернуть все поддеревья» / «Свернуть все
  поддеревья»; они работают (expandAll/collapseAll).
- AC-5: регрессия не сломана: меню строки (двойной тап), narrowing (долгий
  тап), персистентность folding, keymap остальных клавиш.
- AC-6: тесты зелёные (Robolectric outline + новые; instrumented
  OutlineScreenTest/FoldingPersistenceInstrumentedTest; Maestro-подсеть
  + новый 30c); visual sanity light/dark.
- AC-7: dogfood владельца подтверждён (чек-лист ниже).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY).
- Независимое ревью (R-REVIEW-IND, M-задача) — отчёт в docs/reviews/
  (круг 1 — PASS 0/0/2; круг 2 — дельта-ревью).
- Круги и модели — в истории (R-MODEL).

## Dogfood-чек-лист

1. home.org в outline: тап по тексту первой задачи (point на ней) → кнопка
   «Tab» над списком → поддерево свёрнуто/развёрнуто, «…» появляется/
   исчезает. На строке без детей Tab ничего не делает. (AC-1)
2. Строки — как в Emacs: без стрелок и лишних отступов; тап по тексту =
   point, двойной = меню, долгий = сужение. (AC-2)
3. Кнопка «⌨» → появилась экранная клавиатура → C-v/M-v листают, C-s
   открывает поиск без дополнительных тапов. (AC-3)
4. Свайп справа-налево → быстрая панель → «Развернуть все поддеревья» →
   все дети видны; «Свернуть все поддеревья» → только заголовки. (AC-4)
5. Выйти из файла и открыть снова — свёртка восстановилась (персистентность
   не сломана). (AC-5)
6. Аппаратная/экранная клавиша Tab — тот же org-cycle на строке под point.
   (AC-1)

## Необходимые тесты

- Robolectric `OutlineScreenRobolectricTest`:
  - `rowHasNoChevron` — строки без шеврона (восстановлен);
  - `tabButton_togglesFoldingOfRowUnderPoint` (point=0 → headline 0);
  - `tabButton_onLeafRow_isNoOp` (point на листе, point не сдвинут);
  - `hardwareTab_togglesFoldingOfRowUnderPoint` (keymap Tab → org-cycle);
  - `tabButton_collapseThenExpand_roundTrip` (hoisted folding, «…»);
  - `keyboardButton_raisesKeyboardViaHost` (`keyboardShownByTap`);
  - `quickPanel_hasFoldAllCommands`.
- Instrumented (R-INSTR): `OutlineScreenTest`, `FoldingPersistenceInstrumentedTest`.
- Maestro: `30c_outline_fold_button.yaml` (point + Tab; одноразовый прогон
  автором) + подсеть `00,30,30b,30c,35,36,38,39,39a,fold_persist,108`.
- Visual sanity: light/dark скрины outline (кнопки ниже статус-бара, без
  шевронов, читаемость).

## Риски

- Tab на листе — молчаливый no-op (как в Emacs); владелец выбрал модель.
- Keymap += Tab — новых конфликтов нет (Tab не был привязан).
- IME по «⌨» может перекрыть низ списка → imePadding уже есть (S-043 FR-5).
- Existing Maestro-флоу тапают строки по тексту — layout строк не менялся
  в итоговой редакции (шевроны отменены), регресс-риск минимален.

## Зависимости

- От: S-036 §17 (accepted), S-061 (жесты), S-058/P-003 (клавиатура по тапу).
- На: dogfood владельца; T-376 (независима, R-DEBT = 2 на время dogfood).

## Оценка сложности

M (1 экран + строки + quick panel + тесты + флоу).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`
  (стражи состава QUICK_OUTLINE: 1 → 3, ревью T-378 minor-2)
- `.maestro/30c_outline_fold_button.yaml` (новый)
- `docs/specs/S-036-outline-tab-folding.md`, `docs/specs/S-032-unified-tap-gestures.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по dogfood-запросу владельца (outline: нельзя развернуть задачу, нет клавиатуры); правка S-036 §17 accepted |
| 2026-12-11 | Круг 1 (primary qwen4-max): реализация FR-G1…G4 (шевроны строк); Robolectric outline 96/96 (+7), MxCommandsTest 44/44, instrumented outline-классы, Maestro 11/11 + 30c, visual sanity; ревью R-REVIEW-IND PASS 0/0/2 (minor закрыты) |
| 2026-12-11 | Круг 2 (primary qwen4-max; причина: спека — dogfood-решение владельца): шевроны «▸/▾» и слот 32 dp ОТМЕНЕНЫ («визуальный шум», «как в Emacs»); вместо них кнопка Tab + аппаратный Tab = org-cycle на строке под point (FR-G6); «⌨» и быстрая панель сохранены; OutlineRow возвращён к исходному виду (проверено: байт-в-байт с 7aa954f); Robolectric 95/95, instrumented зелёные, Maestro 11/11, visual light/dark |
| 2026-12-11 | Дельта-ревью круга 2 PASS 0/0/2 ([отчёт](../reviews/T-378-outline-fold-button-review.md)): minor-3 (гонка point/Tab во флоу 30c) закрыт перестановкой шагов (point в шаге 3, Tab в шаге 5 — между ними клавиатура; selected-селекторы Maestro эмпирически не работают — testing-flaky п.42), рерун 00,30c 2/2; minor-4 (устаревший R-TRACE-комментарий) закрыт |