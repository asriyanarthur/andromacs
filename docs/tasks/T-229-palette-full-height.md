# T-229: Палитра M-x — сразу на всю высоту (место при открытой клавиатуре)

- **ID:** T-229
- **Статус:** `done` (2026-11-17; **AC-13 подтверждён владельцем 2026-11-17**, M47 закрыт)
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

## Чек-лист

- [x] AC-1: `rememberModalBottomSheetState(skipPartiallyExpanded = true)` →
      `ModalBottomSheet(sheetState = sheetState)`; контент `fillMaxHeight()`
      (визуально: sheet от верха экрана, видны все 16 команд).
- [x] AC-2: `LazyColumn(Modifier.weight(1f))` вместо `heightIn(max = 360.dp)`;
      при открытой клавиатуре видно 7 пунктов над IME, скролл работает
      (light+dark скриншоты ниже).
- [x] AC-3: теги/автофокус/fuzzy/приватность не тронуты;
      `:app:testDebugUnitTest` 548/548; instrumented OutlineScreenTest +
      AgendaScreenTest 94/94; Maestro 00/39a/39b/39c 4/4.

Артефакты visual sanity (emulator-5554, 1080×2400, клавиатура открыта):

- `.maestro/out/20261117-220405/t229-palette-keyboard-light.png`
- `.maestro/out/20261117-220405/t229-palette-keyboard-dark.png`
- `.maestro/out/20261117-220405/t229-palette-dark-nokbd.png` (клавиатура
  скрыта — sheet на всю высоту)
- `uiautomator dump`:
  `.maestro/out/20261117-220405/t229-dump-light-keyboard.xml`
  (поле `mx-input` [42,263][1038,431], drag handle sheet [498,194][582,205],
  пункты с y=479; полоса-ручка outline [0,2263][1080,2337] — под sheet).

## История

| Дата | Что |
|---|---|
| 2026-11-17 | Создано (dogfood-замечание владельца: мало места при клавиатуре) |
| 2026-11-17 | Реализовано. Круги: 1; executor flash. Файлы: `MxPaletteSheet.kt` (skipPartiallyExpanded + fillMaxHeight + weight(1f)); `OutlineScreenTest.kt` (освежены комментарии про 360 dp, логика T-213 без правок); `.maestro/39c_mx_gestures.yaml` (закрытие палитры agenda: полный sheet закрывает scrim, «тап вне» заменён свайпом вниз, трассировка обновлена). Проверки: `:app:testDebugUnitTest` 548/548, `:app:assembleDebug` PASS, instrumented OutlineScreenTest+AgendaScreenTest 94/94, Maestro `--only 00,39a,39b,39c` 4/4 (первый прогон 39c FAIL: «тап вне» попадал в список → org-capture; фикс флоу в том же круге), visual sanity light+dark с клавиатурой + uiautomator dump. Отклонения: (1) правка флоу 39c — 4-й файл: без неё шаг «тап вне» невозможен при полном sheet (принято ревью); (2) `CHANGELOG.md` — строка в «Changed» (принято; зона docs уточнена в executor.md). Ревью primary: diff по контракту, скриншот с клавиатурой проверен (7 пунктов над IME, dark читается); статус/хвост файла нормализованы primary. Память free 74→68%, тёплый контур сохранён. Деплой — реестр |