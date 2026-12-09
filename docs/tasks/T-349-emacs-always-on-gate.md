# T-349: Пакет «Emacs всегда включён» — тесты, флоу, полный гейт, деплой

- **ID:** T-349
- **Статус:** `todo`
- **Milestone / связь:** M82 (гейт пакета) / [S-063](../specs/S-063-emacs-always-on.md) FR-7,
  AC-4, AC-6, AC-7; [P-008](../proposals/P-008-emacs-always-on.md) §6
- **Движок (R-ENGINE):** `не применимо`

## Цель

Довести пакет до гейта: instrumented-тесты и Maestro-флоу приведены к
always-on движку, полный регресс зелёный, сборка задеплоена с чек-листом
dogfood, замер холодного старта записан.

## Файлы

- Maestro: `.maestro/86_emacs_capture.yaml`, `87_emacs_refile.yaml`,
  `88_emacs_export.yaml`, `105_clocktable.yaml`,
  `109_tags_exclude_inheritance.yaml` — шаг «включить движок в настройках»
  заменяется ожиданием готовности движка (трассировка по шагам — R-TRACE);
- instrumented: `app/src/androidTest/java/com/example/andromacs/feature/settings/SettingsScreenTest.kt`
  (TC-7), `feature/export/EmacsExportScreenTest.kt`,
  `feature/agenda/AgendaScreenTest.kt` — правки под всегда включённый движок;
- [testing-timings.md](../testing-timings.md) — замер старта (AC-7);
- [deployments.md](../history/deployments.md) — строка деплоя.

## AC

- AC-1 (S-063 AC-6): Maestro 86, 87, 88, 105, 109 зелёные без шага включения
  движка (точечный прогон `--only 00,86,87,88,105,109` — автором до гейта).
- AC-2 (S-063 AC-4, TC-7): instrumented-тест экрана настроек — есть статус и
  «Перезапустить», нет тумблера, поля команды и «Остановить».
- AC-3: затронутые instrumented-классы зелёные точечно (R-INSTR); visual
  sanity light/dark экрана настроек — просмотрен (фон, читаемость, bounds).
- AC-4: полный гейт зелёный: `check.sh`, connected 427/0 (`scripts/connected-shard.sh`),
  Maestro 43/43 (`run.sh --shard 1/2`), check-90 PASS, перф в базах docs/11,
  скриншоты light/dark.
- AC-5 (S-063 AC-7): холодный старт приложения до и после пакета — в реестре
  таймингов (один метод замера, одно устройство).
- AC-6 (S-063 AC-1, AC-5 после T-350): деплой — APK в папке тестирования, sha256
  совпадает, строка в реестре; чек-лист dogfood (ниже) — владельцу.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN затронутых классов>
.maestro/run.sh --only 00,86,87,88,105,109 --keep-emulator --device emulator-5554
./scripts/check.sh
scripts/connected-shard.sh
.maestro/run.sh --shard 1/2
scripts/visual-sanity.sh
```

## Dogfood

Черновик (P-008 §6); уточняется по итогам гейта, сборка — в реестре деплоев:

1. Обновить приложение, ничего не настраивать: M-x → `org-clocktable`
   открывает отчёт (раньше движок нужно было включать вручную).
2. Настройки → «Emacs-движок»: только статус («Движок: версия, доступен») и
   «Перезапустить»; тумблера, поля команды и «Остановить» нет.
3. «Перезапустить»: статус кратко «запускается», затем «доступен»; команды
   движка работают.
4. Остановить приложение в настройках Android, открыть снова: движок
   доступен без действий пользователя.
5. Холодный старт субъективно не медленнее; числа — в отчёте о пакете.
6. Повестка, редактор, клавиши — без изменений.

## Запреты

- Ослаблять проверки гейта; менять продукт вне находок гейта (находка —
  отдельная задача, R-E2E).

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-063 (R-TASK). Круги: 0. |
