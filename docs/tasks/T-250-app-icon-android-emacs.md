# T-250: Иконка приложения — зелёный андроид на emacs-фиолетовом (M56)

- **ID:** T-250
- **Статус:** `todo`
- **Milestone / связь:** M56 / S-043 FR-6 (пункт владельца 6)
- **Исполнитель:** executor (S: ≤3 файлов, ресурсы; R-MODEL)
- **Движок:** `не применимо` (UI-ресурсы).

## Цель

Заменить белую 10-лучёвую звезду на зелёного андроида (голова, #3DDC84)
на emacs-фиолетовом фоне (#7F5AB6). Решение primary 2026-11-23 (владелец
делегировал решения): vector-drawable сразу, без растрового концепта;
итог — скриншот в отчёте.

## Файлы

- `app/src/main/res/drawable/ic_launcher_foreground.xml` — голова
  андроида: полукруглая голова с двумя глазами-точками и усиками
  (антеннами), fillColor #3DDC84; вписать в safe-зону adaptive icon
  (центральные ~66dp из 108dp viewport, как текущая звезда scale 0.5).
- `app/src/main/res/values/ic_launcher_background.xml` — #1E3A5F →
  #7F5AB6 (emacs-фиолетовый).
- `app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml` /
  `ic_launcher_round.xml` — НЕ менять (слои те же).
- Запрещено: манифест, остальные ресурсы, код.

## AC

- AC-1: foreground — узнаваемая голова андроида #3DDC84 (глаза/антенны),
  background #7F5AB6; adaptive mask не режет значимые части.
- AC-2: сборка зелёная; иконка видна на эмуляторе (launcher/app drawer)
  — скриншот в task-файл/отчёт.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:assembleDebug
# установка на эмулятор + скриншот иконки (launcher):
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:installDebug
```

Эмулятор emulator-5554 (тёплый контур) — переиспользовать, не гасить.
Скриншот прочитать (visual sanity).

## Запреты

- Не коммитить; не менять код/манифест/другие ресурсы; демоны не гасить.
- В отчёте: `memory_pressure -Q` (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted, дефолт OQ-S043-7 принят |
