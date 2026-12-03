# T-289: Повестка — клавиши `f`/`b`/`t`, подсветка курсора, единый рендер

- **ID:** T-289
- **Статус:** `done` (2026-12-03)
- **Milestone:** M70
- **Связь со спецификацией:** [S-053](../specs/S-053-agenda-editable-cursor.md)
  (FR-1…FR-7; AC-2, AC-4, AC-5, AC-6)
- **Обоснование выбора движка:** `Rust/нативно` — UI-слой клавиш и подсветки;
  запись TODO — существующий `TodoCycleRepository` → save-pipeline (ADR-0023).
  Emacs-sidecar не требуется.

## Контекст

После T-288 есть `AgendaLayout.items`, `AgendaUiState.cursorKey`,
`AgendaViewModel.moveCursor/anchorCursor`. Экран всё ещё рисует строки двумя
ветками и не слушает клавиатуру.

## Описание работы

1. `AgendaScreen`: рендер `LazyColumn` из `AgendaLayout.items(state)` —
   `DayHeader` → `AgendaDayHeader`, `SectionHeader` → `AgendaSectionHeader`,
   `Row` → `AgendaRow`; testTag'и (`agenda-row-*`, `agenda-day-*`,
   `agenda-section-*`, `agenda-list`) сохраняются.
2. `AgendaKeys.kt`: `enum class AgendaKey { NEXT_ROW, PREVIOUS_ROW, TODO }` +
   `fun forHardwareKey(key: Key, ctrl: Boolean, alt: Boolean): AgendaKey?`
   (`F`/`N`/`C-f`/`C-n` → NEXT; `B`/`P`/`C-b`/`C-p` → PREVIOUS; `T` без
   модификаторов → TODO).
3. `AgendaScreen`: `FocusRequester` + `focusable()` + `onPreviewKeyEvent` на
   корневом `Box`; слой инертен при `mxSheetOpen`, `filterPanelOpen`,
   `planningTarget != null`, `pendingCommand != null` (FR-4); фокус
   возвращается через `LaunchedEffect` на закрытие диалогов.
4. Строка курсора: фон `primaryContainer` + `semantics { selected = true }`
   (тег строки прежний); `LazyListState` + скролл к индексу строки
   (`animateScrollToItem` для шага 1, `scrollToItem` для держания).
5. `t` → `onCycleTodo(entry.filePath, entry.startLine)` (S-051), курсор
   ре-анкерится после `refreshKey` (S-051 FR-4). Без курсора `t` только
   ставит курсор.
6. Журнал `ui.agenda.key` (`command`, `source=hardware`, `boundary`).
7. Instrumented-тесты `AgendaScreenTest`: `performKeyInput` для `f`/`b`/`t`,
   инертность при M-x/панели, `t` без курсора.

## Acceptance criteria

- **AC-1.** `f`/`b` (и `C-f`/`C-b`, `n`/`p`) двигают курсор, подсветка
  переезжает, строка проскроллена в видимую область.
- **AC-2.** `t` меняет TODO строки под курсором (колбэк `onCycleTodo` с
  `(filePath, startLine)`); без курсора `t` только ставит курсор.
- **AC-3.** Клавиши инертны при открытом M-x/панели фильтров/DatePicker;
  pending-row (S-051) работает как раньше; фокус возвращается после закрытия.
- **AC-4.** Подсветка читаема в light и dark (visual sanity); `selected`
  виден тестам.
- **AC-5.** Журнал `ui.agenda.key` без путей/заголовков.
- **AC-6.** `AgendaScreenTest`, `AgendaViewModelTest`, `AgendaLayoutTest`
  зелёные; `./gradlew :app:assembleDebug` проходит.

## Проверки

- `./gradlew :app:testDebugUnitTest`
- R-INSTR: `./gradlew :app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest`
- visual sanity: эмулятор, скриншоты light+dark, `uiautomator dump`.
- `./gradlew :app:assembleDebug` перед деплоем.

## Запреты

- Не менять `AgendaPresentation`, M-x-реестр, pending-row-логику S-051.
- Не менять save-pipeline/Room/parser.
- Не добавлять зависимости и string-ресурсы (FR: новых строк нет).
- Не ломать testTag'и, на которые опираются Maestro-флоу.

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaKeys.kt` (new)
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`

## Ревизия 2026-12-03 (ночь): команды с экранной клавиатуры не зависят от раскладки

- **Статус:** `done` (2026-12-03, ночь; dogfood-фикс, третий круг T-289)
- **Корень (проверено на устройстве владельца CPH2747 по wifi-отладке):**
  IME владельца — Unexpected Keyboard (`juloo.keyboard2`) в русской раскладке
  ЙЦУКЕН. Тап по клавише на позиции `f` коммитит кириллическую «а», на позиции
  `b` — «и»; `runImeText` знает только ASCII `f/b/n/p/t` и молча игнорирует
  остальные символы (`else -> Unit`). Журнал устройства: тапы f/b-позиций не
  дают ни `ui.agenda.week_shift`, ни `ui.agenda.key`; инжект `KEYCODE_F`
  (аппаратный путь, раскладко-независимый) листает неделю повторно без проблем
  (offset 1→2→3). Эмулятор с Gboard (латиница) баг не воспроизводит.
  Единичные «шаги» в журнале владельца — `next-row` (строка, не неделя) и
  сдвиги от кнопок ‹ ›; недельные клавиши в русской раскладке мертвы.
  Второй механизм («один шаг и тишина», воспроизведён instrumented-тестом
  `imeRepeatedWeekPressesAccumulateTheOffset`: 3 коммита «f» → offset 1):
  legacy `BasicTextField(value, onValueChange)` не сбрасывает внутреннее
  состояние, когда параметр `value` не меняется (всегда `""`) — повторный
  коммит ТОГО ЖЕ символа не меняет поле, `onValueChange` не звался.
  Unexpected Keyboard коммитит заменой → первое нажатие проходит, повторные
  теряются; Gboard на эмуляторе баг не воспроизводил.
