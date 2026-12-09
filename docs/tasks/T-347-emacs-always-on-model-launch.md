# T-347: Emacs всегда включён — модель, запуск, экран настроек

- **ID:** T-347
- **Статус:** `done` (реализация и проверки задачи — 2026-12-09; гейт пакета,
  деплой и dogfood — [T-349](T-349-emacs-always-on-gate.md))
- **Milestone / связь:** M82 / [S-063](../specs/S-063-emacs-always-on.md) FR-1, FR-2, FR-6 и
  часть FR-4 (удаление тумблера, команды, «Сохранить», «Остановить»);
  [P-008](../proposals/P-008-emacs-always-on.md) §3 п.1, 2, 5; [ADR-0024](../adr/0024-emacs-mandatory-and-always-on.md)
- **Движок (R-ENGINE):** `не применимо`

## Цель

Настройка выключения движка исчезает из модели, хранилища и фабрики; движок
запускается всегда со встроенным бинарником; сверка зеркала не зависит от
флага. Экран настроек теряет то, что перестало существовать (тумблер, поле
внешней команды, «Сохранить», «Остановить»), — иначе сборка не собирается.
Статус, следящий за состоянием движка, и автоперезапуск — T-348.

## Файлы

Основной код:

- `app/src/main/java/com/example/andromacs/core/settings/FolderSettings.kt`,
  `FolderSettingsRepository.kt`, `DataStoreFolderSettingsRepository.kt` —
  удалить `emacsEngineEnabled`, `emacsEngineCommand`, `writeEmacsEngine*`,
  ключи `EMACS_ENGINE_ENABLED`/`EMACS_ENGINE_COMMAND`;
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsEngineFactory.kt` —
  `EmacsEngineConfig` без `enabled`/`command`; из `EmacsEngineFactory.create`
  уходят ветки «выключен» и «внешняя команда»; остаётся встроенный движок,
  без него — `NoopEmacsEngine`;
- `core/emacs/src/main/java/com/example/andromacs/core/emacs/EmacsCommandValidation.kt` —
  удалить;
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt` —
  `refreshEmacsEngine` всегда распаковывает дерево и собирает конфигурацию
  встроенного движка;
- `app/src/main/java/com/example/andromacs/core/emacs/EmacsMirrorIndexer.kt` —
  убрать три ранних выхода по флагу;
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`,
  `SettingsScreen.kt` — удалить состояние и обработчики тумблера, команды,
  валидации, сохранения и остановки;
- `app/src/main/res/values/strings.xml` — удалить строки тумблера, команды,
  валидации, «Остановить», пояснение «полностью работает и без движка».

Тесты:

- `core/emacs/src/test/java/com/example/andromacs/core/emacs/EmacsEngineFactoryTest.kt`
  (переписать под встроенный движок), `EmacsCommandValidationTest.kt` — удалить;
- `app/src/test/java/com/example/andromacs/core/settings/DataStoreFolderSettingsRepositoryTest.kt`;
- `app/src/test/java/com/example/andromacs/feature/settings/SettingsViewModelTest.kt`;
- фейковые репозитории настроек без `writeEmacsEngine*`: `MirrorClockRepositoryTest`,
  `MirrorEmacsExportRepositoryTest`, `FolderSetupViewModelTest`,
  `MirrorTodoCycleRepositoryTest`, `MirrorPlanningRepositoryTest`,
  `GitVersioningTest`, `AgendaEditChainTest`, `SafOrgIndexerTest` (все в
  `app/src/test/java/com/example/andromacs/`).

Запрещено: протокол S-008, save-pipeline, Rust-ядро, поведение источников
(agenda/clocktable/capture/refile/export) сверх необходимого для сборки;
автоперезапуск (T-348); документация (T-350).

## AC

- AC-1: поиск по `app/src/main` и `core` (основные исходники) не находит
  `emacsEngineEnabled`, `emacsEngineCommand`, `emacs_engine_enabled`,
  `emacs_engine_command`, `EmacsCommandValidator`.
- AC-2 (TC-1): тест фабрики — конфигурация без встроенного движка даёт
  `NoopEmacsEngine`, со встроенным запускает процесс ровно с аргументами и
  окружением встроенного движка.
- AC-3 (TC-5): тест хранилища — ключей движка в DataStore нет; файл настроек
  со старыми ключами читается без ошибок, их значения не возвращаются.
- AC-4: `EmacsMirrorIndexer` выполняет сверку при любой конфигурации, когда
  выбрана папка (тест с фейком движка: вызов дошёл до движка).
- AC-5: `SettingsViewModel` не выставляет состояние движка по настройкам и не
  пишет их; тесты движковых настроек удалены вместе с функциональностью.
- AC-6: `:core:emacs:test`, `:app:testDebugUnitTest`, `scripts/check.sh` — зелёные.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:emacs:test :app:testDebugUnitTest
./scripts/check.sh
```

