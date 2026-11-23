# T-252: Landscape — левая панель всегда модальная (M57)

- **ID:** T-252
- **Статус:** `todo`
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
