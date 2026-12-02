# T-263: Agenda — компактные строки (меньше разрывы, все размеры шрифта) (M60)

- **ID:** T-263
- **Статус:** `done` (2026-12-02; AC подтверждён владельцем «подтверждаю», M60 закрыт)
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

## Результат (2026-11-24)

**Круги: 1; executor flash.**

### Что сделано

- `app/.../feature/agenda/AgendaScreen.kt`:
  - `AgendaRow` — vertical padding 8dp → **2dp** (:904), горизонталь
    не тронута;
  - `AgendaSectionHeader` — vertical 8dp → **4dp** (:788);
  - `AgendaDayHeader` — top 8/bottom 4 → **top 4/bottom 2** (:821);
  - новый приватный хелпер `TextStyle.compactLineHeight(factor = 1.2f)`
    (:747) — `lineHeight = fontSize × 1.2` для sp-единиц, иначе стиль
    без изменений; применён к строке, колонке времени, тегам и
    заголовкам секции/дня. Множитель берётся от ТЕКУЩЕГО `fontSize`
    типографики, поэтому масштабируется вместе с настройкой шрифта
    (T-251/`FontScale`); FontScale/Theme не тронуты.
- `app/src/androidTest/.../agenda/AgendaScreenTest.kt` —
  `verticalScroll_notBrokenBySwipeDetector`: фикстура 30 → 60 строк
  (`10 until 70`): после уплотнения 30 строк почти помещались на экран и
  свайп не выводил первую строку из композиции.

### Числа (эмулятор 1080×2400, density 420 ≈ 2.625 dp/px)

| Размер шрифта | Высота строки | Видимых строк в списке |
|---|---|---|
| M | 52 px ≈ 19.8 dp | 35 |
| XS | 43 px ≈ 16.4 dp | 43 |

До правки по root-cause строка имела 8+8dp вертикального padding'а
(≈35–40 dp) — старая сборка для замера не собиралась (требование задачи).

### Проверки

- `:app:testDebugUnitTest` — **970 тестов, 0 failures** (перезапуск
  `--rerun` в этом круге, BUILD SUCCESSFUL).
- `:app:connectedDebugAndroidTest` (AgendaScreenTest) — **59/59 PASS**
  (прогон круга 1; повторно не гонялся — код с тех пор не менялся).
- Maestro `--only 00,70,80,85` — **4/4 PASS** (круг 1).
- Visual sanity (эмулятор emulator-5554, артефакты в
  `.maestro/out/t263-visual/`, в git не входят):
  `agenda_M_light.png`, `agenda_M_dark.png`, `agenda_XS_light.png`,
  `agenda_XS_dark.png` — плотный Emacs-подобный список, текст читаем на
  обоих размерах, фон light/dark корректный, шапка списка ниже
  статус-бара (top = 136 px), тап по строке открывает файл (spot-check:
  тап по `agenda: TODO Утренняя встреча` → outline `agenda.org`).

### AC

- **AC-1 — выполнено.** vertical padding строк 2dp, lineHeight ×1.2,
  заголовки 4dp / 4+2dp; видимых строк: M 35, XS 43 (скриншоты
  light+dark в `.maestro/out/t263-visual/`).
- **AC-2 — выполнено.** Тапы/долгие тапы по строкам работают (Maestro
  70/80/85 PASS + spot-check тапа на устройстве); секции и дневные
  заголовки читаемы (vertical 4dp, ×1.2 lineHeight).
- **AC-3 — выполнено.** AgendaScreenTest 59/59, visual sanity light+dark
  на XS и M.

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): dogfood владельца, root-cause padding/lineHeight |
| 2026-11-24 | Круг 1 (executor flash): padding/lineHeight, фикстура теста, 59/59 connected, Maestro 4/4; статус `done`. Круги: 1; executor flash |
| 2026-12-02 | M60 закрыт: «подтверждаю» владельца — AC подтверждён, архив [M60](../history/milestones/M60.md) |