Instrumented-тесты экрана настроек и Maestro — в T-349 (гейт пакета).

## Dogfood

Промежуточный деплой T-346 + T-347 (сборка — в [реестре](../history/deployments.md));
полный чек-лист пакета — [T-349](T-349-emacs-always-on-gate.md):

1. Обновить приложение, ничего не настраивать: M-x → `org-clocktable` →
   отчёт строится (раньше движок нужно было включать вручную).
2. Настройки → «Emacs-движок»: только статус («доступен», версия) и
   «Перезапустить»; тумблера, поля команды и «Остановить» нет.
3. «Перезапустить» → «Движок перезапущен.», статус снова «доступен».
4. История версий (T-346): правка → сохранить → «Файлы» → «Обновить» →
   новый коммит в списке; после принудительной остановки приложения во
   время сохранения следующий коммит проходит.
5. Диагностика → журнал: при отказе git-операции — `outcome=failure`
   (раньше отказ выглядел как success).
6. Повестка, редактор, клавиши — без изменений.

## Запреты

- Не менять поведение движковых команд и тексты недоступности — кроме
  удаления того, что ссылается на выключенный движок (FR-5 — T-348).
- Не добавлять миграцию ключей DataStore.

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-063 (R-TASK). Круги: 0. |
| 2026-12-09 | **Реализовано** (primary, glm-5.4). Модель/хранилище без двух полей и методов записи; фабрика — только встроенный движок (`EmacsEngineConfig` без `enabled`/`command`), `EmacsCommandValidation` удалена вместе с тестом; `refreshEmacsEngine` всегда распаковывает дерево; `EmacsMirrorIndexer` без выходов по флагу; экран настроек — статус и «Перезапустить» (тумблер, команда, «Сохранить», «Остановить» удалены), 23 строки ресурсов удалены. Тесты: `EmacsEngineFactoryTest` переписан (встроенный движок, запуск при равном конфиге после сбоя), `BundledEmacsTest` без внешних команд, `DataStoreFolderSettingsRepositoryTest` — старые ключи игнорируются (TC-5), новый `EmacsMirrorIndexerTest` (TC-14, 2/0), `SettingsViewModelTest` без настроек движка, фейки настроек в 9 файлах без удалённых методов. Проверки: `:core:emacs:test` 151/0, `:app:testDebugUnitTest` 1357/0, `check.sh` SUCCESS. Visual sanity экрана настроек: light/dark прочитаны, статус «доступен» с версией (движок запустился сам), тап «Перезапустить» → «Движок перезапущен.». Круги: 1. |
| 2026-12-09 | **Расширение списка файлов по ходу (R-REVIEW):** `BundledEmacsInstaller.ensureInstalled` — дешёвая проверка исполняемого файла до распаковки. Причина: always-on запуск в каждом Robolectric-тесте, поднимающем приложение, распаковывал Lisp-дерево (ресурсов в JVM нет), оставлял мусор в каталоге приложения и делал сьют флейки (3–4 падения из 79 в `OutlineScreenRobolectricTest`, гонки очистки временных каталогов). Без исполняемого файла распаковка бессмысленна и на устройстве. После правки: сьют 1357/0, мусора нет, прогон ~15 с вместо минуты. Круги: `дефект`, 1 (среда JVM-тестов). |
