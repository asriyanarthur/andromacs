# T-326: Ядро ввода `:core:keys` — KeyInput, машина модификаторов, раскладки, Keymap

- **ID:** T-326
- **Статус:** `done` (2026-12-08 — закрыт вместе с M81: ревью пакета
  0 blocker/0 major, dogfood гейта T-331 п.1–7 подтверждён владельцем)
- **Milestone:** M81
- **Связь со спецификацией:** [S-060](../specs/S-060-unified-input-layer.md)
  FR-2/FR-3/FR-4/FR-5
- **Движок:** `нативно` — чистый JVM-код без Android/Compose

## Цель

Новый Gradle-модуль `:core:keys` (kotlin.jvm, образец ADR-0009): единый
нормализатор `KeyInput`, машина модификаторов (хорды), таблица раскладок
ЙЦУКЕН→QWERTY и `Keymap` с режимами/наследованием/префиксами. Фундамент
для KeyHostView (T-327) и миграций (T-328…T-330).

## Файлы

- `settings.gradle.kts` — включить `:core:keys`;
- `core/keys/build.gradle.kts` (новый, по образцу `core/editor`/`core/logging`);
- `core/keys/src/main/java/com/example/andromacs/core/keys/`:
  `Keys.kt` — свой `KeyCode`-перечисление (без Compose `Key`);
  `KeyInput.kt` — `data class KeyInput(key, char, ctrl, alt, shift)`;
  `KeyNormalizer.kt` — fromKeyEvent/fromCommit/fromDelete/fromContextMenuAction;
  `ModifierMachine.kt` — окна DOWN→коммит→UP, автоповтор, «залипание»;
  `Layouts.kt` — полный алфавит ЙЦУКЕН→QWERTY;
  `Keymap.kt` — режимы (`Mode`), наследование, `bind(chord, command)`,
  `resolve`, префиксные карты `C-x`/`M-s` (таймаут 2 с, `C-g`).
- Запрещённые к правке: существующие таблицы `EmacsScreenKey.kt`,
  `ListCursor.kt` (`ListKey`), `AgendaKeys.kt`, `EmacsKeys.kt` — не удаляются
  здесь (замена — в T-328/T-329/T-330); `core/`-модули не трогать.

## Контракт

1. Модуль без Android-зависимостей; свой `KeyCode` вместо Compose `Key` —
   адаптация Android→KeyCode в T-327 (`:app`).
2. `KeyInput` — единица ввода; нормализатор покрывает четыре источника
   (key-событие, `commitText`, `deleteSurroundingText`,
   `performContextMenuAction`) — дизайн по вердиктам спайка T-325
   (порядок событий UK, OQ-S060-1/3).
3. Машина модификаторов: коммит в окне DOWN/UP — хорда; автоповтор не
   плодит команды; быстрый набор не оставляет модификатор активным.
4. Keymap: имена команд = реестр M-x (`MxCommands.kt`, S-049) — совпадение
   идентификаторов проверяется тестом `:app` (или дубликатом констант —
   выбрать при реализации, не меняя реестр).
5. Состав биндингов: режимы AGENDA/OUTLINE/OCCUR/CLOCKTABLE/SEARCH/VERSION/
   EDITOR/PANEL; общий родитель — страницы, `C-g`, isearch, `M-x` (FR S-058);
   префиксы `C-x`/`M-s` с поглощением «undefined key» (семантика T-313).

## AC

- AC-1: JVM-тесты `:core:keys`: нормализатор (все 4 источника), машина
  модификаторов (окно, граница окна, автоповтор, залипание), раскладка
  (полный алфавит, взаимно однозначно), Keymap (режимы, наследование,
  префиксы, таймаут 2 с, отмена). **Выполнено** — 33/33:
  `KeyNormalizerTest` 10 (в т.ч. форма хорды из журнала владельца:
  Ctrl DOWN → `commitText[а]` → Ctrl UP), `KeymapTest` 11 (в т.ч.
  `м`+Ctrl = C-v, `ч`+Alt = M-x по ЙЦУКЕН), `LayoutsTest` 6 (позиции
  спайка: `а`→F, `и`→B, `ч`→X, `з`→P), `ModifierMachineTest` 6.
- AC-2: `./gradlew :core:keys:test` зелёный; `check.sh` не сломан
  (`:app:testDebugUnitTest` — зелёный, 0 падений). **Выполнено.**
- AC-3: имена команд совпадают с реестром M-x (тест
  `KeymapRegistryNamesTest` в `:app`: `isearch-forward`, `occur`).
  **Выполнено** (1/1).
- AC-4: модуль собирается без Android SDK-зависимостей (kotlin.jvm).
  **Выполнено.**

## Проверки

```bash
. scripts/env.sh
./gradlew :core:keys:test
./gradlew :app:testDebugUnitTest   # не сломан
```

Instrumented — не применимо (чистое ядро; интеграция — T-327).

## Dogfood

- Не применимо (ядро без UI; проверяется тестами и в T-327+).

## Запреты

- Не трогать существующие таблицы клавиш и `MxCommands.REGISTRY`
  (только читать/сверять).
- Не добавлять зависимости; не менять ADR-0009-паттерн модуля.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: `core/`-модули kotlin.jvm (ADR-0009), клавиатурная логика сейчас целиком в `:app`. |
| 2026-12-07 | Круг 1: модуль `:core:keys` (`settings.gradle.kts`, `build.gradle.kts` по образцу ADR-0009) — `KeyCode`/`Mods`/`KeyInput`/`RawEvent`, `ModifierMachine` (окно Ctrl/Alt/Meta; Shift не отслеживаем — регистр коммита), `KeyNormalizer` (4 канала; команда на DOWN; коммит получает окно+регистр), `Layouts` (полный ЙЦУКЕН→QWERTY), `Keymap` (Chord/KeyMode/PrefixMap/PendingPrefix, `Keymaps.root()` = страницы/isearch/C-g/M-x + префиксы `C-x`/`M-s` c таймаутом 2000 мс включительно и глобальным C-g) + `Keymaps.mode(...)` для миграций. Тесты: 33/33 JVM + `KeymapRegistryNamesTest` в `:app` (сверка `isearch-forward`/`occur` с реестром M-x). `:app:testDebugUnitTest` — 0 падений. Режимы (свои биндинги поверх root) наполняют T-328…T-330. Круги: 1. Модель: primary (glm-5.3). |
