# T-251: Настройка размера шрифта XS/S/M/L (M57)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-251
- **Статус:** `done`
- **Milestone / связь:** M57 / S-043 FR-1 (пункт 1), OQ-S043-9 закрыт дефолтом
- **Исполнитель:** executor-pro (M: settings-инфраструктура + Theme + экран)
- **Движок:** `не применимо` (UI).

## Цель

Настройка «Размер шрифта»: очень маленький / маленький / средний / большой
(XS/S/M/L = 0.8/0.9/1.0/1.2 от M3-базы), действует на всё UI сразу,
переживает смерть процесса. M = текущий вид 1:1.

## Файлы

- `core/settings/FolderSettings.kt` / `FolderSettingsRepository.kt` /
  `DataStoreFolderSettingsRepository.kt` — ключ `font_size` (enum,
  дефолт M), по образцу `todo_keywords` (:112-131).
- `app/.../ui/theme/Theme.kt` (:34-37) — кастомная Typography: масштаб
  M3-базы (bodyLarge 16 / bodyMedium 14 / bodySmall 12 / titleSmall 14 /
  titleLarge 22 и пр.) коэффициентом размера; читать настройку
  (collectAsState из репозитория, как другие настройки).
- `app/.../feature/settings/SettingsScreen.kt` + `SettingsViewModel.kt` —
  секция «Внешний вид»: 4 пункта выбора (testTag `settings-font-size-$size`),
  применение сразу.
- Тесты: JVM settings-репозиторий (ключ/дефолт/персист), Typography-масштаб
  (чистая функция масштаба — вынести для тестируемости), instrumented
  SettingsScreen (выбор применяется).
- Запрещено: AppMono/шрифты-файлы, OrgFaces (цвет/вес), editor/outline/
  agenda-код (размеры наследуются из Typography; editor lineHeight
  измеряется из layout — адаптируется сам).

## AC

- AC-1: 4 размера применяются ко всем экранам без перезапуска; M =
  текущие размеры 1:1 (JVM-тест масштаба).
- AC-2: настройка персистится (DataStore) и восстанавливается после
  смерти процесса.
- AC-3: JVM затронутых модулей + instrumented SettingsScreen зелёные;
  visual sanity light+dark (XS и L на agenda/outline/editor — читаемо).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:settings:test :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.settings.SettingsScreenTest
