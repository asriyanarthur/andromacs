# T-340: Эмулятор — эксперимент `-gpu host` (P-007 мера B1)

- **ID:** T-340
- **Статус:** `done`
- **Milestone / связь:** сопровождение (тест-инфраструктура) / [P-007](../proposals/P-007-test-speedup-stage2.md) §3 B1
- **Движок:** `не применимо`

## Цель

Сейчас эмулятор рендерит программно (`-gpu swiftshader_indirect`) — CPU-bound.
На M4 доступен host GPU (Metal). Замерить `-gpu host` headless против
swiftshader; решение — только по цифрам и стабильности.

## Файлы

- `scripts/avd.sh`, `.maestro/run.sh` — параметризация режима GPU
  (env `ANDROMACS_GPU` или флаг; дефолт — по вердикту замеров);
- `docs/testing-timings.md` — строки замеров; `docs/testing-flaky.md` — если
  графические флейки;
- запрещено: тестовый/продуктовый код, конфиг AVD (`config.ini`).

## AC

- AC-1: протокол замеров выполнен на холодном headless-эмуляторе для обоих
  режимов: 6 классов редактора (89) + полный connected (506) + точечный
  Maestro (`00,30,97,104`); цифры до/после в реестре.
- AC-2: вердикт зафиксирован в истории: host быстрее и без новых флейков →
  дефолт host с фолбэком на swiftshader; иначе — остаётся swiftshader
  (отрицательный результат — честный итог).
- AC-3: `check.sh` SUCCESS; затронутые скрипты проверены оба режима
  (`avd.sh start`, `run.sh --only 00`).

## Проверки

```bash
. scripts/env.sh
scripts/avd.sh stop && scripts/avd.sh start          # режим A
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<6 классов редактора>
scripts/avd.sh stop && ANDROMACS_GPU=host scripts/avd.sh start   # режим B
# те же прогоны; затем полный connected и точечный Maestro
```

## Dogfood

- не применимо (тест-инфраструктура).

## Запреты

- Не менять дефолт без замеров; не трогать окно эмулятора (headless — канон
  T-337); не запускать visual-sanity во время connected-батча (flaky п.19).

## История

| Дата | Что |
|---|---|
| 2026-12-08 | Создано по P-007 (принято владельцем: «3. делай»). Круги: 0. |
| 2026-12-09 | **Реализация + смоук.** `ANDROMACS_GPU=swiftshader_indirect\|host` в `scripts/avd.sh` (валидация значения) и `.maestro/run.sh`; дефолт прежний. Холодный старт host: `gles_mode_selected:host`, Vulkan/Metal (журнал эмулятора); предупреждение эмулятора «Hardware rendering for OpenGL is deprecated on macOS» — учтено в рисках. Смоук (фон): Maestro `--only 00` PASS; connected SettingsScreenTest BUILD SUCCESSFUL (17 с, не официальный замер). **Официальные A/B-замеры (AC-1/AC-2) отложены до тихого контура** — параллельная сессия владельца (условие реестра 2026-12-09 ~00:30). Круги: 1; qwen4-max. |
| 2026-12-09 | **Замер A v1 невалиден** (02:25–03:00): второй AVD (andromacs_test2) остался запущен после T-341 — Gradle connected гонял тесты на нём/обоих (flaky п.31): editor6 329 с, full 1425 с, Maestro-подборка 343 с. Протокол v2: стоп обоих AVD, один эмулятор, ANDROID_SERIAL, логи gradle отдельно. Перезамер A2 — в прогоне. |
| 2026-12-09 | **A/B завершены, вердикт: host — дефолт.** Тихий контур, один эмулятор, холодные старты обоих режимов. A2 (swiftshader): editor6 **189,2 с** (89/0), full **744,9 с** (507, 0 падений), Maestro-подборка 297,8 с (4/4). B (host): editor6 **122,9 с (−35%)**, Maestro 288,3 с (≈паритет); B-full прерван ИЗВНЕ на 342/506 («daemon disappeared» — gradle --stop, вероятно сессия владельца; 0 падений до прерывания) → B2 перезапущен: **496,8 с (−33%)**, 507 тестов, 0 падений. Новых флейков нет; предупреждение эмулятора о deprecated OpenGL на macOS учтено (фолбэк `ANDROMACS_GPU=swiftshader_indirect`). Дефолт переключён в `avd.sh`/`run.sh`; docs/15 обновлён; строка A/B — в реестре. Перф-базы docs/11 не пересматриваются (host быстрее, базы — верхние границы). Круги: 2 (причина второго — `среда`: загрязнение первым замером + внешний стоп демона); qwen4-max. |
