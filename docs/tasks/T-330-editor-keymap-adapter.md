# T-330: Редактор — адаптер key-событий в общий Keymap (этап 1)

- **ID:** T-330
- **Статус:** `done` (2026-12-08 — закрыт вместе с M81: dogfood п.4/п.5
  («работает теперь»/«ок»), ревью 0/0; хорды ЙЦУКЕН — этап 1, паритет)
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

- Сводный чек-лист [T-331 § Dogfood](T-331-m81-gate.md) п.4 (редактор:
  движение, mark/yank, isearch, `M-s o`, `M-x`, набор текста не пострадал) +
  п.5 (хорды ЙЦУКЕН). Деплой круга 1 — тот же список на свежей сборке.

## Запреты

- Не трогать `imeStaleSelection`/эхо-защиты, оконный рендер, `core/editor`.
- Не начинать этап 2 (набор через свой InputConnection) — P-006 §7.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по S-060 (P-006 фаза A, R-TASK). Разведка: `onPreviewKeyEvent` на Column + `runEmacsKey`, собственный `MetaPrefix`, IME-путь `insertedChar`. |
| 2026-12-07 | Разведка-вердикт (круг 1): редактор — НЕ KeyHostView-поверхность (FR-7): `BasicTextField` остаётся владельцем фокуса/InputConnection, контроллер `KeyHostController("editor", …)` используется ТОЛЬКО как конвейер (Keymap EDITOR + префикс M-s + тест-хук реестра; `view == null`), поэтому `panelKeysForward` редактору не нужен — его роль играет корневой preview (перехват C-s/C-r/C-g при открытой панели, как до миграции), а `releaseFocusForNavigation` тоже не нужен (нет host-View; вход в host-экраны берёт фокус сам, урок T-329 чинился на их стороне). Адаптер hardware: `event.nativeKeyEvent` → `AndroidKeys.toKeyCode/toMods` (тот же маппинг, что у KeyHostView) + второй резолв по `unicodeChar` (прежний fallback `forChar`); IME: `insertedChar` → `KeyInput.commit` только при взведённом префиксе M-s. Диспетчер — по имени команды (прежние logName; set-mark/kill-ring/yank — консты `MxCommands`, реестровый паритет). Осознанные изменения семантики (спека-консистентны, не сужение состава): 1) аккорды точные — `C-S-f`/`C-M-f` больше не псевдонимы `C-f` (модель Keymap FR-5, как во всех мигрированных поверхностях T-328/T-329); 2) Meta≠Alt (Meta-клавиатуры больше не читаются как M-); 3) `C-x` — префикс root (сценарий 4 спеки) — Compose-cut по Ctrl+X уходит (вырезание — тач-выделение); 4) `C-g` во время префикса — keyboard-quit (префикс обходит C-g, Keymap QUIT-исключение), прежде — «undefined key»; 5) вторая клавиша `M-s o` на ЙЦУКЕН (`щ`/коммит `щ`) теперь резолвится позицией → occur (FR-4), прежде поглощалась; 6) `M-s o`/`M-x` журналируются единообразно: occur — `ui.editor.emacs_key command=occur` (прежде не писался, FR-9), M-x — только `ui.mx.open` (дубль `emacs_key command=execute-extended-command` уходит, паритет повестки/outline). |
| 2026-12-07 | **Круг 1 реализован** (primary, glm-5.3#high): новый `EditorKeys.kt` (карта EDITOR + `motionFor` + `insertedChar`); `EmacsKeys.kt`/`MetaPrefix.kt` (и `EmacsKeysTest`/`MetaPrefixTest`) удалены; `KeyHostController.inject` возвращает `Resolution` + `injectConsuming` (потребление события адаптером); `EditorScreen`: контроллер как конвейер (registry install — FR-11), `runEditorCommand(name)` вместо `runEmacsKey(EmacsKey)`, preview: replace-ветка дословно → префикс M-s → голые клавиши → полный режим → экранные C-s/C-r/C-g при панели; IME-путь — `KeyInput.commit` при взведённом префиксе. Крайний случай по ходу (найден самопроверкой): незнакомый keyCode во время префикса — префикс умирает (паритет прежнего `take(null) → ABSORBED`). **Доказательства:** JVM `:app` 1264/0 (`EditorKeysTest` 24/24 — все прежние покрытия `EmacsKeysTest` мигрированы на resolve + M-s-префикс + ЙЦУКЕН-позиции); `:core:editor`/`:core:keys` зелёные; instrumented `EditorScreenTest` **85/85** (2 новых: хук `performKeyInput` исполняет команду; `C-g` во время префикса → keyboard-quit, повторный `o` — обычный ввод); M-x-реестр EDITOR 33 — `MxCommandsTest` не тронут, зелёный (AC-1). AC-2: `EmacsKeys.kt` удалён, второго канала команд нет (grep `runEmacsKey|EmacsKey` — пусто); остаток `MetaPrefix.kt` — удалён (потребителей не было). AC-3: unit/connected зелёные; visual sanity — артефакты light/dark + hierarchy собраны (`build/visual-sanity/`), UI-диффа в задаче нет (слой ввода без визуальных изменений); снимки не читались (модель сеанса без image-входа — осознанно, полный visual — на гейте T-331). Journal: `ui.editor.emacs_key` прежний формат (VM-путь не менялся); occur теперь пишется; M-x — `ui.mx.open screen=editor`. Прогон 2 круг не потребовался. Круги: 1 (модель — glm-5.3). |
