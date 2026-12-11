# T-378: Outline — видимая кнопка свёртки строки + кнопка клавиатуры

- **ID:** T-378
- **Статус:** `in-progress`
- **Milestone:** вне milestone (dogfood-запрос владельца)
- **Связь со спецификацией:** S-036 §17 (FR-G, правка 2026-12-11); S-032 FR-C3 amend
- **Обоснование выбора движка:** `не применимо` — UI-аффордансы свёртки и
  подъёма IME; org-семантика, folding-модель и keymap не меняются.

## Контекст

Dogfood владельца 2026-12-11 (сборка `e93b1ce`, home.org): «в outline первая
задача в свёрнутом виде, развернуть не могу; клавиатуры тоже нет. Добавь
клавиатуру и кнопки управления, как минимум expand. В режиме редактирования
поддерево разворачивается — оно не пустое».

Root-cause (журнал 09:57:17–09:57:27: между открытием outline и уходом в
редактор НИ одного события строки):
1. Свёртка пальцем — только пункт меню строки (S-036 §3), меню открывается
   ДВОЙНЫМ тапом (S-061 FR-4). Одиночный тап ставит point — визуального
   отклика почти нет, владелец не находит путь развёртки.
2. Экранная клавиатура поднимается тапом по зазорам списка (S-058 FR-2,
   `detectTapGestures` на LazyColumn): строки потребляют тап
   (`combinedClickable`), при полном экране свёрнутых строк (145) зазоров
   нет — клавиатура недостижима. Видимой кнопки подъёма IME нет.

Решение владельца = правка S-036 (FR-G): кнопка свёртки возвращается
(отмена FR-A1/A3 в части шеврона), кнопка «⌨» в ряду действий, глобальная
свёртка в быстрой панели.

## Описание работы

1. `OutlineRow` (OutlineScreen.kt): тело строки оборачивается в `Row` —
   слева фиксированный слот 32 dp: у строк с детьми кнопка «▸»/«▾»
   (`clickable`, testTag `outline-fold-<line>`, contentDescription
   «Развернуть/Свернуть поддерево»), у листьев — `Spacer`. Тап кнопки →
   `onToggle(headline)` (существующий `viewModel::toggleFolding`, журнал
   `ui.outline.fold`). Текстовая Column сохраняет жесты/отступы
   (`weight(1f)` вместо `fillMaxWidth`); пассивный захват тапа и
   `tapColumn` не трогаются (textBounds — окна Text).
2. `OutlineActionRow`: новый параметр `onShowKeyboard: (() -> Unit)?` —
   кнопка «⌨» (testTag `outline-keyboard-action`, contentDescription
   «Клавиатура», строка `outline_keyboard`). Вызов в OutlineScreen:
   `{ hostController.showKeyboardFromTap() }`.
3. `MxCommands.QUICK_OUTLINE` += `byId(ORG_SHOW_SUBALL)`,
   `byId(OUTLINE_HIDE_SUBALL)` (быстрая панель, существующие команды).
4. `strings.xml`: `outline_keyboard` («Клавиатура»).
5. Тесты Robolectric + Maestro-флоу 30c (трассировка R-TRACE в комментариях).

Запреты: не менять жесты текстовой части строки (тап=point, двойной=меню,
долгий=narrowing); не трогать редактор/повестку/keymap/персистентность
folding/STARTUP; не поднимать IME при входе на экран (P-003); не добавлять
зависимостей; соседний код не рефакторить.

## Acceptance criteria

- AC-1: у строк с детьми видна кнопка «▸» (свёрнуто) / «▾» (развёрнуто);
  тап переключает свёртку поддерева (журнал `ui.outline.fold`); у листьев
  кнопки нет; слот 32 dp у всех строк (выравнивание единообразно).
- AC-2: тап кнопки не ставит point, не открывает меню, не сужает дерево.
- AC-3: кнопка «⌨» в ряду действий (Loaded) поднимает экранную клавиатуру
  (`keyboardShownByTap`), клавиши outline работают без дополнительных тапов.
- AC-4: быстрая панель содержит «Развернуть все поддеревья» / «Свернуть все
  поддеревья»; они работают (expandAll/collapseAll).
- AC-5: регрессия не сломана: «…» у свёрнутых, меню строки (двойной тап),
  narrowing (долгий тап), point (одиночный тап), персистентность folding.
