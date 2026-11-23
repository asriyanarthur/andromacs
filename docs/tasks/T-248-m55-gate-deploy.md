# T-248: Гейт закрытия M55 — точечные проверки + деплой + dogfood (S-042)

- **ID:** T-248
- **Статус:** `todo`
- **Milestone / связь:** M55 / [S-042](../specs/S-042-fast-agenda.md)
  AC-1…AC-5
- **Исполнитель:** tester (проверки) + deployer (APK); реестр деплоев и
  закрытие — primary
- **Движок:** `не применимо` (гейт/деплой).

## Цель

Закрыть M55 по быстрому режиму (docs/15 § «Режимы»): точечная проверка
пакета T-245…T-247, деплой debug-APK, dogfood владельца («принимаю»).
Полный регресс НЕ гонять (по запросу владельца/перед релизом).

## Файлы

- Исполнители код НЕ правят; отчёты — в этот файл (primary вносит).
- APK: `app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk` →
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` (cp, имя то же).

## AC

- AC-1…AC-4 (S-042): JVM затронутых модулей зелёный
  (`:app:testDebugUnitTest`, `:core:emacs:test`, `:core:logging:test` —
  числа было/стало); instrumented затронутых классов зелёный
  (AgendaScreenTest); selftest моста зелёный (паритет/mtime/бюджет T-245);
  Maestro точечно `--only 00,70,75,80,85` PASS; замеры: старт — 1 query
  без failure, первый кадр ≤100 мс; тёплый `agenda/build` моста ≤50 мс
  (числа из отчётов T-245/T-247); visual sanity light+dark подтверждён
  отчётами T-246/T-247.
- AC-5 (S-042): деплой после коммитов (чистое дерево → честный
  GIT_COMMIT); shasum исходника и копии совпадает; путь/имя/размер/коммит —
  в отчёте; строку в `docs/history/deployments.md` пишет PRIMARY по отчёту
  (R-DEPLOY). Dogfood владельца: повестка «мгновенная» на его корпусе
  (home.org ~1007 заголовков), замер до/после в журнале (до:
  `perf.agenda.query` 181–356 мс, 3 запроса на старте; после: ~30 мс,
  1 запрос) → «принимаю» закрывает M55.

## Проверки

tester:
```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest :core:emacs:test :core:logging:test
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,75,80,85 --keep-emulator
```
deployer (после коммитов primary):
```bash
cd /Users/asriyanarthur/andromacs && JAVA_HOME=/opt/homebrew/opt/openjdk@17 \
  ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:assembleDebug
cp app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk \
  "/Users/asriyanarthur/all/projects/2021-01-01 progs/"
shasum -a 256 <источник> <копия>
```

## Запреты

- tester/deployer код и docs НЕ правят (отчёт — primary); release НЕ
  собирать; демоны/эмулятор не гасить (тёплый контур, конец блока —
  отдельное решение primary).
- В отчётах: `memory_pressure -Q` (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-042 accepted («apply»), план §12 п.4 |
