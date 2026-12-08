# T-340: Эмулятор — эксперимент `-gpu host` (P-007 мера B1)

- **ID:** T-340
- **Статус:** `todo`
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
