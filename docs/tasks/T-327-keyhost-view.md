# T-327: KeyHostView (Android) — хост ввода + тест-хук инъекции

- **ID:** T-327
- **Статус:** `in-progress` (реализация + JVM/instrumented тесты — 2026-12-07;
  ждёт ревью пакета M81 и подключения поверхностей в T-328/T-329/T-330)
- **Milestone:** M81
- **Связь со спецификацией:** [S-060](../specs/S-060-unified-input-layer.md)
  FR-1/FR-2/FR-9/FR-11
- **Движок:** `нативно` — Android-часть ввода

## Цель

`KeyHostView` — focusable `View` со своим `InputConnection`, все события в
нормализатор `:core:keys` (T-326); Compose-обёртка для экранов; тест-хук
инъекции `performKeyInput` для instrumented-тестов. Ветки с прототипа T-325
переносятся сюда как продукционный код (спайк — только справочник).

## Файлы

- `app/src/main/java/com/example/andromacs/ui/keys/KeyHostView.kt` (новый) —
  View + `onCreateInputConnection` (`commitText`,
  `deleteSurroundingText`, `performContextMenuAction`, `sendKeyEvent`),
  `onKeyDown`/`onKeyUp` → `KeyNormalizer`; `showKeyboard()` одним `show()`;
  `TYPE_NULL` — по OQ-S060-3;
- `app/src/main/java/com/example/andromacs/ui/keys/KeyHost.kt` (новый) —
  Compose-обёртка (`AndroidView`) + режимы Keymap, журнал
  `ui.<screen>.key command=<emacs-имя> source=hardware|ime`;
- `app/src/androidTest/java/com/example/andromacs/ui/keys/ScreenKeyTestSupport.kt`
  — переход на `performKeyInput(KeyInput)` (хук инъекции), `focusScreenKeys`
  умирает; сигнатуры обновить у вызывающих классов (см. T-329/T-330 — их
  миграция);
- Запрещённые к правке: `EmacsKeyboardHost.kt` (умирает в T-329),
  поверхности (T-328/T-329/T-330), диспетчер «Назад» (`BackDispatcher.kt`,
  `BackRouting.kt` — только читается).

## Контракт

1. События не зависят от источника: hardware key-события и IME-коммиты
   дают одинаковые `KeyInput` (проверяется тестом с инъекцией обоих).
2. Фокус на входе экрана без `show()`; подъём клавиатуры — один `show()`
   без циклов (вердикт спайка T-325).
3. Back не потребляется хостом (не focusable-Compose-корень; урок T-310 не
   применим к View — проверяется Back-гейтом в T-328/T-329).
4. Хук инъекции: `performKeyInput(KeyInput)` из instrumented-теста доходит
   до Keymap поверхности — замена `pressScreenKey`/`focusScreenKeys`.
5. Журнал прежнего формата (FR-9); команды — по резолву Keymap.

## AC

- AC-1: JVM `:core:keys` не сломан; новые тесты обёртки — зелёные.
  **Выполнено**: `AndroidKeysTest` 6/6 (маппинг, схлопывание модификаторов
  по сторонам, metaState-формы спайка 0x3000/0x12, контекстные действия);
  весь `:app:testDebugUnitTest` — 0 падений.
- AC-2: instrumented — инъекция `KeyInput` резолвится командой;
  hardware-путь (View.offerKeyEvent) и IME-путь (окно DOWN→коммит→UP,
  форма журнала владельца) дают тот же результат; панельный режим гасит
  всё, кроме экранных `C-s`/`C-r`/`C-g`; Back не потребляется.
  **Выполнено**: `KeyHostTest` 10/10 (эмулятор).
- AC-3: `:app:testDebugUnitTest` зелёный; затронутые instrumented классы
  зелёные (R-INSTR). **Выполнено** (`KeyHostTest` 10/10).
- AC-4: Существующие поверхности не меняются (диф только `ui/keys/` +
  тесты). **Выполнено**.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN новых тестов>
```

## Dogfood

- Не применимо (хост без поверхности; dogfood — с T-328/T-329, чек-лист
  T-331).

## Запреты

- Не мигрировать поверхности здесь (T-328/T-329/T-330).
- Не менять диспетчер «Назад» и `BackRouting`.
- Новых зависимостей нет.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Прототип и факты событий — из спайка T-325 (ветка-справочник). |
| 2026-12-07 | Круг 1 (`f0efa8e`): `AndroidKeys` (адаптер keyCode/metaState/context, формы из журнала владельца), `KeyHostView` (InputConnection: commit/delete/sendKeyEvent/context; Back не потребляется; TYPE_NULL не нужен — OQ-S060-3), `KeyHost`-обёртка (1 dp View, фокус на входе, журнал `ui.<screen>.key command/source`, режим PANEL при panelOwned, префиксы через `KeyHostController`), `KeyHostRegistry` + `performKeyInput`/`performCyrillicChord` в ScreenKeyTestSupport (старые хелперы не тронуты — умрут с T-329). Тесты: `AndroidKeysTest` 6/6 JVM; `KeyHostTest` 10/10 instrumented — в т.ч. путь окна `DOWN Ctrl → commitText[а] → UP` через настоящий View (форма спайка) и панельный гейт. Круги: 1. Модель: primary (glm-5.3). |
