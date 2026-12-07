# T-312: isearch во всех режимах

- **ID:** T-312
- **Статус:** `done` (2026-12-07 — «ок» владельца по dogfood, закрытие M79)
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-1/FR-5/FR-7
- **Движок:** `нативно`

## Цель

`C-s`/`C-r`/`C-g` открывают/листают поиск во всех семи поверхностях.

## Найдено при старте

1. **`C-s` при открытой панели не работал в T-310.** Слушатель стоял только на
   скрытом IME-поле, а при открытой панели фокус — в её поле ввода: повторный
   `C-s`/`C-g` не доходили. Исправлен хост в T-316 (слушатель на корне, вдоль
   пути фокуса); здесь это покрыто тестами.
2. **«Назад» и смена экрана.** Открытость новой панели повестки и мини-панели
  версии — тот же hoisted-флаг `findPanelOpen` AppRoot, что у панелей
  outline/occur/editor: системный «Назад» закрывает панель, смена экрана —
  тоже (единый диспетчер «Назад», S-026 FR-3).

## Файлы (факт)

- `feature/agenda/AgendaRowSearch.kt` (новый) — литеральный поиск по
  отображаемому тексту строк (`matchRows`, `step` с заворотом);
- `feature/agenda/AgendaViewModel.kt` — `rowTexts(faces)` (текст строк для
  поиска, тот же формат, что копирует `regionText`);
- `feature/agenda/AgendaScreen.kt` — `AgendaSearchPanel` (запрос, счётчик,
  ‹ › ✕, Enter — принять), `C-s`/`C-r`/`C-g`, прыжок курсора на матч с
  прямой прокруткой (не T-307), M-x `isearch-forward`, тап по строке
  принимает поиск; параметры `findPanelOpen`/`onOpenFindPanel`/
  `onCloseFindPanel`/`onCursorTo`/`rowTexts`;
- `feature/versions/FileVersionsScreen.kt` — `VersionFindPanel`: `C-s`/`C-r`
  листают матчи по тексту снимка, выделение поля подсвечивает текущий матч,
  прокрутка к матчу, `C-g` закрывает; параметры панели;
- `feature/mx/MxCommands.kt` — `isearch-forward` в `MxMode.AGENDA`
  (`forAgenda` — всегда);
- `feature/search/SearchScreen.kt` — `C-r` тоже фокусирует поле запроса
  (P-003 §3.4);
- `ui/AppRoot.kt` — панель повестки и версии в сигналах «Назад», журналы
  `ui.agenda.search_close`/`ui.version.find_close`;
- тесты: JVM `AgendaRowSearchTest` (4), `MxCommandsTest` (состав палитры
  повестки +isearch); instrumented `AgendaCursorFocusTest` +2,
  `VersionViewScreenTest` +1, `OccurScreenTest` +1, `OutlineScreenTest` +1,
  `SearchScreenTest` +1, `ClocktableScreenTest` +1.

## Контракт (как реализовано)

1. `C-s` при закрытой панели — открыть; повтор — следующий матч, `C-r` —
   предыдущий (с заворотом), `C-g` — закрыть. Работает и при фокусе в поле
   панели (корень слушает путь фокуса, FR-7).
2. Повестка: литеральный, регистронезависимый поиск по видимому тексту
   строк (заголовок, категория, лидер); заголовки дней/сетка/`now` не
   матчатся. Курсор переходит на матч прямой прокруткой
   (`animateScrollToItem`), минуя правило T-307. `C-g` возвращает курсор на
   стартовую строку и очищает запрос. Enter/тап по строке принимают поиск
   (панель закрывается, курсор остаётся на матче). M-x `isearch-forward` —
   то же, что `C-s`.
3. Версия: литеральный поиск по тексту снимка, прокрутка к матчу, текущий
   матч подсвечен выделением поля; текст не меняется; `C-g` закрывает панель.
4. Пустой запрос — `0/0`, без ошибок; запросы не логируются (журналируются
   только команды: `ui.agenda.key command=isearch-forward|isearch-backward|
   keyboard-quit`, `ui.version.key`).