- AC-6: тесты зелёные (Robolectric outline + новые; instrumented
  OutlineScreenTest/FoldingPersistenceInstrumentedTest; Maestro-подсеть
  + новый 30c); visual sanity light/dark.
- AC-7: dogfood владельца подтверждён (чек-лист ниже).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY).
- Независимое ревью (R-REVIEW-IND, M-задача) — отчёт в docs/reviews/.
- Круги и модели — в истории (R-MODEL).

## Dogfood-чек-лист

1. home.org в outline (всё свёрнуто): у первой задачи видна кнопка «▸» →
   тап → поддерево развёрнуто (дети видны), кнопка стала «▾» → тап → свёрнуто,
   «…» вернулся. (AC-1)
2. Тап по «▸»/«▾» НЕ перемещает курсор-выделение строки и НЕ открывает меню;
   тап по тексту строки по-прежнему ставит point, двойной — меню, долгий —
   сужение. (AC-2, AC-5)
3. Кнопка «⌨» над списком → появилась экранная клавиатура → C-v/M-v листают,
   C-s открывает поиск без дополнительных тапов. (AC-3)
4. Свайп справа-налево → быстрая панель → «Развернуть все поддеревья» → все
   дети видны; «Свернуть все поддеревья» → только заголовки. (AC-4)
5. Выйти из файла и открыть снова — свёртка восстановилась (персистентность
   не сломана); «…» у свёрнутых на месте. (AC-5)
6. Малый файл (demo.org): кнопки только у строк с детьми; текст строк
   выровнен единообразно. (AC-1)

## Необходимые тесты

- Robolectric `OutlineScreenRobolectricTest` (новые):
  - кнопка видна у родителя, отсутствует у листьев; глиф ▸/▾ по состоянию;
  - тап кнопки вызывает onToggleFolding с нужным headline;
  - тап кнопки не ставит point (selected другой строки сохраняется) и не
    открывает меню;
  - кнопка «⌨» → `KeyHostRegistry.current()?.keyboardShownByTap == true`;
  - быстрая панель содержит outline-quick-item-org-show-suball /
    outline-quick-item-outline-hide-suball.
- Instrumented (R-INSTR): `OutlineScreenTest` (2 IME-теста),
  `FoldingPersistenceInstrumentedTest`.
- Maestro: новый `30c_outline_fold_button.yaml` (одноразовый прогон автором
  обязателен) + подсеть `00,30,30b,30c,35,36,38,39,39a,fold_persist,108`.
- Visual sanity: light/dark скрины outline (кнопки ниже статус-бара,
  читаемость, тап работает).

## Риски

- Слот 32 dp сужает org-текст → принято владельцем (явный запрос кнопок);
  visual sanity проверяет читаемость.
- Existing Maestro-флоу тапают строки по тексту → сдвиг текста не влияет
  (tapOn по центру узла); подсеть прогоняется.
- IME по кнопке может перекрыть низ списка → imePadding уже есть (S-043 FR-5).
- Глиф «⌨» может рендериться emoji-стилем → visual sanity; при проблеме —
  замена на текстовую метку (без новых зависимостей).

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
| 2026-12-11 | Круг 1 (primary qwen4-max): реализация FR-G1…G4; Robolectric outline 96/96 (+7 новых, rowHasNoChevron → rowHasNoChevronForLeafRows по правке спеки), MxCommandsTest 44/44 (стражи QUICK_OUTLINE обновлены), instrumented OutlineScreenTest + FoldingPersistenceInstrumentedTest зелёные; флоу 30c создан |
| 2026-12-11 | Maestro-подсеть 11/11 (00,30,30b,30c,35,36,38,39,39a,fold_persist,108), 30c с первого прогона; visual sanity light/dark PASS (кнопки ниже статус-бара, тап «▸» разворачивает, читаемость обеих тем) |
| 2026-12-11 | Ревью R-REVIEW-IND PASS 0/0/2 ([отчёт](../reviews/T-378-outline-fold-button-review.md), статическое — shell ревьюера запрещён): minor-1 (гонка BACK с холодным Gboard во флоу 30c) закрыт inputText-синхронизацией по testing-flaky п.25, рерун 00,30c 2/2; minor-2 (MxCommandsTest.kt не в «Затронутых файлах») закрыт правкой контракта |