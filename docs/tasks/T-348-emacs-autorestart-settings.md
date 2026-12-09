# T-348: Автоперезапуск движка и статус в настройках

- **ID:** T-348
- **Статус:** `done` (реализация и проверки задачи — 2026-12-09; гейт пакета,
  деплой и dogfood — [T-349](T-349-emacs-always-on-gate.md))
- **Milestone / связь:** M82 / [S-063](../specs/S-063-emacs-always-on.md) FR-3, FR-4 (остаток),
  FR-5; [P-008](../proposals/P-008-emacs-always-on.md) §3 п.3, 4; OQ-049
- **Движок (R-ENGINE):** `не применимо`

## Цель

После смерти процесса движка следующий вызов движковой функции восстанавливает
движок без участия пользователя. Экран настроек показывает фактическое
состояние движка (в том числе после автоперезапуска), состояние «движок не
включён» исчезает со всех поверхностей.

## Контракт

(ред. 2026-12-09 — по [ревью спеки](../reviews/S-063-spec-review.md);
формулировки FR-3 — в S-063.)

1. **Заместитель в держателе.** `EmacsEngineProvider.engine` публикует один
   экземпляр на всё время жизни приложения; он передаёт вызовы текущему
   движку. Его `availability` отражает состояние текущего движка.
2. **Проверка готовности (FR-3.1).** В `EmacsEngine` — `suspend fun
   awaitAvailability(): EngineAvailability` с реализацией по умолчанию
   «вернуть `availability.value` без ожидания». Заместитель переопределяет его
   по таблице состояний S-063 FR-3.1. Семь мест проверки
   `availability.first() != AVAILABLE` переходят на него: `EmacsAgenda.kt`,
   `EmacsClocktable.kt`, `EmacsCapture.kt`, `EmacsExport.kt`, `EmacsRefile.kt`,
   `MirrorToEngineSync.kt` (все в `core/emacs/src/main/.../emacs/`),
   `OutlineViewModel.kt` (около строки 808). В шести из них, где у
   потребителя есть `withTimeoutOrNull`, проверка переносится внутрь этого
   блока: ожидание готовности и вызов делят один бюджет (FR-3.4).
3. **Сигнал смерти и повтор (FR-3.2).** Отказ с кодом `EmacsErrorCode.CRASHED`:
   действие таблицы FR-3.1 → один повтор на восстановленном движке → иначе
   исходный отказ. Не повторяются `exportRun` (отказ возвращается, перезапуск
   запрашивается без ожидания), `shutdown`, `cancel`. `TIMEOUT`/`PARSE` не
   вызывают ни повтора, ни перезапуска.
4. **Запуски в области приложения (FR-3.3, FR-3.4).** Держатель получает
   область приложения, функцию первой конфигурации (распаковка дерева) и два
   колбэка, выполняемые на запущенном движке напрямую (контекст корутины с
   меткой держателя — вызовы внутри них заместитель пропускает без
   восстановления): этап (а) — `hello`, его ждут вызывающие; этап (б) — теги
   и сверка зеркала, выполняется в фоне и никем не ожидается. Первый запуск
   держатель начинает сам в момент создания и считает его идущим до готовности
   конфигурации: обращения в этом окне ждут его, а не начинают холостой
   перезапуск. В `AppContainer` — части `activateEmacsEngine`. Ожидающий
   отменяется своим таймаутом, восстановление — нет.
   `availability` заместителя (FR-4): «запускается» — пока идёт этап (а);
   «доступен» — этап (а) последнего запуска прошёл и движок не отказывал
   с тех пор; иначе «недоступен».
5. **Лимит (FR-3.5).** Автоперезапуск начинается не чаще раза в 5 с от начала
   предыдущего; идущий перезапуск не начинается повторно — одновременные
   вызовы ждут этапа (а). Ручной перезапуск не ограничен и начинает отсчёт
   заново.
6. **Удаляются** `EmacsEngineProvider.close()` и
   `AppContainer.closeEmacsEngine()` (остановки движка нет, вызовов в
   продукте не было).
7. **Потребители (FR-5).** Проверки `is NoopEmacsEngine` перед вызовом в
   `AgendaViewModel`, `ClocktableSession`, `EmacsExportViewModel`,
   `CaptureScreen`, `RefileScreen` заменяются на вызов: отказ после
   восстановления → существующее состояние «недоступен».
   `AgendaQueryProblem.ENGINE_REQUIRED`, `ClocktableProblem.ENGINE_REQUIRED`,
   строки `agenda_query_engine_required`, `clocktable_engine_required`
   удаляются; тексты `capture_emacs_unavailable`, `refile_emacs_unavailable`,
   `export_emacs_unavailable` больше не предлагают включить движок.
8. **Статус настроек (FR-4).** `SettingsViewModel` следит за `availability`
   движка: «запускается» → «доступен» (версия по `hello` при переходе в
   «доступен») или «недоступен»; ручной «Перезапустить» вызывает перезапуск
   движка.

## Файлы

- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsEngineFactory.kt`
  (`EmacsEngineProvider`), `EmacsEngine.kt`;
- `EmacsAgenda.kt`, `EmacsClocktable.kt`, `EmacsCapture.kt`, `EmacsExport.kt`,
  `EmacsRefile.kt`, `MirrorToEngineSync.kt` (проверка готовности);
- `app/src/main/java/com/example/andromacs/app/AndromacsApplication.kt`
  (область приложения для держателя), `app/AppContainer.kt`;
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaViewModel.kt`,
  `AgendaScreen.kt`, `AgendaFilterPanel.kt`;
