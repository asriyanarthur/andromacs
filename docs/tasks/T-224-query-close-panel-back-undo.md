# T-224: Org-запрос закрывает панель + «Назад» снимает фильтр повестки (undo)

- **ID:** T-224
- **Статус:** `done` (2026-11-17, executor-pro qwen4-max-preview; коммит и
  dogfood — за primary/владельцем)
- **Milestone:** M46 (dogfood, быстрый режим)
- **Связь со спецификацией:** S-039 FR-C3 (правка), FR-C7 (новый)
- **Исполнитель:** executor-pro (Compose UI/навигация/состояние)

## Контекст

Точный сценарий владельца (dogfood 2026-11-17): agenda → свайп → правая
панель → org-запрос → «Запуск» → **ожидает закрытия панели и результат**
(панель не закрывается — приходится тапать scrim) → кнопка «Назад»
(навигационная кнопка телефона) → **ожидает отмены последнего фильтра**
(приложение выходит — agenda домашний экран, S-022). «Поиск» в отчёте
T-223 оказался org-запросом панели, а не Screen.Search — там всё корректно.

## Описание работы

1. **Запуск запроса закрывает панель (FR-C3).** В `AgendaScreen.kt`
   wiring панели: `onRunQuery = { onRunQuery(it); onCloseFilterPanel() }`
   (панель-компонент остаётся dumb). TODO-чипы и сброс панель НЕ закрывают.
2. **Проблема запроса — в modeline.** Панель после запуска закрыта, а
   `queryProblem` (ENGINE_REQUIRED/UNAVAILABLE/STALE/FAILED) виден только
   в панели → добавить сегмент проблемы в `AgendaModeline` (error-цвет,
   `bodySmall`, существующие строки `agenda_query_*`; новый testTag
   `agenda-query-problem-line`, НЕ дублировать `agenda-query-message`).
3. **«Назад» = undo фильтра повестки (FR-C7).** Паттерн `ScreenBackGuard`
   (S-026, как editor/outline):
   - `AppRoot`: `val agendaGuard = remember { ScreenBackGuard() }`;
     `BackSignals` + поле `agendaFilterUndoActive: Boolean = false`;
     `BackRouting.route`: ветка `is Screen.Agenda -> if
     (signals.agendaFilterUndoActive) HandledByScreen` (после
     panel/drawer, до pop/exit); `onHandledByScreen`: `Screen.Agenda ->
     agendaGuard.requestBack()`; сигнал = `agendaGuard.active`.
   - `AgendaRoute`: `LaunchedEffect(state.queryActive, state.filter.isActive)`
     → `agendaGuard.active = queryActive || filter.isActive`;
     `requestBack = { if (state.queryActive) viewModel.clearQuery() else
     viewModel.clearFilters() }` (сначала запрос, затем фильтр).
     Guard передаётся в AgendaRoute параметром (дефолт — новый
     ScreenBackGuard для прямых вызовов/тестов).
   - Приоритет: правая панель → левый drawer → undo повестки → контекст
     экрана → pop → выход.
4. **Тесты.**
   - `BackRoutingTest`: +матрица agenda undo (сигнал active + top Agenda →
     HandledByScreen; панель/drawer приоритетнее; не-active → ExitApp на
     корне).
   - `AgendaScreenTest`: запуск запроса вызывает onCloseFilterPanel
     (обновить прежний тест «запрос не закрывает панель» — поведение
     изменено решением владельца); TODO-тоггл НЕ закрывает; modeline
     показывает проблему запроса.
   - JVM: при правке NavTransitions/BackRouting — существующие матрицы
     зелёные.
5. **Sanity на эмуляторе** (APK установить): TODO-чип в панели → закрыть
   панель → «Назад» (keyevent 4) → фильтр снят (счётчик в modeline исчез,
   приложение живо) → ещё «Назад» → выход (штатно). Org-запрос: запуск →
   панель закрылась, результат виден → «Назад» → запрос снят (modeline
   чистая) → «Назад» → выход. Если движок Emacs на эмуляторе недоступен —
   проверить путь ENGINE_REQUIRED: запуск → панель закрылась, проблема
   видна в modeline. Скриншоты light/dark прочитать.

## Acceptance criteria

- AC-1: «Запуск» org-запроса закрывает панель; результат/проблема видны
  (modeline); TODO-фильтры панель не закрывают.
- AC-2: «Назад» на повестке: активный запрос → снимает запрос; активный
  фильтр → снимает фильтр; чистая повестка → выход. Панель/drawer
  приоритетнее undo.
- AC-3: unit зелёные (BackRoutingTest матрица); connected AgendaScreenTest
  зелёный.
- AC-4: Room/Rust/зависимости не тронуты; testTags сохранены (кроме нового
  agenda-query-problem-line).

## Результат (самопроверка по AC, 2026-11-17)

