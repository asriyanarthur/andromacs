# T-316: Просмотр версии — read-only point/mark

- **ID:** T-316
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08, «подтверждаю»;
  ревью — круг 2 в «Истории», [архив M80](../history/milestones/M80.md))
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-8, FR-1…FR-6; страницы — [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-2/FR-3/FR-4/FR-8 (часть T-311 для версии)
- **Движок:** `нативно`

## Цель

Текст снимка версии получает point/mark и полный Emacs-набор движения;
`C-SPC`/`M-w`/`M-f`/`M-b`/`C-a`/`C-e`/`C-n`/`C-p`/`C-v`/`M-v`/`M-<`/`M->`
работают как в редакторе; `C-y`/`M-y` инертны.

## Найдено при старте

1. **Клавиатурного слоя на просмотре версии не было.** T-310 повесил
   поверхность `VERSION` на список версий — а это не-цель (P-003 §7), и
   `isearch-forward` в той палитре был мёртвой командой. Слой (хост + `Alt+x`)
   перенесён на сам снимок; список версий вернулся к виду без Emacs-клавиш.
2. **Хост не принимал клавиши поверхности.** Расширён параметром
   `surfaceKeys` (клавиши самой поверхности до общего resolve); слушатель
   key-событий перенесён с скрытого поля на корень — preview идёт по пути
   фокуса, поэтому клавиши доходят и когда фокус у поля панели поиска или у
   текста снимка (попутно закрыт пробел T-310: `C-s` «следующий матч» не
   доходил, пока фокус был в поле панели). Скрытое поле переведено на
   state-based API с явной очисткой буфера (паттерн повестки) — иначе
   повторный коммит того же символа терялся.
3. **Страницы на снимке** — `C-v`/`M-v` едут окном, point остаётся, пока
   строка видна (то же решение, что T-311/P-003 §2.1(2)), а не «point на
   страницу», как в редакторе.

## Файлы (факт)

- `feature/versions/VersionCursor.kt` (новый) — `VersionCursor` (point/mark:
  `setMark`/`clearMark`/`moved`/`region`/`regionText`/`afterCopy`,
  `verticalTarget` — движение по визуальным строкам с goal column),
  `VersionViewport` (первая/последняя ЦЕЛИКОМ видимая строка, двоичный поиск;
  `clampLine`);
- `feature/versions/FileVersionsScreen.kt` — `VersionViewScreen`: read-only
  `BasicTextField` с выделением point/mark и курсором-блоком, клавиатурный
  хост (`Alt+x`, палитра версии), `runVersionKey` (движение через
  `EmacsMotion`/визуальные строки, `C-SPC`, `M-w`, инертные `C-y`/`M-y`),
  страницы (`ScrollState.animateScrollPage` + прижатие point),
  «следуй за point», баннеры `version-no-mark`/`version-read-only`;
  `VersionViewRoute` — буферные колбэки палитры; список версий — без хоста;
- `ui/keys/EmacsKeyboardHost.kt` — `surfaceKeys`, слушатель на
  `rootModifier`, state-based IME-поле; `ui/keys/EmacsScreenKey.kt` —
  `ScreenRawKey`; `ui/keys/PageScroll.kt` — `originPx` (доводка до целой
  строки при отступе контента);
- `ui/AppRoot.kt` — буферные команды палитры переданы `VersionViewRoute`;
- `res/values/strings.xml` — `version_read_only` (`Buffer is read-only`);
- тесты: JVM `VersionCursorTest` (14); instrumented
  `VersionViewScreenTest` (новый класс, 9).

## Контракт (как реализовано)

1. `TextFieldValue(readOnly = true)`: выделение поля — тач-выделение, иначе
   регион `[mark, point]`, иначе схлопнутый курсор; точку рисует курсор-блок
   под текстом (пока нет региона/тач-выделения). Тап ставит point и снимает
   mark; текст снимка не редактируется и не сохраняется.
2. Движение — `EmacsMotion.move` на тексте снимка (`C-f/b`, `M-f/b`, `C-a/e`,
   `M-<`/`M->`); `C-n`/`C-p` — по визуальным (экранным) строкам с goal
   column (паритет редактора T-273); за краями текста инертны (read-only не
   добавляет строк). Строка point остаётся в окне.
3. `C-SPC` — mark = point, повторный снимает регион, `C-g` снимает;
   `M-w` — регион (или тач-выделение) → системный буфер, mark снят, point на
   конце копии; без региона — баннер «Mark is not set» (авто-скрытие 3 с).
   Внутренний kill-ring не используется: у T-314 ring живёт в VM редактора,
   общего ring на приложение нет (как в T-315 ч.1) — открытый вопрос
  [OQ-053](../OPEN-QUESTIONS.md).
4. `C-y`/`M-y` — инертны с баннером `Buffer is read-only`, текст и point не
   меняются.
5. `C-v`/`M-v` — окно на `viewport − 2 строки`, верхний край с целой строки;
   point остаётся на строке, пока она видна, иначе прижимается к первой
   (вниз) / последней (вверх) целиком видимой строке (начало строки).
6. `Alt+x` — палитра версии (`MxCommands.forVersion`: isearch + буферные
   команды по колбэкам), журнал `ui.mx.open screen=version`.
7. Журнал `ui.version.key command=<emacs-имя> source=hardware|ime`; текст не
   логируется.

## AC — статус

- AC-1: instrumented — `VersionViewScreenTest`: `C-SPC` + `M-f`×2 + `M-w` →
  «* Headline one» в системном буфере, mark снят, point на конце копии;
  движение (визуальные строки, goal column, края), `C-g`, повторный `C-SPC`;
  выделение поля = регион. **Выполнено** (9/9).
- AC-2: `C-y`/`M-y` не меняют текст, показывают `version-read-only`.
  **Выполнено.**
- AC-3: `:app:testDebugUnitTest` зелёный (1258/0), `VersionCursorTest` 14/14;
  затронутые instrumented: occur 35, outline 79, search 9, clocktable 14,
  `VersionViewScreenTest` 9 — зелёные; visual light/dark — снимки сняты
  (регион, курсор-блок, баннеры читаемы в обеих темах); dogfood — ожидает.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*VersionCursor*"
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.versions.VersionViewScreenTest
```

## Dogfood (R-DEPLOY)

1. Файл → M-x `list-versions` (список версий) → тап по версии: снимок
   моноширинным шрифтом, под первой позицией — курсор-блок.
2. Тап по тексту → точка (блок) встала в место тапа.
3. `Ctrl+Space`, `Alt+f` дважды → выделение растянулось на два слова;
   `Alt+w` → в другом приложении вставляется выделенный фрагмент.
4. `Ctrl+g` → выделение снято; `Ctrl+n`/`Ctrl+p` → точка ходит по строкам,
   снимок следует за ней.
5. `Ctrl+y` → красная строка «Buffer is read-only», текст не изменился.
6. `Ctrl+v`/`Alt+v` → снимок листается страницами, точка остаётся видимой.
7. `Alt+x` → палитра просмотра версии (буферные команды, isearch).

## Запреты (соблюдены)

- Редакторный экран (save/dirty) не переиспользован — только маппинг
  `EmacsKey`/`EmacsMotion`.
- Восстановление версии не менялось (кнопка и диалог прежние).

## История

| Дата | Что |
|---|---|
| 2026-12-06 | Создано по S-059 (решения владельца в P-004) |
| 2026-12-07 | Круг 1: `VersionCursor`/`VersionViewport`, read-only поле с point/mark, хост на снимке (`surfaceKeys`, слушатель на корне, state-based IME-поле), страницы версии, M-x, баннеры; JVM 14 + instrumented 9; visual light/dark. Поверхность `VERSION` перенесена со списка версий (дефект T-310). Круги: 1 (правки тестов: точка-max на пустой последней строке; viewport меняется, пока IME поднимается). Модель: primary (GLM-5.4). |
| 2026-12-07 | Круг 2 — независимое ревью ([отчёт](../reviews/M79-M80-keys-isearch-review.md)): D-8 (blocker) — тап по снимку не поднимал экранную клавиатуру, исправлен; D-1 — `isearch-forward` палитры версии был мёртвой командой, исправлен; D-10 — частично (фокус держателя с аппаратной клавиатурой и после закрытия панели; остальное — [OQ-055](../OPEN-QUESTIONS.md)). Круги: 2, оба `дефект`. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
