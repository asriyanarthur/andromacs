# T-229: Палитра M-x — сразу на всю высоту (место при открытой клавиатуре)

- **ID:** T-229
- **Статус:** `in-progress`
- **Milestone / связь:** M47 (dogfood) / S-038 (FR-M2/§7 ред. T-229)
- **Исполнитель:** executor (flash) — мелкая UI-правка: 1 main-файл, без
  навигации/hoisted-состояния/диспетчера «Назад» (R-MODEL ред. 2026-11-17)

## Цель

Замечание владельца: «выдвигающаяся панель снизу при выдвинутой клавиатуре
оставляет очень мало места». Палитра M-x (`MxPaletteSheet`, свайп вверх по
полосе-ручке на outline и agenda) должна подниматься СРАЗУ до конца и
отдавать списку команд всё пространство над клавиатурой.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/mx/MxPaletteSheet.kt` —
  единственная main-правка:
  1. `val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)`
     → `ModalBottomSheet(sheetState = sheetState, …)` (без полу-высоты);
  2. контент: `Column(Modifier.fillMaxWidth().fillMaxHeight())`, список
     `LazyColumn(Modifier.weight(1f))` вместо `heightIn(max = 360.dp)` —
     список заполняет всё оставшееся место (в т.ч. над IME);
  3. теги (`mx-sheet/input/empty/item-<id>`), автофокус, fuzzy, приватность —
     БЕЗ изменений.
- Допустимо (≤3 файлов суммарно): освежить устаревшие комментарии про
  «360 dp LazyColumn / ≈6 пунктов» в `OutlineScreenTest.kt` /
  `AgendaScreenTest.kt`, если тесты зависят от старой высоты (сами тесты
  T-213 вводят fuzzy-запрос — должны пройти без правок логики).
- Запрещено: прочие main-файлы, `:core`, docs/, фикстуры, run.sh.

## AC

- AC-1: sheet открывается сразу в полностью развёрнутом состоянии (нет
  промежуточной полу-высоты); при закрытой клавиатуре занимает всю высоту.
- AC-2: при открытой клавиатуре (автофокус поля) список команд занимает всё
  пространство над IME (видно несколько пунктов, скролл работает) —
  подтверждается скриншотом с клавиатурой.
- AC-3: поведение/теги/журнал без изменений; существующие тесты палитры
  зелёные; сборка не сломана.

## Проверки

```bash
# JAVA_HOME=/opt/homebrew/opt/openjdk@17, ANDROID_HOME=$HOME/Library/Android/sdk
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.agenda.AgendaScreenTest
# Visual sanity ОБЯЗАТЕЛЕН (до отчёта): APK на эмулятор; открыть палитру
# свайпом вверх на outline; скриншоты light+dark С ОТКРЫТОЙ КЛАВИАТУРОЙ
# (поле в фокусе) — список над IME занимает всё место; uiautomator dump —
# bounds sheet/списка; пути скриншотов + memory_pressure -Q в отчёте.
.maestro/run.sh --device emulator-5554 --only 00,39a,39b,39c --no-build --keep-emulator
```

НЕ запускать: полный check.sh/сьют/Maestro/check-90/перф/lint (быстрый режим).

## Запреты

- Не коммитить; не менять теги/автофокус/fuzzy/журнал; не трогать правую
  панель-меню и полосу-ручку; не останавливать демоны/эмулятор;
  `--keep-emulator`.

## История

| Дата | Что |
|---|---|
| 2026-11-17 | Создано (dogfood-замечание владельца: мало места при клавиатуре) |