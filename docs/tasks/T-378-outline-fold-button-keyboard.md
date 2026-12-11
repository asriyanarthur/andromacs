# T-378: Outline — кнопка клавиатуры + аппаратный Tab (org-cycle)

- **ID:** T-378
- **Статус:** `done` — 2026-12-11: «принимаю» (круг 2) + отмена лишнего
  (круг 3 — по инструкциям владельца); финальная сборка `8eb3475`+ в
  работе у владельца (C-v-дефект вынесен и закрыт T-379)
- **Milestone:** вне milestone (dogfood-запрос владельца)
- **Связь со спецификацией:** S-036 §17 (FR-G; итоговая редакция — круг 3)
- **Обоснование выбора движка:** `не применимо` — UI-аффорданс подъёма IME и
  keymap; org-семантика и folding-модель не меняются.

## Контекст

Dogfood владельца 2026-12-11 (сборка `e93b1ce`, home.org): «в outline первая
задача в свёрнутом виде, развернуть не могу; клавиатуры тоже нет».

Root-cause (журнал: между открытием outline и уходом в редактор НИ одного
события строки): свёртка пальцем — только меню по двойному тапу (S-061),
одиночный тап ставит point без видимого отклика; экранная клавиатура
поднималась тапом по зазорам списка (S-058 FR-2) — при 145 свёрнутых строках
зазоров нет, видимой кнопки нет.

**Эволюция решения (все — по явным решениям владельца в тот же день):**
- Круг 1: шевроны «▸/▾» у строк + слот 32 dp → ОТМЕНЕНО («визуальный шум»,
  «отступы появляются», «как в Emacs»).
- Круг 2: кнопка «Tab» + глобальная свёртка в быстрой панели → принято
  («принимаю») С ОТМЕНОЙ лишнего.
- **Круг 3 (итог):** кнопка Tab — «лишняя»; свайп-свёртка — «пока не нужна».
  Остаются: кнопка **«⌨»** (подъём IME по тапу, P-003) и **аппаратный Tab** =
  org-cycle на строке под point. Строки/меню/жесты/быстрая панель — как до
  T-378. Свёртка пальцем — меню строки (двойной тап), как прежде.

## Описание работы (итог)

1. `OutlineScreen`: `foldAtPoint()` — org-cycle на строке под point
   (`rowIndexOf(point)` → `onToggleFolding` если `hasChildren`; лист — no-op;
   point не двигается); keymap outline += `KeyCode.TAB` → `org-cycle`;
   диспетчер `onHostCommand` (не при диалоге).
2. `OutlineActionRow`: кнопка **«⌨»** (testTag `outline-keyboard-action`,
   contentDescription «Клавиатура», строка `outline_keyboard`) →
   `hostController.showKeyboardFromTap()`.
3. `strings.xml`: `outline_keyboard`.
4. Тесты Robolectric + Maestro-флоу 30c (только клавиатура).

Запреты: не менять жесты строк; НЕ возвращать шевроны/отступы/кнопку Tab/
свайп-свёртку (все отменены владельцем); не трогать редактор/повестку/
персистентность folding/STARTUP/быструю панель; не поднимать IME при входе
(P-003); не добавлять зависимостей.

## Acceptance criteria

- AC-1: кнопка «⌨» в ряду действий (Loaded) поднимает экранную клавиатуру
  (`keyboardShownByTap`); клавиши outline работают без дополнительных тапов.
- AC-2: аппаратный Tab — org-cycle на строке под point (журнал
  `ui.outline.fold` + `ui.outline.key command=org-cycle`); лист — no-op;
  point не двигается; остальной keymap не меняется.
- AC-3: регрессия не сломана: строки без шевронов/отступов/кнопки Tab;
  тап=point, двойной=меню (свёртка в меню), долгий=narrowing; «…»;
  персистентность folding; быстрая панель — прежняя (только isearch-forward).
- AC-4: тесты зелёные (Robolectric outline; MxCommandsTest — исходные стражи;
  instrumented outline-классы; Maestro-подсеть + 30c); visual sanity.
- AC-5: dogfood владельца подтверждён.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY).
- Независимое ревью (R-REVIEW-IND) — отчёт в docs/reviews/ (круги 1–3).
- Круги и модели — в истории (R-MODEL).

## Dogfood-чек-лист

1. home.org в outline: кнопка «⌨» над списком → появилась экранная
   клавиатура → C-v/M-v листают, C-s открывает поиск без дополнительных
   тапов. (AC-1)
2. Строки — как в Emacs: без стрелок, отступов и кнопки Tab; тап по тексту =
   point, двойной = меню (там «Развернуть/Свернуть поддерево»), долгий =
   сужение. (AC-3)
