# T-280: toggle-truncate-lines — рендер, видимость курсора, E2E

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-280
- **Статус:** `done` (2026-12-02)
- **Milestone:** M65
- **Связь со спецификацией:** [S-048](../specs/S-048-toggle-truncate-lines.md)
  (FR-2, FR-2a, FR-2b, FR-2c, FR-4, FR-4a, FR-7; AC-2…AC-7)
- **Обоснование выбора движка:** `Rust/нативно` — UI-слой редактора, без
  Org-семантики; Emacs-sidecar не требуется (ADR-0005).

## Контекст

T-279 даёт настройку `truncate_lines`, команду M-x и проводку до экрана.
Задача 2/2: реальный режим отображения (перенос ↔ обрезка с горизонтальным
скроллом), авто-доскролл курсора по горизонтали, тесты и E2E.

## Описание работы

1. `EditorScreen.kt` (`EditorContent`): prop `truncateLinesEnabled`;
   `BasicTextField(softWrap = !truncateLinesEnabled)`; условный
   `Modifier.horizontalScroll(hScrollState)` после `verticalScroll` (порядок:
   вертикальный снаружи, горизонтальный внутри — прецедент
   `ClocktableScreen`), `val hScrollState = rememberScrollState()`.
2. FR-4: `LaunchedEffect(fieldValue.selection, layout, truncateLinesEnabled,
   hScrollState.maxValue, fieldValue.text)` — горизонтальный доскролл по
   `TextLayoutResult` (`getHorizontalPosition`, кламп offset); цель — ячейка
   курсора видна с небольшим отступом; `scrollTo` (не анимация на каждом
   кадре). При OFF механика неактивна.
3. Проверить/сохранить существующие слои: курсор-блок (`drawWithContent`),
   faces/find/replace (`visualTransformation`), тап по timestamp
   (`pointerInput` внутри скролла — координаты контента), FAB вне поля.
4. Instrumented (`EditorScreenTest`):
   - `truncateLines_on_longLine_hasHorizontalScrollNoWrap` — ON:
     `SemanticsProperties.HorizontalScrollAxisRange` задан, `maxValue() > 0`;
     текст с длинной строкой; OFF: ось отсутствует (wrap 1:1);
   - `truncateLines_cursorAtEnd_scrollsHorizontally` — ON, whole-file
     (курсор в конце длинной строки): `value() > 0` после `waitForIdle`;
   - `truncateLines_off_keepsWrap` — OFF: оси нет, ширина снимка как до
     спеки;
   - `truncateLines_cnCp_stepLogicalLines` — ON, `C-n`/`C-p` шагают по
     строкам документа, goal-column пара работает (регресс T-273);
   - `mxToggleTruncateLines_dispatches` — палитра: запрос «truncate», тап
     строки → колбэк вызван (EditorRoute).
5. Maestro: новый флоу `.maestro/108_truncate_lines.yaml` + фикстура
   `.maestro/fixtures/truncate.org` (строка > 200 символов с маркером в
   конце): редактор → M-x → toggle-truncate-lines → скриншот → повтор →
   скриншот. Одноразовый точечный прогон автором `--only 00,108` (R-TRACE:
   состояние после каждого шага — в комментариях флоу).
6. Visual sanity (docs/15 § «Режимы разработки» п.2): light+dark, ON/OFF,
   курсор-блок, открытая IME, длинная строка; `uiautomator dump` (FAB не под
   статус-баром).
7. Деплой (R-DEPLOY) + реестр.

## Acceptance criteria

- **AC-1** (S-048 AC-2). ON: длинная строка не переносится, горизонтальный
  скролл (semantics axis, `maxValue>0`); OFF: перенос 1:1, оси нет.
- **AC-2** (S-048 AC-4). Курсор виден по горизонтали после ввода/перемещений/
  прыжков: `value()>0` для курсора в конце длинной строки; прыжок поиска в
  дальнюю часть строки — виден (instrumented).
- **AC-3** (S-048 AC-5). Текст/undo/dirty не меняются при переключении;
  курсор-блок и подсветки в обоих режимах (instrumented + visual).
- **AC-4** (S-048 AC-6). `C-n`/`C-p` при ON = логические строки, goal column
  без регрессий (instrumented).
- **AC-5** (S-048 AC-7). M-x dispatch + журнал (`ui.mx.command`,
  `id=toggle-truncate-lines`) — покрыто instrumented/флоу; unit затронутых
  модулей зелёные; новый Maestro-флоу прогнан точечно (`--only 00,108`);
  visual sanity light+dark.
- **AC-6** (S-048 AC-3). Настройка переживает перезапуск процесса
  (DataStore-тест T-279 + dogfood).

## Проверки

- `./gradlew :app:testDebugUnitTest` (затронутые unit-модули).
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest`
  (эмулятор).
- `./.maestro/run.sh --only 00,108` (один точечный прогон нового флоу;
  включить 00 — R-RERUN).
- Visual sanity: установка APK на эмулятор, скриншоты light+dark,
  `uiautomator dump`.
- Деплой после коммита (чистое дерево): `:app:assembleDebug` → cp → shasum
  → `docs/history/deployments.md`.

## Запреты

- Не менять `FolderSettings`/реестр/DataStore (сделано в T-279), кроме
  исправлений по ревью.
- Не менять outline/agenda/occur/clocktable — только `EditorScreen` редактора.
- Не менять `:core:editor` (EmacsMotion/EditorBuffer) и схему Room.
- Не добавлять зависимости.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано (S-048 accepted 2026-12-02 «apply») |
| 2026-12-02 | Выполнено: `horizontalScroll` при `truncateLinesEnabled` (поле меряется без ограничения ширины — без переноса), FR-4 авто-доскролл по `TextLayoutResult.getHorizontalPosition` (отступ 24dp, кламп); попутный фикс T-269: слой курсора-блока не индексирует устаревший layout (сравнение длин текста — снят краш `offset out of bounds` в C-n-тесте). Проверки: EditorScreenTest 65/0 на `emulator-5554`; Maestro `--only 00,108` 2/2 PASS; visual sanity light+dark ON/OFF + IME + force-stop персистентность; `uiautomator dump` — FAB ниже статус-бара. Деплой — в этом же цикле. |

> Круги: 1; модель основной сессии (deepseek-flash).
