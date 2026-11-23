# T-241: Гейт закрытия M54 — точечные проверки + деплой + dogfood (S-041)

- **ID:** T-241
- **Статус:** `done` (2026-11-23: гейт зелёный, деплой `5836325`;
  **AC-12 подтверждён владельцем 2026-11-23 («принимаю»)**, M54 закрыт —
  [архив](../history/milestones/M54.md); dogfood-сборки milestone — в реестре)
- **Milestone / связь:** M54 / [S-041](../specs/S-041-occur-and-buffer-list.md)
  AC-10…AC-12
- **Исполнитель:** tester (проверки) + deployer (APK); реестр деплоев и
  закрытие — primary
- **Движок:** `не применимо` (гейт/деплой).

## Цель

Закрыть M54 по быстрому режиму (docs/15 § «Режимы»): точечная проверка
пакета T-237…T-240, деплой debug-APK, dogfood владельца («принимаю»).
Полный регресс НЕ гонять (по запросу владельца/перед релизом).

## Файлы

- Исполнители код НЕ правят; отчёты — в этот файл (primary вносит).
- APK: `app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk` →
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` (cp, имя то же).

## AC

- AC-10 (S-041): JVM затронутых модулей зелёный (`:core:parser:test`,
  `:core:editor:test`, `:app:testDebugUnitTest` — числа было/стало);
  instrumented затронутых классов зелёный (OutlineScreenTest,
  EditorScreenTest, AgendaScreenTest, OccurScreenTest, drawer-классы);
  Maestro точечно `--only 00,20,37,38,39a,97,99,100` PASS; visual sanity
  light+dark подтверждён отчётами T-238…T-240; `perf.occur.scan` замерен
  (число в отчёте); базы outline/editor не регрессировали (сравнение с
  docs/11 § «Гейт-базы»).
- AC-11: деплой после коммитов (чистое дерево → честный GIT_COMMIT);
  shasum исходника и копии совпадает; путь/имя/размер/коммит — в отчёте;
  строку в `docs/history/deployments.md` пишет PRIMARY по отчёту (R-DEPLOY).
- AC-12: подтверждение владельца (dogfood: occur на реальном файле +
  переключение/закрытие буферов) — закрывает M54.

## Проверки

tester:
```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :core:editor:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN списком>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,20,37,38,39a,97,99,100 --keep-emulator
```
deployer (после коммитов primary):
```bash
cd /Users/asriyanarthur/andromacs && JAVA_HOME=/opt/homebrew/opt/openjdk@17 \
  ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:assembleDebug
cp app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk \
  "/Users/asriyanarthur/all/projects/2021-01-01 progs/"
shasum -a 256 <источник> <копия>
```

В отчётах: `memory_pressure -Q` (free %). Полный check.sh/регресс/релиз
НЕ запускать. Демоны/эмулятор не останавливать (milestone продолжается);
остановка — в конце рабочего блока (RAM-политика).

## Запреты

- Код не править (фиксы — отдельные задачи executor'у, R-E2E).
- Release-сборку НЕ выпускать (не подписана).
- Не коммитить; реестр деплоев пишет primary.

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, гейт быстрого режима |

## Результат гейта (tester)

Прогон 2026-11-23, HEAD `c866946`, дерево чистое. Быстрый режим: только
точечные проверки; полный регресс/check.sh НЕ гонялся. Эмулятор тёплый
(переиспользован), демоны НЕ останавливались. `memory_pressure -Q`: free
**56% → 58%**.

### 1. JVM (BUILD SUCCESSFUL, 8s) — ожидание совпало
| Модуль | Было (ожид.) | Стало | Failures |
|---|---|---|---|
| `:core:parser:test` | 377 | **377** | 0 |
| `:core:editor:test` | 310 | **310** | 0 |
| `:app:testDebugUnitTest` | 798 | **798** | 0 |

### 2. Instrumented — ОДИН батч (9 классов), BUILD SUCCESSFUL, 20m06s
9 FQCN классов (BufferDrawerFlowTest, FileDrawerTest, EditorScreenTest,
MxBufferSheetTest, MxVisualTest, OccurScreenTest, OccurVisualTest,
OutlineScreenTest, AgendaScreenTest).
Итог эмулятора: **198/198, 0 skipped, 0 failed** (198 = 170 T-240 +
OccurScreenTest 15 + OccurVisualTest 4 + FileDrawerTest 9; в задании стояло
«~194» — фактическая сумма 198, расхождение в арифметике задания, не в
прогоне). Отчёт: `app/build/reports/androidTests/connected/`.
Трассировки/визуал M54 подтверждены отчётами T-238…T-240 (visual sanity
light+dark там же).

### 3. Maestro — PASS 8/8, FAIL 0
`.maestro/run.sh --device emulator-5554 --only 00,20,37,38,39a,97,99,100 --keep-emulator`
Флоу 00,20,37,38,39a,97,99,100 — все PASS. Артефакты:
`.maestro/out/20261123-134354/` (junit xml, `diagnostics.logcat`,
`*/device-logcat.txt`). Эмулятор оставлен (`--keep-emulator`).

### 4. Метрики (журнал `AndromacsPerf`, эмулятор — канон по docs/11 § «Гейт-базы»)
- `perf.occur.scan` = **155 мс** (было T-240 151 мс), 1 совпадение —
  бюджет S-041 §10 ≤300 мс/1 МБ ✅, регрессии нет.
- `perf.outline.load`: рабочий диапазон 57–202 мс (base home.org гейт
  ≤275–287 мс, тёплый 5–17) ✅; один выброс **357 мс** (`second.org`,
  флоу 37, холодный ART/JIT — в логе компиляция `OutlineRoute`) —
  средевой разброс (flaky п.11), путь load в M54 не менялся.
- `perf.outline.flatten`: типично **0–1 мс** (11×0, 2×1, 1×3) — base
  тёплый ≤4 мс ✅; один **16 мс** на первом открытии demo.org сразу после
  JIT-компиляции (flaky п.11), тёплые 0–1 мс.
- `perf.editor.load`: 4 мс тёплый / 124 мс первое открытие — в норме.
- `perf.editor.save` (флоу 97, `save-buffer`, SAF): **1440 мс** — справочно
  (SAF-путь, от размера не зависит; код save в M54 не менялся; вне
  таблицы «Гейт-базы», гейт не блокирует).
- `perf.editor.highlight`: 0–2 мс.

### Вывод
AC-10 (проверочная часть) — **PASS**: JVM зелёный с ожидаемыми числами,
instrumented 198/0, Maestro 8/0, `perf.occur.scan` в бюджете, базы
outline/editor не регрессировали. Падений нет, root-cause не требуется.
Дальше по задаче: deployer (APK) + primary (реестр деплоев, dogfood AC-12).

## Деплой (deployer, 2026-11-23; строку реестра пишет primary)

- Сборка после коммита `5836325` (дерево чистое): `:app:assembleDebug` —
  BUILD SUCCESSFUL; release не собирался.
- APK: `andromacs-app-debug-arm64-v8a.apk`, **48 025 354 Б**, скопирован в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` (имя фиксированное).
- sha256 (src == dst, проверено primary):
  `09c5154aa09dd4408ec7b074628e1bd471209ac3f8ea3d9c38518515ab347729`.
- Факты деплоя — [реестр](../history/deployments.md) (строка M54 dogfood).
- `memory_pressure -Q`: free 60%. Демоны/эмулятор не останавливались
  (тёплый контур до решения владельца по dogfood).
- **AC-11 выполнен; AC-12 (dogfood владельца) ожидается.**