5. Outline/`*Occur*`/`*Clocktable*` — вход по `C-s` в существующую панель
  «Найти» (сделан в T-310), `C-g` закрывает; результаты поиска — `C-s`/`C-r`
  фокусируют поле запроса.

## AC — статус

- AC-1: JVM — `AgendaRowSearchTest` (поиск по видимой строке, литеральность,
  счётчик, заворот) — 4/4; `MxCommandsTest` — палитра повестки. **Выполнено.**
- AC-2: instrumented — каждая поверхность: `C-s` открывает поиск, повтор
  листает, `C-g` закрывает: повестка (`isearch_ctrlS_*`, в т.ч. при фокусе в
  поле панели), версия (`ctrlS_opensTheFindPanel_*`), `*Occur*`
  (`occurCtrlS_*`, следующий матч во время ввода), outline, clocktable
  (`ctrlS_opensTheFindPanel_ctrlGCloses`), поиск (`ctrlS_focusesTheQueryField`).
  **Выполнено.**
- AC-3: повестка — `C-g` возвращает курсор на стартовую строку.
  **Выполнено** (`isearch_ctrlS_…_andCtrlG_restoresTheCursor`).
- AC-4: `:app:testDebugUnitTest` зелёный; затронутые instrumented:
  `AgendaScreenTest` 88, `AgendaCursorFocusTest` 19, `AgendaFocusRestorationTest` 6,
  `VersionViewScreenTest` 10, occur 36, outline 80, search 10, clocktable 15
  — зелёные; dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*AgendaRowSearch*" --tests "*MxCommands*"
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>
```

## Dogfood (R-DEPLOY)

1. Повестка → `Ctrl+s` → под списком панель поиска, счётчик `0/0`.
2. Набрать слово из заголовка → курсор на первой подходящей строке, счётчик
   `1/N`; `Ctrl+s`/`Ctrl+r` листают матчы (с заворотом).
3. `Ctrl+g` → панель закрыта, курсор вернулся на строку, где был.
4. M-x → `isearch-forward` → та же панель.
5. Просмотр версии → `Ctrl+s` → набрать слово → снимок прокрутился к матчу,
   матч подсвечен; `Ctrl+g` закрывает, текст не изменился.
6. Outline/`*Occur*`/`*Clocktable*`: `Ctrl+s` открывает «Найти», ещё `Ctrl+s`
   при вводе — следующий матч, `Ctrl+g` закрывает.
7. Результаты поиска: `Ctrl+s` ставит курсор в поле запроса.

## Запреты (соблюдены)

- Панель «Найти» outline по существу не менялась (проверено входом по клавише).
- Regex в повестке не добавлен.

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-058 (решения владельца в P-003) |
| 2026-12-07 | Круг 1: `AgendaRowSearch`, панель isearch повестки, мини-панель версии, `isearch-forward` в M-x повестки, hoisted-флаг в AppRoot; JVM + instrumented 7. Попутно: после T-316 `C-s`/`C-g` доходят при фокусе в поле панели. Круги: 1 (правки тестов: hoisted-состояние в harness, ключ строки повестки, фикстура отчёта). Модель: primary (GLM-5.4). |
| 2026-12-07 | Круг 2 — независимое ревью ([отчёт](../reviews/M79-M80-keys-isearch-review.md)): D-2 (outline: `C-s`/`C-r` при открытой панели не листали матчи), D-3 (поиск: `C-v` в поле запроса глотал вставку — регрессия T-316), D-4/D-5 (панель isearch повестки не владела клавиатурой), D-7 (журнал), D-11 (стартовый цикл клавиатуры перебивал фокус поля), D-13 (переход isearch не снимал mark), D-14 (после `C-s` запрос пропадал) — исправлены. Круги: 2, `дефект`. |
| 2026-12-07 | Закрыто с M79: dogfood владельца «ок»; архив — [M79](../history/milestones/M79.md). |