```

(Если SettingsScreenTest нет — создать минимальный или проверить
существующий instrumented-класс настроек; уточнить по дереву.)
Эмулятор тёплый, не гасить. Замедления — фиксировать, не оптимизировать.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## Результат круга 1 (2026-11-24, executor-pro qwen4-max-preview)

**Круги: 1; executor-pro qwen4-max-preview.**

### Что сделано

- `core/settings/FontSize.kt` (новый) — enum XS/S/M/L: `storageName`
  (xs/s/m/l), `scale` (0.8/0.9/1.0/1.2, дефолт OQ-S043-9),
  `fromStorageName` с fallback на M для отсутствующего/чужого значения.
- `FolderSettings.fontSize` (дефолт M); `FolderSettingsRepository.writeFontSize`;
  DataStore-ключ `font_size` (String): чтение через `fromStorageName`,
  запись M удаляет ключ (паттерн `todo_keywords`).
- `ui/theme/FontScale.kt` (новый) — чистая `scaledTypography(base, scale)`:
  множит fontSize/lineHeight всех 15 M3-стилей (только sp-единицы,
  unspecified остаётся unspecified); семейство/вес/letterSpacing не трогает.
- `Theme.kt` — параметр `fontSize: FontSize = M`, `remember(fontSize)`
  строит Typography и передаёт в MaterialTheme. AppMono/OrgFaces не тронуты.
- `AppContainer.fontSizeChanges` (Flow из DataStore, distinctUntilChanged) +
  `MainActivity` `collectAsState(initial = M)` → тема применяется сразу.
- `SettingsViewModel` — `fontSize` в UiState, загрузка из репозитория,
  `onFontSizeChange`: мгновенная запись, откат при ошибке, AppLog
  `ui.settings.font_size`; повторный выбор того же размера не пишет.
- `SettingsScreen` — секция «Внешний вид» (первая): 4 radio-строки
  `selectable(role = RadioButton)` с testTag `settings-font-size-{xs,s,m,l}`,
  подписи «Очень маленький/Маленький/Средний/Большой», подсказка
  «Применяется сразу ко всем экранам.»; 7 строк в strings.xml.
- Тесты JVM (новые): `FontSizeTest` (3), `FontScaleTest` (5, в т.ч.
  M == база 1:1 и guard базовых размеров M3); расширены
  `FolderSettingsTest` (+1), `DataStoreFolderSettingsRepositoryTest` (+2:
  round-trip всех размеров + fallback чужого значения), `SettingsViewModelTest`
  (+2: загрузка/дефолт, мгновенная запись без дублей). 8 тест-фейков
  репозитория получили минимальный override `writeFontSize` (требование
  компиляции после добавления метода в интерфейс).
- Instrumented `SettingsScreenTest` (+4): 4 пункта видны; тап передаёт
  выбор; сохранённый размер отмечен selected; тема живьём масштабирует
  текст (XS→L, bounds растут). 3 существующих теста получили
  `performScrollTo()` — секция «Внешний вид» сдвинула блок Emacs ниже
  первого экрана (без прокрутки ассерты видимости падали).
- Maestro 86/87/88: `extendedWaitUntil visible "Emacs-движок"` заменён на
  `scrollUntilVisible id emacs-enabled DOWN` — блок Emacs теперь ниже
  первого экрана (замер на эмуляторе: заголовок y≈2168 px при M, тумблер
  за краем 2400 px). Остальные шаги не менялись. Флоу 65/60 проверены
  замером bounds — их цели видимы без прокрутки (y≈1473/899), правки не нужны.

### Тесты (числа)

- JVM: `:app:testDebugUnitTest` — **861 тест, 0 failures, 0 errors,
  0 skipped** (зелёный прогон всего `:app`, включая 13 новых JVM-тестов
  T-251; в дереве на момент прогона были и изменения T-252/T-253
  параллельного executor'а — его OutlineViewModelTest/DrawerHostTest
  тоже зелёные). `:core:settings:test` не запускался: такого Gradle-модуля
  нет (см. отклонения).
- Instrumented: `:app:connectedDebugAndroidTest
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.settings.SettingsScreenTest`
  — **10 тестов, 0 failures** (6 существующих + 4 новых), эмулятор
  emulator-5554 (тёплый, не гасился).
- Visual sanity: 16 скриншотов (XS и L × agenda/outline/editor ×
  light/dark + экран настроек + персист после force-stop), все прочитаны:
  фон light/dark корректный, текст читаем на обоих размерах, цвета/веса
  org-faces не изменились, editor lineHeight адаптировался (переносы
  строк на L). Снимки: temp-каталог сессии `t251-shots/`.

### Самопроверка по AC

- **AC-1** (4 размера сразу, M 1:1): JVM `FontScaleTest.M scale keeps the
  base typography 1 to 1` (равенство Typography), `every style fontSize
  and lineHeight are multiplied` (15 стилей × XS/S/L), `the M3 base sizes
  are the expected ones`; instrumented `themeFontSize_rescalesRenderedTextLive`
  (смена XS→L без пересоздания экрана, bounds текста растут); visual —
  тап размера в настройках → «Назад» → экран уже масштабирован (без
  перезапуска), XS/L на agenda/outline/editor в обеих темах.
- **AC-2** (персист): JVM `font size defaults to M and round-trips every
  size` + `an unknown stored font size falls back to M` (реальный
  DataStore-файл); visual — снимок 08: L пережил `am force-stop` +
  повторный запуск; на устройстве после возврата к M ключ `font_size`
  отсутствует (проверено `run-as … cat settings.preferences_pb`).
- **AC-3** (зелёные тесты + visual): числа выше; 16/16 снимков проверены.

### Отклонения и решения (спорное решено сам, вопросов не задавал)

1. **`:core:settings` — не Gradle-модуль.** Настройки живут в пакете
   `com.example.andromacs.core.settings` внутри `:app` (модуль
   `core/settings` в settings.gradle.kts отсутствует). JVM-проверка
   выполнена через `:app:testDebugUnitTest` — он покрывает эти тесты.
2. **Проводка темы:** добавлены `AppContainer.fontSizeChanges` +
   `collectAsState` в MainActivity (в списке файлов задачи не значились,
   но требуются формулировкой «collectAsState из репозитория»).
3. **letterSpacing не масштабируется** (только fontSize/lineHeight,
   sp-единицы): дефолты M3 ≤0.5 sp, визуально пренебрежимо; остальные
   атрибуты стилей сохраняются 1:1.
4. **writeFontSize(M) удаляет ключ** — паттерн дефолта `todo_keywords`.
5. **3 существующих instrumented-теста** правлены только добавлением
   `performScrollTo()` (следствие новой секции, не environmental).
6. **Флоу 86/87/88** обновлены в рамках задачи (быстрый режим, docs/15
   § «Режимы» п.4); сьют не гонялся. Трассировка (R-TRACE) изменённого
   шага: повестка → свайп → drawer → «Настройки» → экран настроек,
   скролл 0, блок Emacs ниже первого экрана → `scrollUntilVisible
   (emacs-enabled, DOWN)` доводит тумблер до 100% видимости (скролл
   ≈200–700 px в зависимости от размера шрифта) → далее шаги без
   изменений: тап тумблера (86) / runFlow по checked (87/88), геометрия
   НИЖЕ тумблера не менялась — фиксированный swipe 1800→900 и ожидания
   статуса работают как раньше.
7. **Environmental (testing-flaky п.15):** первые два connected-прогона
   пересеклись с параллельным батчем T-252/T-253 (install/перезапись
   результатов, чужой DrawerOrientationTest в логах) — код не правился,
   повтор в тихом окне (ожидание отсутствия andromacs-сборок и
   instrumentation на устройстве) → 10/10. Перед visual sanity пакет
   оказался удалён параллельной активностью — APK переустановлен
   (install -r + ожидание commit пакета), папка SAF выбрана заново по
   паттерну флоу 00; фикстуры на /sdcard уцелели.
8. **Замедлений не замечено** (перф не оптимизировался): смена размера —
   одна рекомпозиция темы; сборка/прогоны в обычном темпе тёплого контура.
9. Косметика на L (не баг): заголовок редактора и длинные строки agenda
   эллипсизируются («age…», «Задача без времен…») — существующее
   поведение при нехватке ширины.

### План коммитов (для primary)

1. `feat(settings): настройка размера шрифта XS/S/M/L (T-251, S-043 FR-1)`
   — core/settings (FontSize, ключ, репозиторий), FontScale/Theme,
   AppContainer/MainActivity, SettingsScreen/ViewModel, strings, все
   JVM/instrumented-тесты и фейки.
2. `test(e2e): флоу 86/87/88 — прокрутка к блоку Emacs после секции «Внешний вид» (T-251)`
   — 3 yaml.

### Память

`memory_pressure -Q`: free 39% до connected-прогонов, 38% после visual
sanity. Демоны и эмулятор не останавливались (тёплый контур milestone).

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
| 2026-11-24 | Круг 1 (executor-pro qwen4-max-preview): реализация, JVM 861/0, instrumented 10/0, visual 16/16; статус done |
| 2026-12-01 | M57 закрыт: «принимаю» владельца — архив [M57](../history/milestones/M57.md) |
