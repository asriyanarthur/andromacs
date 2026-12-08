# T-338: Gradle — параллелизм и кэш JVM-контура (P-007 мера A)

- **ID:** T-338
- **Статус:** `done`
- **Milestone / связь:** сопровождение (тест-инфраструктура) / [P-007](../proposals/P-007-test-speedup-stage2.md) §2
- **Движок:** `не применимо`

## Цель

JVM-тесты (~2556: 1272 `:app` + 1284 core) идут последовательно: нет
`org.gradle.parallel`, build cache, `maxParallelForks`. Включить параллелизм
модулей и fork'ов тестов, поднять heap демона; замерить до/после.

## Файлы

- `gradle.properties` — parallel/caching/jvmargs (2g → 3g);
- `build.gradle.kts` (root) — общий `subprojects { tasks.withType<Test> }`:
  `maxParallelForks = 4`, `maxHeapSize` (core 1g, `:app` 2g — Robolectric);
- `docs/testing-timings.md` — строки замеров до/после;
- запрещено: тестовый код, продуктовый код, configuration cache (этап 2 P-007,
  отдельная задача — блокер `gitCommit`/`ProcessBuilder`).

## AC

- AC-1: `org.gradle.parallel=true`, `org.gradle.caching=true`, jvmargs 3g;
  `maxParallelForks=4` для Test-задач; режим `-DupdateSnapshots=true` — 1 fork
  (писатель в source tree один).
- AC-2: замеры до/после в реестре: полный JVM-прогон `--rerun-tasks`
  (все модули) и `check.sh`; выигрыш зафиксирован цифрами (оценка P-007:
  холодные ~5 → ~2 мин — гипотеза, факт по замеру).
- AC-3: все тесты зелёные (2556, skip-ы честные как раньше); `check.sh` SUCCESS;
  `memory_pressure -Q` free ≥15% во время прогона (иначе — снизить forks).

## Проверки

```bash
. scripts/env.sh
# до:
./gradlew :core:io:test :core:parser:test :core:editor:test :core:emacs:test \
  :core:logging:test :core:git:test :core:keys:test :app:testDebugUnitTest --rerun-tasks
# после правок — та же команда; затем
./scripts/check.sh
```

## Dogfood

- не применимо (тест-инфраструктура без деплоя продукта).

## Запреты

- Не менять тесты/продукт ради скорости; не включать configuration cache;
  не останавливать пользовательские приложения (RAM-политика).

## История

| Дата | Что |
|---|---|
| 2026-12-08 | Создано по P-007 (принято владельцем: «1. делай»). Круги: 0. |
| 2026-12-08 | **Реализовано и закрыто.** Замер «до» (тёплый демон, `--rerun-tasks`, все 8 модулей): **44 с, 2556/0** — прежняя оценка «~5 мин» оказалась холодным контуром (компиляция+Rust), не тестами. Правки: `gradle.properties` (parallel, caching, 3g), root `build.gradle.kts` (4 forks, heap 1g/2g app, updateSnapshots → 1 fork). Замер «после»: первый прогон 45 с (новый демон из-за jvmargs), тёплый — **26 с (−41%)**; тест-фаза `:app` 16.6 с работы → 5.4 с стены (forks работают, XML-timestamps). Остаток — компиляция модулей. Режим снапшотов проверен: `-DupdateSnapshots=true` — 1 fork, git diff снапшотов пуст. `check.sh` SUCCESS (тёплый 4 с); RAM free 42% (≥15%). Строки — в [реестре](../testing-timings.md). Круги: 1; qwen4-max. |
