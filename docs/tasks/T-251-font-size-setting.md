# T-251: Настройка размера шрифта XS/S/M/L (M57)

- **ID:** T-251
- **Статус:** `todo`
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

## История

| Дата | Что |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted |
