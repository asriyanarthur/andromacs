# T-261: Фиксы финального гейта — OccurVisualTest + 12 флоу (drawer-состояние)

- **ID:** T-261
- **Статус:** `todo`
- **Milestone / связь:** гейт T-259 пакета S-043; тест-онли (T-254/T-249 хвосты)
- **Исполнитель:** executor-pro (M: 12 флоу + тест-класс, R-TRACE)
- **Движок:** `не применимо` (тесты/флоу).

## Цель

Закрыть AC-2/AC-3 финального гейта T-259. Код приложения НЕ деградировал
(подтверждено tester: ручной свайп открывает drawer, флоу 30 при закрытом
drawer проходит). Правки — только тесты/флоу.

## Root-cause (отчёт tester T-259)

1. **OccurVisualTest::occurFindPanel_light/dark** (2/2 воспроизводится):
   хелпер `FindCapture` не передаёт `findPanelOpen`/`onOpenFindPanel` в
   OccurScreen — после T-254 (hoist в AppRoot) дефолты false/no-op,
   «Найти» ничего не открывает → ComposeTimeoutException на
   `waitUntil(occur-find-bar)` (:341/365,372). Образец корректного
   хелпера — OccurScreenTest (обновлён T-254).
2. **12 Maestro-флоу** (20,30,30a,30b,35,37,39,60,65,86,98,99): флоу 00
   после T-249 (56b941c) заканчивается с ОТКРЫТЫМ left-drawer; новые
   флоу «открывают» панель свайпом 10%→90%, а он её ЗАКРЫВАЕТ (старый
   `tapOn "☰"` был безвредным no-op при уже открытой). Падение 86
   «Настройки» — та же причина.

## Файлы

- `app/src/androidTest/.../feature/occur/OccurVisualTest.kt` — FindCapture
  передаёт findPanelOpen/onOpenFindPanel (hoisted-паттерн T-254).
- `.maestro/00_setup_folder.yaml` — заканчивать с ЗАКРЫТЫМ drawer
  (детерминированное состояние для остальных флоу).
- `.maestro/{20,30,30a,30b,35,37,39,60,65,86,98,99}` — идемпотентное
  открытие drawer (свайп только из закрытого состояния; аудит: каждый
  флоу оставляет drawer закрытым в конце, если открыл). Трассировки
  R-TRACE обязательны (состояние drawer после каждого шага).
- Запрещено: main-код приложения, другие флоу без необходимости.

## AC

- AC-1: OccurVisualTest зелёный (2/2 + остальные класса).
- AC-2: ПОЛНЫЙ Maestro-сьют зелёный (все 39 флоу; environmental-падения —
  повтор и пометка testing-flaky п.15).
- AC-3: main-код не менялся (diff только тесты/флоу).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.occur.OccurVisualTest,com.example.andromacs.feature.occur.OccurScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --keep-emulator
```

Эмулятор emulator-5554 тёплый — переиспользуй, НЕ гаси; демоны НЕ
останавливай. Полный сьют ~50 мин — работай до конца.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; код приложения не править.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): root-cause из отчёта tester T-259 |
