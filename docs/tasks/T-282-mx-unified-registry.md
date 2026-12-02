# T-282: M-x — единый REGISTRY и режимы команд (S-049, P1)

- **ID:** T-282
- **Статус:** `done`
- **Milestone / связь:** M66 / S-049 FR-1…FR-3
- **Движок:** `не применимо` — рефакторинг чистого JVM-реестра, семантика Org не меняется (ADR-0017 §4).

## Цель

Свести пять вручную поддерживаемых составов M-x к одному `REGISTRY` с
`MxMode` у каждой команды; получить `forMode` и производные списки.
Поведение и составы палитр не меняются: outline 30, editor 20, agenda 7,
occur 4, clocktable 4.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxCommand.kt`
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt`

## AC

- AC-1: `MxCommands.REGISTRY` — 35 уникальных id, у каждой записи непустой `modes`.
- AC-2: `ALL = forMode(OUTLINE)`; `HEADING`/`FILE`/`EDITOR_FILE`/`AGENDA_FILE`
  производные; `byId` ищет по всему `REGISTRY`.
- AC-3: канонический порядок (kind, id) во всех режимах; старые составы
  30/20/7/4/4 и их порядок не изменились.
- AC-4: `MxCommandsTest` зелёный; новые тесты на `REGISTRY`, `forMode`, `byId`.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest \
  --tests com.example.andromacs.feature.mx.MxCommandsTest
```

## Запреты

- Не менять составы палитр и диспетчеры экранов в этой задаче.
- Не добавлять новые команды (это T-283).
- Не трогать UI/Compose.

## История

| Дата | Что |
|---|---|
| 2026-12-03 | Создано; реализовано: REGISTRY 35, MxMode, forMode, производные списки, byId по всему реестру; MxCommandsTest 41/0; Круги: 1; DeepSeek V4.1 Flash |
