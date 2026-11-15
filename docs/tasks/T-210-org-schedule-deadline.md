# T-210: org-schedule/org-deadline — planning-repo, VM, DatePicker, команды в M-x

- **ID:** T-210
- **Статус:** `done` (2026-11-16; реализация — subagent, прогон instrumented/Maestro — T-211)
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (FR-P2…P4, FR-M3 состав 16; TC-4, TC-7)

## Контекст

T-208 дал `PlanningEdit.set/remove(buffer, headlineStartLine, type, date)`
(:core:editor, `PlanningDate.Type.SCHEDULED/DEADLINE`); T-209 — M-x
инфраструктуру: реестр `MxCommands.ALL` (14 команд), диспетчер в
OutlineScreen (HEADING-цель: фокус narrowing иначе pending «тапни строку»),
VM `pendingCommandId`. Задача — добавить planning-команды: репозиторий
(паттерн `MirrorTodoCycleRepository` из feature/todo), VM, DatePickerDialog
(паттерн EditorScreen S-024 FR-D, ~строка 1147: `rememberDatePickerState`/
`DatePickerDialog`), две записи в реестр и диспетчер.

Перед кодом прочитай: feature/todo/MirrorTodoCycleRepository.kt (settings→
mirror→freshness→parse→движок→save→outcome), OutlineViewModel.cycleTodoKeyword,
OutlineScreen.kt (диспетчер команд T-209, баннеры ошибок, headline.planning —
модель Headline содержит planning scheduled/deadline строки), EditorScreen.kt
(DatePickerDialog-паттерн), AppContainer.kt (wiring todoCycleRepository).

## Описание работы

1. **`feature/planning/` (новый пакет):**
   `PlanningRepository.kt` — `PlanningFailure` (NOT_FOUND, FILE_MISSING,
   MIRROR_STALE, CONFLICT, SAVE_ERROR, LOAD_FAILED), `PlanningOutcome`
   (Saved(date: LocalDate?)/Failed), интерфейс
   `PlanningRepository { suspend fun setPlanning(relativePath: String, headlineStartLine: Int, type: PlanningDate.Type, date: LocalDate?): PlanningOutcome }`
   (`date == null` — удалить).
   `MirrorPlanningRepository.kt` — копия паттерна MirrorTodoCycleRepository:
   rootId → bytes → freshness (MIRROR_STALE) → parse (LOAD_FAILED) →
   findHeadline (NOT_FOUND) → `PlanningEdit.set/remove` (HeadlineMissing →
   NOT_FOUND) → ОДИН `saveRepository.save` → маппинг SaveOutcome
   (CONFLICT/FILE_MISSING/SAVE_ERROR). Конструктор принимает
   `EditorSaveRepository` (тестируемость, как в T-204).
2. **AppContainer:** `planningRepository by lazy { MirrorPlanningRepository(
   settingsRepository, mirrorStore, safSavePipeline, ...) }` + параметр
   `OutlineViewModel.factory(planningRepository: PlanningRepository? = null)`
   + проброс в OutlineRoute (AppRoot).
3. **OutlineViewModel:** `planningFailure: StateFlow<PlanningFailure?>`;
   `setPlanning(headline: Headline, type: PlanningDate.Type, date: LocalDate?)`
   — паттерн cycleTodoKeyword (сброс failure, ioDispatcher, catch→SAVE_ERROR,
   Saved → событие `ui.outline.planning` (type, line, date|removed) + `load()`,
   Failed → planningFailure).
4. **OutlineScreen:**
   - Состояние `planningTarget: Pair<Headline, PlanningDate.Type>?`
     (rememberSaveable — только флаг/линия, headline переразрешать по
     startLine из rows после поворота; проще: remember + при null-rows сброс).
   - Диспетчер M-x: команды `org-schedule`/`org-deadline` (HEADING) — цель
     по FR-T (фокус/pending-тап), затем `planningTarget = headline to type`.
   - `DatePickerDialog` при planningTarget != null: начальная дата —
     существующая planning-дата заголовка этого типа (парс из
     `headline.planning.scheduled/deadline` через существующий
     `AgendaDateParser`/`PlanningDate` — что уже доступно в :app) или сегодня;
     кнопки: OK (→ `viewModel.setPlanning(headline, type, date)`), Отмена
     (pending/диалог закрыть, журнала нет), «Убрать дату»
     (`outline-planning-remove`) — видна только если дата типа уже есть
     (→ setPlanning(date = null)). Заголовки: `outline_schedule_title`
     «Запланировать (SCHEDULED)», `outline_deadline_title` «Срок (DEADLINE)».
   - Баннер ошибок `outline-planning-error` (рядом с todo-error): тексты —
     reuse `clock_error_missing/stale/conflict/save/load` + новая
     `planning_error_not_found` «Заголовок не найден — файл изменился?».
