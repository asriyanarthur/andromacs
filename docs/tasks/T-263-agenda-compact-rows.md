# T-263: Agenda — компактные строки (меньше разрывы, все размеры шрифта) (M60)

- **ID:** T-263
- **Статус:** `todo`
- **Milestone / связь:** M60 dogfood / S-043 FR-1/FR-13 ред. (пункт 1,
  dogfood владельца 2026-11-24)
- **Исполнитель:** executor (S: 1 файл + тесты, жёсткий контракт)
- **Движок:** `не применимо` (UI-вёрстка).

## Цель

Dogfood владельца: «в агенда на маленьком шрифте (и на других тоже)
слишком большие разрывы между строк, много места теряется — сделай
более компактный текст». Плотный Emacs-подобный список на ВСЕХ размерах
шрифта (XS/S/M/L).

## Root-cause (разведка primary)

`AgendaScreen.kt`: строка `AgendaRow` — `.padding(horizontal = 16.dp,
vertical = 8.dp)` (:886) → 16dp вертикального отступа на строку;
заголовок секции — vertical 8dp (:770); дневной заголовок — top 8/bottom 4
(:808). Текст bodySmall/titleSmall с M3-lineHeight (16/14sp при M) —
на XS padding доминирует над текстом.

## Файлы

- `app/.../feature/agenda/AgendaScreen.kt`:
  - AgendaRow: vertical padding 8dp → **2dp** (tap-зона остаётся
    достаточной: строка ~22-28dp при M);
  - AgendaSectionHeader: vertical 8dp → **4dp**;
  - AgendaDayHeader: top 8/bottom 4 → **top 4/bottom 2**;
  - lineHeight текста строк/времени уплотнить:
    `bodySmall.copy(fontFamily = AppMono, lineHeight =
    bodySmall.fontSize * 1.2)` (аналогично titleSmall заголовков ×1.2) —
    масштабируется вместе с настройкой шрифта (T-251).
  - Горизонтальные отступы/колонку времени/лица/жесты НЕ менять.
- Тесты: AgendaScreenTest (bounds-ассерты если завязаны на отступы —
  адаптировать); visual sanity light+dark XS и M (скриншоты: плотный
  список, читаемо, тапы работают).
- Запрещено: FontScale/Theme (масштаб шрифта не трогать), другие экраны,
  семантику agenda (режимы/жесты/фильтры).

## AC

- AC-1: строки agenda компактные на всех размерах шрифта (vertical
  padding 2dp, lineHeight ×1.2); на XS видно заметно больше строк на
  экран (скриншот до/после в отчёте).
- AC-2: тапы/долгие тапы по строкам работают (Maestro 70/80/85 PASS);
  секции/дневные заголовки читаемы.
- AC-3: AgendaScreenTest зелёный; visual sanity light+dark.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,80,85 --keep-emulator
```

Эмулятор тёплый, не гасить. Параллельно T-262 (Outline/OccurScreen —
файлы не пересекаются); install/pm clear конфликт — environmental, повтор.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): dogfood владельца, root-cause padding/lineHeight |
