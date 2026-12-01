# T-250: Иконка приложения — зелёный андроид на emacs-фиолетовом (M56)

- **ID:** T-250
- **Статус:** `done`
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

## Результат (2026-11-23/24, executor flash)

Что сделано:

- `drawable/ic_launcher_foreground.xml` — заменено содержимое группы
  (подход сохранён: `group scaleX/Y=0.5`, `translateX/Y=27`, viewport 108):
  - голова — `M18,74 A36,36 0 0 1 90,74 Z` (полукруг r=36 с плоским низом),
    fill `#3DDC84`;
  - глаза — две окружности r=5 (центры `(43,63)`, `(65,63)`), fill `#FFFFFF`;
  - антенны — два штриха `strokeWidth=6`, `strokeLineCap=round`, `#3DDC84`:
    `M39,50 L26,34` и `M69,50 L82,34`.
  - Внешний габарит в 108dp-viewport: x 36–72, y 46–64 — целиком внутри
    safe-зоны (круг ⌀66dp, 21–87), маска не касается значимого (низ головы
    и кончики антенн с запасом ≥8dp от границы safe-зоны).
- `values/ic_launcher_background.xml` — `#1E3A5F` → `#7F5AB6`.
- `mipmap-anydpi-v26/ic_launcher.xml` и `ic_launcher_round.xml` — не тронуты.

Скриншоты (эмулятор emulator-5554, Pixel, 1080×2400):

- App info (`com.example.andromacs`): фиолетовый круг, по центру зелёная
  голова андроида с плоским низом, два белых глаза-точки, две антенны-усика
  под углом вверх-наружу; круг маски ничего не режет, фон ровный #7F5AB6,
  глиф ≈50% ширины плитки — читается как «андроид», а не как звезда.
- App drawer (All apps): иконка в полном размере плитки рядом с системными
  иконками — aндроид узнаваем, контраст фиолетовый/зелёный высокий.

AC-самопроверка:

- AC-1 — ✅ голова андроида #3DDC84 (глаза + антенны), фон #7F5AB6,
  маска (круг) не режет значимые части.
- AC-2 — ✅ `:app:assembleDebug` — BUILD SUCCESSFUL (exit 0);
  `:app:installDebug` — «Installed on 1 device»; иконка видна в launcher
  и app drawer (скриншоты сняты и прочитаны).

Проверки:

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:assembleDebug :app:installDebug   # exit 0, Installed on 1 device
```

Тест-наборы не запускались: изменение — только res-ресурсы (иконка),
логики нет; сборка ресурсов проверена `assembleDebug` (aapt2).

`memory_pressure -Q`: System-wide memory free 62% (16 ГБ).

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted, дефолт OQ-S043-7 принят |
| 2026-11-24 | Реализовано (executor flash): vector-голова андроида + фиолетовый фон; сборка/установка/скриншот на emulator-5554; статус `done`. Круги: 1; executor flash |
| 2026-12-01 | M56 закрыт: «принимаю» владельца — архив [M56](../history/milestones/M56.md) |
