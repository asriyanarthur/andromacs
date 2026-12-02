# T-275: Agenda по умолчанию — «Даты», неделя + просрочка (S-043 FR-13 ред.)

- **ID:** T-275
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «принимаю», M64 закрыт)
- **Milestone / связь:** M64 / [S-043](../specs/S-043-dogfood-batch-2026-11-23.md)
  FR-13 (ред. 2026-12-02); amend S-022/S-023/S-031/S-039
- **Движок:** `Rust/нативно` — презентация нативной модели, Emacs не
  участвует (ADR-0017 §4, R-ENGINE)

## Цель

Запрос владельца (2026-12-02): повестка, которая открывается по умолчанию,
должна быть как org-agenda — только даты: неделя датами + просрочка,
без секций «Просрочено/Сегодня/На этой неделе» и без записей без даты.
Проверено на GNU Emacs 30.2: org-agenda печатает просроченные
`Sched. Nx:`/`-Nd.:` на строке **сегодня**, а не под их прошлыми датами.
Записи без даты остаются в режимах «Неделя»/«Список».

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`
  — дефолт `viewMode = DATES`, KDoc.
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaPresentation.kt`
  — «Даты»: секций нет; недельное окно; просрочка в дне сегодня.
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
  — готовые дата-группы не переупорядочиваются; `AgendaFilterPanel.kt` —
  KDoc.
- `app/src/test/java/com/example/andromacs/feature/agenda/AgendaPresentationTest.kt`,
  `AgendaViewModelTest.kt` — JVM-тесты дефолта и «Дат».
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
  — дефолтный вид, «Даты» без «Без даты», явный WEEK в section-тестах.
- `.maestro/70,75,80,85` — дефолт изменился; 75/80 явно переключаются на
  «Неделю» (им нужны секции), 85 проверяет дефолтные «Даты» первыми.
- `docs/specs/S-043-…`, `docs/OPEN-QUESTIONS.md`, `docs/11-performance.md`
  (долг «Дат»), STATE/BACKLOG/CHANGELOG, реестр деплоев.

## AC

- AC-1: при открытии повестки сразу вид «Даты»: первый дата-заголовок —
  сегодня, просроченные строки — в дне сегодня перед сегодняшними (как
  org-agenda), далее дни недели по возрастанию; секций
  «Просрочено/Сегодня/На этой неделе/Без даты» нет; запись без даты
  не показана.
- AC-2: окно по умолчанию — текущая неделя (today … today+7) + вся
  просрочка в дне сегодня; записи за окном в дефолтную загрузку не
  попадают. Сдвиг недели показывает только её окно.
- AC-3: «Неделя» и «Список» не изменились — там «Без даты» на месте,
  сворачивание секций и «Просрочено свёрнуто» работают.
- AC-4: JVM-тесты `:app:testDebugUnitTest` зелёные; instrumented
  `AgendaScreenTest` зелёный; Maestro `--only 00,70,75,80,85` PASS
  (трассировки R-TRACE обновлены); visual sanity light+dark.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,75,80,85 --keep-emulator
