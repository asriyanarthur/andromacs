# T-330: Редактор — адаптер key-событий в общий Keymap (этап 1)

- **ID:** T-330
- **Статус:** `todo`
- **Milestone:** M81
- **Связь со спецификацией:** [S-060](../specs/S-060-unified-input-layer.md)
  FR-7 (этап 1), S-047, S-059
- **Движок:** `нативно`

## Цель

`BasicTextField` редактора остаётся (IME-композиция, selection handles,
a11y); его key-события и вставленные символы идут через адаптер в общий
Keymap (режим EDITOR); таблица `EmacsKeys.kt` и собственный `MetaPrefix`
редактора уступают место биндингам Keymap. Заплатки `imeStaleSelection` и
эхо-защиты остаются (два писателя selection не устраняются — P-006 §3).

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt` —
  `onPreviewKeyEvent` (~:2406), `runEmacsKey` (~:2192), префикс `M-s`
  (~:2448), IME-путь `EmacsKey.insertedChar` (~:2589) — адаптер в Keymap;
  `BasicTextField` (поле `editor-text` ~:2750) остаётся;
- `app/src/main/java/com/example/andromacs/feature/editor/EmacsKeys.kt` —
  таблица переносится в биндинги Keymap (режим EDITOR) и удаляется
  (потребителей проверить grep; движения/`forChar` — в `:core:keys`/
  адаптер);
- `core/editor/` (`EmacsMotion` и пр.) — не меняется (ядро редактора уже
  JVM);
- тесты: `EditorScreenTest.kt`, `EmacsKeysTest` (JVM) — миграция;
- Запрещённые к правке: `imeStaleSelection`-механика и эхо-защиты,
  оконный рендер (ADR-0020), `core/editor/*`.

## Контракт

1. Состав команд редактора не сужается: S-047 (движение/строки),
  S-059 (C-SPC/M-w/C-y/M-y), isearch, `C-l`, `M-x` (режим EDITOR — 33
  команды реестра), `M-s o`; источник — hardware и IME.
2. Адаптер: key-события и `insertedChar` нормализуются в `KeyInput` (общий
   путь с read-only поверхностями); поведение текстовых правок — как
   сейчас (перехват команд до вставки).
3. Префикс `M-s` — через Keymap (семантика T-313: не перехватывается в
   полях панелей, панель сбрасывает).
4. `M-x` по `Alt+x` не вставляет `x` (инвариант S-058 FR-4).

## AC

- AC-1: все команды S-047/S-059 работают через Keymap с аппаратной и
  экранной клавиатуры; состав M-x EDITOR не изменился (тест реестра).
- AC-2: `EmacsKeys.kt` удалён (или указан осознанный остаток с причиной);
  редактор не имеет второго канала команд вне Keymap.
- AC-3: `EditorScreenTest`/JVM-тесты клавиш зелёные (миграция на общий
  путь); `:app` unit зелёный; visual sanity.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest :core:editor:test
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
scripts/visual-sanity.sh
```

## Dogfood

- Сводный чек-лист T-331 (редактор: движение, mark/yank, isearch, `M-s o`,
  набор текста не пострадал).

## Запреты

- Не трогать `imeStaleSelection`/эхо-защиты, оконный рендер, `core/editor`.
- Не начинать этап 2 (набор через свой InputConnection) — P-006 §7.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: `onPreviewKeyEvent` на Column + `runEmacsKey`, собственный `MetaPrefix`, IME-путь `insertedChar`. |
