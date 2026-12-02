# T-278: Редактор: повторный вход теряет активное сужение (S-017, регресс T-238)

- **ID:** T-278
- **Статус:** `done`
- **Milestone / связь:** сопровождение / S-017 FR-3 (narrow → edit), регресс T-238
- **Движок:** `Rust/нативно` (состояние VM; Emacs не участвует).

## Цель

Нажатие «Редактировать» при активном фокусе в outline должно открывать
редактор сужённым на это поддерево **при каждом входе**, а не только при
первой загрузке буфера. Сейчас живой буфер (S-041/T-238) переиспользуется
без пере-применения фокуса из `NarrowingSession`, поэтому после первого
визита в редактор последующий фокус в outline игнорируется — сужение
выглядит сброшенным.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt` —
  `loadOnEnter()`: применять текущий фокус сессии к уже загруженному буферу
  (и к dirty-буферу), обновляя `_narrowing` и границы оконного контроллера.
  Не перечитывать файл и не трогать dirty-правки/undo (T-238 сохраняется).
- `app/src/test/java/com/example/andromacs/feature/editor/EditorViewModelTest.kt` —
  регресс-тесты повторного входа.
- `.maestro/107_narrow_reentry.yaml` — E2E: первый вход без сужения → back →
  фокус в outline → повторный вход сужён.
- `docs/tasks/T-278-editor-reentry-narrowing.md` — эта задача.
- Запрещено: менять `NarrowingSession`, `OutlineViewModel`, навигацию,
  save-pipeline, поведение первого входа и `showWholeFile`.

## AC

- AC-1: буфер уже загружен (clean), фокус появился/сменился в outline после
  загрузки → `loadOnEnter()` применяет фокус: `narrowingState.window` = диапазон
  поддерева, `title` = заголовок; повторной загрузки файла нет.
- AC-2: фокус снят в outline (widen), буфер уже загружен → повторный вход
  показывает весь файл (banner снят).
- AC-3: dirty-буфер, тот же фокус → локальное окно, выросшее от правок, не
  сжимается к устаревшему `focusRange` сессии (правки не теряются);
  смена фокуса на другое поддерево применяется с существующей валидацией
  диапазона (`looksLikeFocusHeadline`, иначе весь файл + `focusLost`).
- AC-4: `:app:testDebugUnitTest --tests '*EditorViewModel*'` — зелёный.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest --tests '*EditorViewModel*'
.maestro/run.sh --only 00,107 --keep-emulator
```

## Запреты

- Не трогать файлы вне списка; не менять семантику S-017/T-238.
- Не коммитить без зелёных тестов; STATE/BACKLOG/CHANGELOG — primary.

## История

| Дата | Что |
|---|---|
| 2026-12-02 | Создано (primary): диагностика регресса повторного входа |
| 2026-12-02 | Круг 1 (primary, DeepSeek V4.1 Flash): реализовано, тесты и Maestro 00/107 — PASS; статус `done` |

## Результат (круг 1)

**Root cause.** T-238 заменил вход в редактор с `load()` на `loadOnEnter()`:
живой чистый буфер при неизменной ревизии переиспользуется без перечитывания.
Но `_narrowing` разрешалось из `NarrowingSession` только внутри `load()`
(первая загрузка). На повторном входе редактор оставался с прежним — часто
whole-file — диапазоном и не видел фокус, выбранный в outline после первого
визита. До T-238 каждый вход вызывал `load()` и пере-применял фокус.

**Fix.** `loadOnEnter()` теперь на каждом входе вызывает
`applySessionNarrowing()`: фокус из сессии применяется к живому буферу без
перечитывания файла; для того же поддерева локальное окно (выросшее от
dirty-правок) сохраняется, смена фокуса/снятие — пере-разрешается штатным
`resolveNarrowing` (с валидацией «строка похожа на заголовок»), окно
оконного режима получает новые `outerBounds`. Undo/dirty/save-pipeline не
затронуты.

**Проверки.** `EditorViewModelTest`: 68/0 (4 новых регресс-теста: clean
re-entry, widen, dirty-same-focus, windowed re-entry). Maestro
`--only 00,107`: 2/2 PASS (новый флоу 107 — первый вход без сужения → back →
фокус в outline → повторный вход сужён).

**Деплой.** Коммит `938445e`; APK — в реестре
[deployments](../history/deployments.md) (sha256 `ee3c4b0beaf9740a…`,
48 356 106 Б).