- **AC-1 ✓.** Wiring `AgendaScreen` → панель: `onRunQuery = { onRunQuery(it);
  onCloseFilterPanel() }` (панель-компонент dumb). Сегмент проблемы в
  `AgendaModeline` (error-цвет, строки `agenda_query_*`, testTag
  `agenda-query-problem-line`). Instrumented: `filterPanel_queryRun_closesPanel`,
  `filterPanel_todoToggleAndClears_doNotClosePanel`,
  `modeline_showsQueryProblem_whenPanelClosed` (все 4 проблемы). Sanity:
  запуск → панель закрылась; с движком — «Agenda: Emacs / Запрос: …»;
  без движка — «Emacs-движок недоступен…» в modeline (скрин dark прочитан).
- **AC-2 ✓.** `BackSignals.agendaFilterUndoActive` + ветка `Screen.Agenda` в
  `BackRouting.route` (после panel/drawer); `AppRoot.agendaGuard` →
  `AgendaRoute(backGuard)`; `LaunchedEffect(queryActive, filter.isActive)` →
  active/requestBack (запрос → фильтр). Sanity-цепочки на эмуляторе:
  (A) TODO-фильтр → закрыть панель → keyevent 4 → `filters:` исчез, повестка
  жива → keyevent 4 → лаунчер; (B) org-запуск (движок включён) → панель
  закрылась, запрос активен → keyevent 4 → «Запрос:» исчез, повестка жива →
  keyevent 4 → лаунчер. Приоритет панель/drawer — JVM-матрица
  (`filterPanelOpen_beatsAgendaUndo`, `drawerOpen_beatsAgendaUndo`).
- **AC-3 ✓.** `:app:testDebugUnitTest` **537/0** (BackRoutingTest 25→32,
  +7 undo-матрица); connected `AgendaScreenTest` **46/46** (круг 1: 1
  падение `queryProblem_isExplained` — текст проблемы теперь и в modeline,
  ассерт скоуплен тегом панели; круг 2 зелёный). Прежние свайп/тап-тесты целы.
- **AC-4 ✓.** Diff только 7 файлов контракта (+task/CHANGELOG);
  `AgendaViewModel`/Room/Rust/зависимости не тронуты; существующие testTags
  не менялись (новый — только `agenda-query-problem-line`).
- Поведение при неактивном запросе с проблемой (ENGINE_REQUIRED/UNAVAILABLE:
  `queryActive=false`) — «Назад» выходит, как задано контрактом
  (`active = queryActive || filter.isActive`); проблема остаётся видимой в
  modeline до следующего запуска/обновления.
- Эмулятор возвращён в исходное состояние: light, движок выключен, папка
  org-e2e выбрана заново (testing-flaky п.14), повестка чистая, приложение
  живо; демоны/эмулятор не гасились. RAM free 61%.

## Definition of done

- AC выполнены; STATE/BACKLOG/этот файл обновлены (primary коммитит).
- Круги и модель в истории.

## Необходимые тесты

- JVM BackRoutingTest (+undo), :app:testDebugUnitTest.
- Instrumented AgendaScreenTest (закрытие панели по запросу, modeline
  проблемы, прежние свайп/тап-тесты целы).

## Риски

- Guard-состояние рассинхронизировано со state → LaunchedEffect по ключам
  queryActive/filter.isActive (митигация в п.3).
- Запрос с ошибкой движка + закрытая панель = нет feedback → modeline
  проблемы (п.2).

## Зависимости

- От: T-219/T-222/T-223. На: dogfood владельца.

## Оценка сложности

M (быстрый режим)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/java/com/example/andromacs/ui/navigation/BackRouting.kt`
- `app/src/test/java/com/example/andromacs/ui/navigation/BackRoutingTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `.maestro/85_agenda_time_panel.yaml` — комментарий «запуск запроса —
  нет» устарел (FR-C3): поправить комментарий, ассерты не менять.

## Проверки

- `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:testDebugUnitTest :app:assembleDebug`
- adb install -r; connected AgendaScreenTest (правило 8; после —
  переустановить APK, SAF-папку выбрать заново — testing-flaky п.14).
- Sanity п.5.
- НЕ запускать: Maestro, полный connected, check.sh, lint, check-90.

## Запреты

- Не коммитить; Room/Rust не трогать; зависимости не добавлять;
  существующие testTags не менять; эмулятор/демоны не гасить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-17 | Создано (точный сценарий владельца: org-запрос панели + undo «Назад») |
| 2026-11-17 | Реализовано. Круги: 1; executor-pro qwen4-max-preview. Wiring закрытия панели по запуску + error-сегмент проблемы в modeline + agendaGuard/BackSignals.agendaFilterUndoActive (паттерн ScreenBackGuard). Тесты: BackRoutingTest +7 (32), AgendaScreenTest 46/46 (обновлён «не закрывает» → TODO/сброс не закрывают + запуск закрывает + modeline проблемы + undo-цепочка AgendaRoute; `queryProblem_isExplained` скоуплен тегом — текст теперь и в modeline). Комментарий флоу 85 поправлен (ассерты целы). Unit 537/0, assembleDebug ✓, sanity-цепочки A/B + ENGINE_UNAVAILABLE ✓, скриншоты light/dark/dark-problem прочитаны. Connected стёр SAF-папку — org-e2e восстановлена через пикер (testing-flaky п.14); движок для цепочки B включался и возвращён в «выключен». |