```

Эмулятор переиспользовать (тёплый контур), демоны не останавливать.

## Запреты

- `core/parser` (AgendaSelector/AgendaDays/AgendaGroups) — не менять:
  модель уже содержит неделю + просрочку и дата-группировку.
- Не менять навигацию по неделям, org-query, TODO/тег-фильтры,
  коалесинг refresh, save-pipeline/зеркало.
- «Без даты» из «Недели»/«Списка» не удалять.
- Перф-оптимизации в круге не делать (решение владельца 2026-11-23) —
  только зафиксировать в docs/11.

## Результат (круг 1, DeepSeek V4.1 Flash)

### Что сделано

- **Дефолт — «Даты»** (`AgendaUiState.viewMode = DATES`): повестка при
  открытии показывает неделю датами, а не секции WEEK/LIST.
- **«Даты» = org-agenda week view** (`AgendaPresentation.dateGroups`):
  окно `[today + 7*offset, +7)`; при offset 0 просроченные строки
  подставляются в группу сегодня перед сегодняшними (как Emacs печатает
  `Sched. Nx:`/`-Nd.:` на строке today). При сдвиге недели — только её
  даты, без подмешивания просрочки. Внутри дня порядок времени —
  `AgendaTimeOrder`; экран больше не переупорядочивает готовые группы.
- **«Без даты» в «Датах» убрана**: записи без даты остаются в
  «Неделе»/«Списке» (и там секция сворачивается как раньше).
- **Сверка с Emacs:** GNU Emacs 30.2 (`org-agenda-list`) на тестовом
  файле: overdue `SCHEDULED 2019` и `DEADLINE 2020` напечатаны под
  датой сегодня с `Sched. 2741x:` / `2527 d. ago:`, затем задачи today и
  дни недели — эта раскладка и воспроизведена.

### Тесты

- JVM `:app:testDebugUnitTest`: **1019 tests, 0 failures, 0 errors**
  (+2 новых presentation-теста: сдвиг окна вперёд/назад; обновлены
  дефолтный режим VM и «Даты» без «Без даты»).
- Instrumented `AgendaScreenTest` (connected, emulator-5554):
  **59/59, 0 failed** (дефолт = «Даты», overdue в дне сегодня; section-тесты
  явно переводят состояние в WEEK, «Без даты» в «Датах» отсутствует).
- Maestro `--only 00,70,75,80,85 --keep-emulator`: **5/5 PASS**
  (`.maestro/out/20261202-073121`); 75/80 явно переключаются на «Неделю»
  для секций S-023, 85 первым проверяет дефолтные «Даты».
- Visual sanity light+dark: первый заголовок — `Wednesday, 2 December
  2026 W49` (сегодня), далее просрочка с Emacs-суффиксами и строки
  сегодня; секций и «Без даты» нет; скриншоты прочитаны, тёмная тема
  читаема. M-x FAB и нижняя панель не перекрыты.
- `memory_pressure -Q`: free 64% до → 54% после прогонов.

### AC-самопроверка

- **AC-1:** дефолт «Даты» — `AgendaViewModelTest`, `defaultView_isDates_*`,
  флоу 85 (первый заголовок — дата, нет «Просрочено»/«Без даты»);
  просрочка в дне сегодня — `AgendaPresentationTest` (Ancient/LastWeek/
  Today), `datesView_*` + скриншоты.
- **AC-2:** окно недели + просрочка — `dates mode shifted forward/backward`,
  `dates mode shows the week…` (+8 вне окна), VM-тест недели; сдвиг
  показывает только своё окно.
- **AC-3:** «Неделя»/«Список» не менялись — presentation-тесты (WEEK/LIST
  секции), `weekView_showsAllSections…`, `listView_*`, флоу 75/80.
- **AC-4:** JVM 1019/0; connected 59/59; Maestro 5/5; visual sanity
  light+dark.

### Долг производительности

Дефолт попадает в уже зафиксированный долг T-249 («Даты» на large-edit:
~1100 строк, скролл до конца >120 с) — строка в
[docs/11](../11-performance.md) § «Долг производительности» обновлена
(T-275), в круге НЕ оптимизировалось (решение владельца 2026-11-23).

### Не тронуто

`core/parser` (AgendaSelector/AgendaDays/AgendaGroups), навигация по
неделям (VM weekOffset/refresh), org-query, TODO/тег-фильтры, коалесинг
T-247, save-pipeline/зеркало.

### Деплой

APK собран с чистого дерева (коммит `1fd6082`); имя файла, размер и
sha256 — в [реестре деплоев](../history/deployments.md) (R-DEPLOY, п.7б).

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано (primary): S-043 FR-13 ред., запрос владельца |
| 2026-12-02 | Реализовано; JVM 1019/0, AgendaScreenTest 59/0, Maestro 00,70,75,80,85 5/5; visual light+dark; статус done. Круги: 1; DeepSeek V4.1 Flash (primary) |
| 2026-12-02 | M64 закрыт: «принимаю» владельца — архив [M64](../history/milestones/M64.md) |
