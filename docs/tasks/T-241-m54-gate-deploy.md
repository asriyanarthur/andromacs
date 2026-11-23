# T-241: Гейт закрытия M54 — точечные проверки + деплой + dogfood (S-041)

- **ID:** T-241
- **Статус:** `in-progress`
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