3. Аппаратный Tab (если клавиатура подключена): point на задаче → Tab
   сворачивает/разворачивает поддерево; на листе — no-op. (AC-2)
4. Выйти и открыть файл снова — свёртка восстановилась. (AC-3)
5. Быстрая панель (свайп справа-налево) — прежняя (только «Найти»);
   глобальная свёртка — через M-x (org-show-suball/outline-hide-suball).
   (AC-3)

## Необходимые тесты

- Robolectric `OutlineScreenRobolectricTest`:
  - `rowHasNoChevron` — строки без шеврона;
  - `hardwareTab_togglesFoldingOfRowUnderPoint` / `_onLeafRow_isNoOp` /
    `_collapseThenExpand_roundTrip` (FR-G6);
  - `keyboardButton_raisesKeyboardViaHost` (FR-G3);
  - `quickPanel_staysIsearchOnly` (FR-G4 отменён — страж состава).
- `MxCommandsTest` — исходные стражи (QUICK_OUTLINE=1), без изменений.
- Instrumented (R-INSTR): `OutlineScreenTest`, `FoldingPersistenceInstrumentedTest`.
- Maestro: `30c_outline_keyboard.yaml` (только клавиатура) + подсеть
  `00,30,30b,30c,35,36,38,39,39a,fold_persist,108`.
- Visual sanity: light/dark outline (кнопка «⌨» ниже статус-бара, без
  шевронов/Tab).

## Риски

- Доставка аппаратного Tab в KeyHost — известное ограничение фокус-траверсала
  (наблюдение N6 ревью); событие проверяется dogfood п.3.
- IME по «⌨» перекрывает низ списка → imePadding уже есть (S-043 FR-5).
- Минимальный итоговый diff → регресс-риск минимален.

## Зависимости

- От: S-036 §17 (accepted), S-061 (жесты), S-058/P-003 (клавиатура по тапу).
- На: dogfood владельца; T-376 (независима).

## Оценка сложности

M суммарно (3 круга по dogfood); круг 3 — S (удаления + возвраты).

## Затронутые файлы (итог круга 3)

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
  (foldAtPoint + keymap Tab + диспетчер + кнопка «⌨»)
- `app/src/main/res/values/strings.xml` (outline_keyboard)
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`
- `.maestro/30c_outline_keyboard.yaml` (новый)
- `docs/specs/S-036-outline-tab-folding.md`, `docs/specs/S-032-unified-tap-gestures.md`
- НЕ изменены в итоге: MxCommands.kt, MxQuickPanel.kt, MxCommandsTest.kt
  (возвращены к исходным), OutlineRow (байт-в-байт как до T-378).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по dogfood-запросу владельца (outline: нельзя развернуть задачу, нет клавиатуры); правка S-036 §17 accepted |
| 2026-12-11 | Круг 1 (primary qwen4-max): шевроны строк + слот 32 dp + «⌨» + quick panel; Robolectric 96/96, MxCommands 44/44, Maestro 11/11 + 30c, visual; ревью PASS 0/0/2 (minor закрыты) |
| 2026-12-11 | Круг 2 (primary qwen4-max; причина: спека — dogfood-решение): шевроны отменены; кнопка Tab + аппаратный Tab = org-cycle на point (FR-G6); OutlineRow байт-в-байт исходный; Robolectric 95/95, Maestro 11/11, visual; дельта-ревью PASS 0/0/2 (minor-3 гонка point/Tab закрыт перестановкой шагов — testing-flaky п.42; minor-4 — комментарий) |
| 2026-12-11 | Круг 3 (primary qwen4-max; причина: спека — «принимаю» + отмена лишнего): кнопка Tab и свайп-свёртка ОТМЕНЕНЫ владельцем; итог — только «⌨» + аппаратный Tab; MxCommands/MxQuickPanel/MxCommandsTest возвращены к исходным; флоу 30c → только клавиатура; Robolectric 94/94, MxCommands 44/44, instrumented зелёные, visual light/dark PASS; fold_persist — фикс флоу фильтром + самоочистка (major-5 ревью закрыт, репродьюсер 3/3), testing-flaky п.43/44; финальная подсеть 11/11 |
| 2026-12-11 | **ЗАКРЫТО:** «принимаю» (круг 2) + итоговая редакция (круг 3) по инструкциям владельца; C-v-дефект вынесен в T-379 и закрыт там («работает») |
| 2026-12-11 | Post-close test-gate (найден полным check.sh в T-376): системный glyph «⌨» добавлен в whitelist `IconGlyphCoverageTest` (`57baeb3`); call-site уже имел FontFamily.Default, продуктовый код не менялся |