- `app/src/main/java/com/example/andromacs/feature/clocktable/ClocktableSession.kt`,
  `ClocktableUi.kt`;
- `app/src/main/java/com/example/andromacs/feature/export/EmacsExportViewModel.kt`;
- `app/src/main/java/com/example/andromacs/feature/capture/CaptureScreen.kt`,
  `feature/refile/RefileScreen.kt`, `feature/outline/OutlineViewModel.kt`;
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`;
- `app/src/main/res/values/strings.xml`;
- тесты: `core/emacs/src/test/.../EmacsEngineFactoryTest.kt` (TC-2, TC-3,
  TC-4, TC-9…TC-11, TC-13, TC-15), `app/src/test/.../SettingsViewModelTest.kt`
  (TC-6), `AgendaViewModelTest.kt`, `ClocktableSessionTest.kt`, тест сверки
  зеркала (TC-12).

Запрещено: wire-протокол, `EmacsEngineClient` (повтор и коды — как есть),
save-pipeline, Rust-ядро, новые элементы диагностики.

## AC

- AC-1 (S-063 AC-3, TC-2): тест держателя с фейком, умирающим посреди вызова, —
  тот же вызов повторяется на новом экземпляре и возвращает успех, создан
  ровно один новый экземпляр. Красный на коде до задачи (мутационный контроль).
- AC-2 (TC-3, TC-13): отказ `TIMEOUT` не вызывает ни повтора, ни перезапуска;
  `exportRun` с отказом `CRASHED` не повторяется.
- AC-3 (TC-4, TC-10): второй автоперезапуск в пределах 5 с не начинается;
  ручной перезапуск начинается всегда; два одновременных вызова — один
  перезапуск, оба успешны.
- AC-4 (TC-9, TC-11, TC-15…TC-18): проверка готовности восстанавливает
  недоступный движок, ждёт идущий запуск (включая запуск при старте
  приложения) и не ждёт дольше таймаута потребителя; колбэки этапов вызваны
  ровно один раз на запуск; отмена ожидающего не отменяет восстановление;
  после неудачного этапа (а) состояние — «недоступен».
- AC-5 (TC-12): смерть внутри сверки зеркала не приводит к взаимной блокировке
  (тест под таймаутом).
- AC-6 (TC-6): статус настроек следует за состоянием движка; «Перезапустить»
  вызывает перезапуск.
- AC-7: поиск по `app/src/main` и `core` не находит `ENGINE_REQUIRED`,
  `engine_required`, проверок `NoopEmacsEngine` перед вызовом в потребителях.
- AC-8: `:core:emacs:test`, `:app:testDebugUnitTest`, `scripts/check.sh` — зелёные.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:emacs:test :app:testDebugUnitTest
./scripts/check.sh
```

Visual sanity экрана настроек и затронутые instrumented-классы — в T-349.

## Запреты

- Не менять таймауты и повторы `EmacsEngineClient`.
- Не добавлять диагностику движка (журнал вызовов ведёт
  `InstrumentedEmacsEngine` как раньше).

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-063 (R-TASK). Круги: 0. |
| 2026-12-09 | Контракт переработан по ревью спеки (B-1, M-1…M-6): восстановление в области приложения, этапы (а)/(б), `exportRun` без повтора, удаление `close()`. Круги: `спека`, 1. |
| 2026-12-09 | Круг 2 ревью спеки ([отчёт](../reviews/S-063-spec-review-round2.md)): проверка готовности — внутри таймаута потребителя (N-1); запуск при старте приложения — как идущий (N-2); правила `availability` (N-4). Круги: `спека`, 2. |
| 2026-12-09 | **Реализовано** (primary, glm-5.4). Держатель публикует одного заместителя на всё время жизни; запуски — в области приложения, этап (а) `hello` ждут вызывающие, этап (б) (теги + сверка зеркала) отсоединён; вызовы рукопожатия идут к сырому движку (метка контекста). Сигнал смерти — `CRASHED` самого вызова (авторитетнее собираемого состояния): повтор один раз на восстановленном; `exportRun` без повтора, но с запросом восстановления; `shutdown`/`cancel` — передача. Лимит 5 с от начала предыдущего автозапуска; идущий запуск присоединяется. Семь проверок готовности переведены на `awaitAvailability()` внутри таймаута потребителя. `ENGINE_REQUIRED` удалён из повестки/clocktable и четырёх экранов; тексты «включите в настройках» убраны. Статус настроек следит за состоянием движка, версия — по каждому подъёму в «доступен». Тесты: новый `EmacsEngineProviderTest` 14/0 (TC-2…TC-4, TC-9…TC-11, TC-13, TC-15…TC-18 + reconfigure/restart), `EmacsMirrorIndexerTest` +TC-12 (3/0), `SettingsViewModelTest` +TC-6, адаптации Clocktable/Export/Agenda. Мутационный контроль TC-12: ожидаемый этап (б) → падение по таймауту (взаимная блокировка), отсоединённый → зелёный. Проверки: `:core:emacs` 160/0, `:app` 1360/0, `check.sh` SUCCESS. Круги: 1 (+1 круг `дефект`: решение о восстановлении опиралось на собираемое состояние и могло опоздать за отказом вызова — исправлено передачей умершего экземпляра). |
| 2026-12-09 | Зависимость: `testImplementation(libs.kotlinx.coroutines.test)` в `:core:emacs` (тот же артефакт, что в `:app`; тестовая область, не крупная зависимость — ADR не нужен). Тесты держателя используют явную область `UnconfinedTestDispatcher`: `backgroundScope` в `runTest` не продвигается `advanceUntilIdle` надёжно (эмпирически). |
