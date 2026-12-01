# T-252: Landscape — левая панель всегда модальная (M57)

- **ID:** T-252
- **Статус:** `done`
- **Milestone / связь:** M57 / S-043 FR-2 (пункт 2), OQ-S043-10 закрыт
  дефолтом; amend S-020 FR-A6/OQ-038
- **Исполнитель:** executor (S: ≤3 файлов, жёсткий контракт, R-MODEL)
- **Движок:** `не применимо`.

## Цель

Permanent-drawer только при `screenWidthDp >= 840 && orientation ==
portrait`. Landscape (телефон И планшет) — modal, как portrait:
гамбургер/свайп открывают, Back/тап мимо закрывают.

## Файлы

- `app/.../ui/navigation/DrawerHost.kt` (:13-18) — `isExpandedDrawer()`:
  добавить условие `LocalConfiguration.current.orientation ==
  Configuration.ORIENTATION_PORTRAIT`.
- `app/.../ui/navigation/AppRoot.kt` (:208, :270-271) — expandedDrawer
  hoisted: убедиться, что пересчитывается при повороте (recomposition
  по LocalConfiguration); гамбургеры onOpenDrawer != null в landscape.
- Тесты: JVM/Robolectric условие (portrait 840+ → expanded; landscape
  840+ → modal; portrait <840 → modal) — если условие чистое, вынести
  функцию; instrumented: поворот эмулятора (`adb shell settings put
  system accelerometer_rotation 0; content insert --uri
  content://settings/system --bind name:s:user_rotation --bind value:i:1`
  или `cmd window` — исполнитель выбирает) → панель модальная.
- Запрещено: RightDrawerHost, жесты, навигацию/BackRouting не менять.

## AC

- AC-1: landscape ≥840 dp — modal-панель (открытие ☰/свайпом, закрытие
  Back/тапом мимо); portrait ≥840 dp — permanent как раньше.
- AC-2: поворот туда-обратно не ломает состояние drawer/экранов.
- AC-3: затронутые тесты зелёные; visual sanity (landscape: панель
  открывается/закрывается).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутый drawer-класс, уточнить по дереву>
```

Эмулятор тёплый, не гасить. После проверки вернуть ориентацию portrait.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
| 2026-11-24 | Круг 1 (executor flash): реализовано, тесты зелёные, статус `done` |
| 2026-12-01 | M57 закрыт: «принимаю» владельца — архив [M57](../history/milestones/M57.md) |

## Результат (круг 1, executor flash)

**Сделано.** Permanent-drawer — только expanded-width **в portrait**;
любой landscape (телефон и планшет) — modal.

- `DrawerHost.kt`: правило вынесено в **чистую функцию**
  `isExpandedDrawer(widthDp: Int, orientation: Int)` =
  `orientation == Configuration.ORIENTATION_PORTRAIT && widthDp >=
  EXPANDED_DRAWER_MIN_WIDTH_DP`; `@Composable isExpandedDrawer()` читает
  `LocalConfiguration` и делегирует правилу (рекомпозиция по повороту —
  сама `LocalConfiguration`). KDoc `DrawerHost` обновлён (wide portrait).
- `AppRoot.kt` (:208): `expandedDrawer` по-прежнему hoisted и
  пересчитывается при повороте (чтение `LocalConfiguration` в теле
  `AppRoot`); добавлен комментарий контракта. `drawerOnOpen` =
  `if (expandedDrawer) null else openDrawer` ⇒ в landscape гамбургер
  возвращается, состояние drawer не переинтерпретируется (permanent →
  modal просто рендерит закрытый modal; `rememberDrawerState` не тронут).
- `RightDrawerHost`, жесты, навигация/`BackRouting`, `NavigationBackHandler`
  — без изменений.

**Файлы (4, +171/−5):**
- `app/.../ui/navigation/DrawerHost.kt` (+22/−5) — чистое правило + composable-обёртка.
- `app/.../ui/AppRoot.kt` (+4) — комментарий контракта (кода не менялось).
- `app/src/test/.../ui/navigation/DrawerHostTest.kt` (новый, 37 строк) — JVM-тест правила.
- `app/src/androidTest/.../ui/navigation/DrawerOrientationTest.kt` (новый, 108 строк) — instrumented: 4 кейса на реальном рендере.

**Тесты.**
- JVM `:app:testDebugUnitTest` — **861 тест, 0 failures** (весь модуль;
  из них `DrawerHostTest` 3/3: wide portrait → permanent, landscape 840+/
  891/1280 → modal, narrow portrait → modal).
- Instrumented `DrawerOrientationTest` — **4/4 PASS** (permanent в
  portrait 1000 dp; modal в landscape 1000 dp + открытие ☰; landscape-телефон
  891 dp → modal; узкий portrait 411 dp → modal). Кейс проверяет именно
  production-default `expanded = isExpandedDrawer()`; конфигурация
  подставляется через `LocalConfiguration` (детерминированно, без
  пересоздания Activity).
- Регресс затронутых drawer-классов: `FileDrawerTest` + `OutlineScreenTest`
  — **73/73 PASS** (общий прогон 7m).

**Visual sanity на эмуляторе (emulator-5554, 1080×2400 @420dpi ⇒ portrait
411 dp / landscape 914 dp — ровно баг-класс владельца).**
- Landscape (`user_rotation=1`, `dumpsys` → `w=914dp h=411dp … land`):
  outline `large-edit.org` открыт **без** постоянной панели, ☰ («Выбор
  файла») на месте; тап ☰ → панель выезжает **modal-листом** (ширина ~297 dp)
  со scrim поверх контента (скриншот `t252-landscape-drawer-open`); тап по
  scrim закрывает.
- Portrait ≥840 dp на телефоне недостижим (411 dp) — covered JVM-тестом +
  instrumented-кейсом `widePortrait_isPermanent`; отдельного планшетного AVD
  в контуре нет (честная граница проверки).
- Поворот туда-обратно: экран outline и открытый файл сохранились (AC-2).
- Ориентация возвращена в **portrait** (`user_rotation=0`,
  `accelerometer_rotation=0` — залочено для детерминизма следующих прогонов).

**Решения/отклонения.**
- Поворот проверялся **двумя путями**: (1) реальный `settings put
  system user_rotation` на установленном APK (визуал + `dumpsys`), (2) в
  instrumented-классе — подмена `LocalConfiguration` вместо пересоздания
  Activity: реальный поворот в тесте пересоздаёт Activity и теряет
  Compose-контент (нестабильно), а правило проверяется на production-хосте
  детерминированно. Отклонения от контракта задачи нет.
- Скриншоты визуальной проверки — `/tmp/t252-landscape-drawer-open.png`
  (в репозиторий не кладутся).

**План коммитов (исполняет primary):**
1. `fix(drawer): permanent drawer only on wide portrait (S-043 FR-2, T-252)` —
   `DrawerHost.kt`, `AppRoot.kt`.
2. `test(drawer): cover the portrait-only permanent rule (T-252)` —
   `DrawerHostTest.kt`, `DrawerOrientationTest.kt`.

**Окружение:** `memory_pressure -Q` free **44 %** (39 % до прогонов);
эмулятор и Gradle-демоны оставлены тёплыми (R-DEPLOY/RAM-политика).