- **Работа:** (1) невидимое поле переведено на `TextFieldState`
  (`rememberTextFieldState`): коллектор `snapshotFlow` разбирает коммит и
  ЯВНО очищает буфер (`edit { replace(0, length, "") }`) до исполнения команд —
  повторный коммит того же символа снова меняет состояние; обработчик свежий
  через `rememberUpdatedState` (R-DISCIPLINE). (2) маппинг IME-символа по
  ФИЗИЧЕСКОЙ позиции клавиши (как org-agenda): `AgendaKeys.imeCommandChar`
  нормализует кириллицу ЙЦУКЕН `а/и/т/з/е` (позиции f/b/n/p/t) в латинские
  команды; `runImeText` использует её. Аппаратный путь (`forHardwareKey`,
  физические `Key`) не меняется.
- **Файлы:** `AgendaKeys.kt`, `AgendaScreen.kt` (runImeText),
  `AgendaKeysTest` (new, unit), `AgendaScreenTest` (instrumented).
- **AC:**
  - **AC-R1.** `performTextInput("а")` листает неделю вперёд, повторные —
    накапливают offset; «и» — назад; «т»/«з» — строки; «е» — TODO.
  - **AC-R2.** Латиница работает как раньше (f/b — неделя, n/p — строки,
    t — TODO); регистр не важен; прочие символы игнорируются.
  - **AC-R3.** На устройстве владельца тап f-позиции в русской раскладке
    листает неделю повторно (проверка по wifi-adb + журнал).
  - **AC-R4.** unit затронутых + R-INSTR `AgendaScreenTest`, `AgendaKeysTest`
    зелёные; assembleDebug проходит.
- **Запреты:** не менять `forHardwareKey`, `AgendaPresentation`, семантику
  `C-f`/`C-b` (алиасы строк, ред. 2026-12-03); не трогать testTag'и Maestro.
- **Проверки:** `./gradlew :app:testDebugUnitTest --tests '*AgendaKeysTest*'`;
  R-INSTR `AgendaScreenTest` + `AgendaKeysTest`; деплой + тапы на устройстве.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-03 | Создано (S-053 accepted 2026-12-03 «принимаю») |
| 2026-12-03 | Выполнено: рендер из `AgendaLayout.items`, `AgendaKey` + `onPreviewKeyEvent` (f/b/n/p, C-f/C-b, t), подсветка `primaryContainer` + `selected`, авто-скролл к курсору, инертность при M-x/панели/DatePicker; AgendaScreenTest 66/0; visual light+dark на устройстве (`t`: TODO→NEXT). |

> Круги: 1; модель основной сессии (DeepSeek V4.1 Flash 1017).
| 2026-12-03 | Ревью независимым тестировщиком (docs/reviews/S-053-review-cursor.md): 6 дефектов (D-1 blocker — краш LazyColumn на повторном `file:line`; D-2/D-3 курсор; D-4 слепая запись с экрана ошибки; D-5 журнал `ui.mx.command`; D-6 журнал на пустой повестке). Все исправлены в `79bcbc9`, тесты ревьюера (`AgendaCursorContractTest`, `AgendaCursorFocusTest`, `AgendaFocusRestorationTest`) — в регрессе. Итог: unit 1075/0, agenda instrumented 84/0. Круги: 2. |
| 2026-12-03 | Dogfood владельца: семантика `f`/`b` исправлена на org-agenda-later/earlier (листают неделю), строки — `n`/`p` (`C-f`/`C-b` — алиасы строк). Клавиатура/фокус переживают сдвиг недели и пустую неделю. unit 1078/0, agenda instrumented 87/0, Maestro 00,70,75,80,85 — 5/5. |
| 2026-12-03 (ночь) | Dogfood владельца: «f/b — один шаг и тишина». Корень проверен на устройстве по wifi-adb: (1) legacy-поле не сбрасывало буфер → повторные коммиты того же символа терялись; (2) ЙЦУКЕН-кириллица игнорировалась маппингом. Фикс: `TextFieldState` + явная очистка буфера, `AgendaKeys.imeCommandChar` (позиции f/b/n/p/t в обеих раскладках). unit 1084/0 (+`AgendaKeysTest` 6), `AgendaScreenTest` 71/71 (эмулятор, `am instrument` — после инцидента с connected-прогоном на телефоне владельца прогоны только адресно на эмулятор), visual light+dark, подтверждение владельца на устройстве. Круги: 3. |