5. **Реестр:** `MxCommands.ALL` += `org-schedule` (алиасы «запланировать,
   расписание»), `org-deadline` («срок,дедлайн») — HEADING, в начале списка
   (строчные); описания `mx_desc_org_schedule` «Запланировать выполнение
   (SCHEDULED)», `mx_desc_org_deadline` «Установить срок (DEADLINE)».
   Итог — 16 команд (AC S-038).
6. **Тесты:** JVM: `MirrorPlanningRepositoryTest` (≥3: успех set, MIRROR_STALE,
   NOT_FOUND — паттерн MirrorTodoCycleRepositoryTest), OutlineViewModelTest
   (+3: Saved→load+failure=null+журнал, Failed→planningFailure, исключение→
   SAVE_ERROR), `MxCommandsTest` — обновить состав (16) и «sched»→org-schedule
   первым. Instrumented (только компиляция): пункт `outline-mx-item-org-schedule`
   виден в sheet; выбор без фокуса → баннер pending → тап строки →
   DatePicker-состояние открылось (assert диалог-тег, если добавишь
   `outline-planning-dialog`). Maestro `.maestro/39b_mx_schedule.yaml`
   (новый, TC-7): demo.org → M-x → «sched» → org-schedule → баннер → тап
   «Задача два» → DatePicker (assertVisible по тексту заголовка/кнопке OK) →
   OK → строка содержит «SCHEDULED: <» (assertVisible regex). НЕ запускать.
7. **CHANGELOG** + статус/история файла задачи.

## Acceptance criteria

- AC-1: TC-4 зелёный; set/remove — один save, reload, баннер ошибок.
- AC-2: палитра — 16 команд; «sched»/«распис» → org-schedule; «срок» → org-deadline.
- AC-3: DatePicker: замена существующей даты, «Убрать дату» при наличии, отмена без журнала.
- AC-4: planning-строка после set корректна (проверяется E2E 39b и тестами PlanningEdit из T-208).
- AC-5: `:app:testDebugUnitTest`, `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` зелёные.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(outline): org-schedule/org-deadline через M-x (S-038, T-210)`.

## Необходимые тесты

- JVM: repo ≥3, VM +3, registry обновление; instrumented ≥2 (компиляция);
  Maestro 39b (прогон T-211).

## Риски

- Парсинг существующей даты заголовка для инициализации DatePicker —
  использовать существующие парсеры (AgendaDateParser/PlanningDate),
  не писать новый.
- DatePickerDialog в Compose — Material3 API; паттерн EditorScreen рабочий,
  копировать его, не изобретать.
- headline.planning — проверить фактическую модель Headline (может хранить
  сырые строки) — парсить защищённо (null → сегодня).

## Зависимости

- От: T-208, T-209; на: T-211.

## Оценка сложности

M

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/planning/{PlanningRepository.kt, MirrorPlanningRepository.kt}` (новые)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineViewModel.kt, OutlineScreen.kt}`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (проброс planningRepository)
- `app/src/main/res/values/strings.xml`
- `app/src/test/.../{MirrorPlanningRepositoryTest.kt (новый), OutlineViewModelTest.kt, MxCommandsTest.kt}`
- `app/src/androidTest/.../OutlineScreenTest.kt`
- `.maestro/39b_mx_schedule.yaml` (новый)
- `CHANGELOG.md`

## Запреты

- Не трогать :core:* (PlanningEdit готов), не менять поведение других команд
  M-x и панель «Найти».
- Не запускать эмулятор/instrumented/Maestro/assembleDebug; НЕ коммитить;
  демоны остановить после проверок.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-16 | Реализовано (subagent): `feature/planning` (`PlanningRepository`/`MirrorPlanningRepository`/`PlanningFailure`/`PlanningOutcome`), VM `planningFailure`/`setPlanning`, DatePicker в outline (`outline-planning-dialog`, «Убрать дату», заголовки, баннер `outline-planning-error`), реестр 16 команд, wiring `AppContainer`/`AppRoot`; тесты `MirrorPlanningRepositoryTest` 6, VM +4, `MxCommandsTest` 10 (16 команд), instrumented +2 (компиляция), Maestro `39b_mx_schedule.yaml` (не запускался); проверки `:app:testDebugUnitTest` (525), `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` — зелёные |
