# T-253: Widen сохраняет фокус задачи (якорь скролла) (M57)

- **ID:** T-253
- **Статус:** `done`
- **Milestone / связь:** M57 / S-043 FR-8 (пункт 8); amend S-019/S-012
- **Исполнитель:** executor (S: VM + тесты, жёсткий контракт, R-MODEL)
- **Движок:** `Rust/нативно` (состояния VM, Emacs не участвует).

## Цель

При снятии сужения («Показать весь файл» / M-x widen / долгий тап по
сфокусированному заголовку) полный список скроллится к текущей задаче,
а не уезжает к началу файла.

## Файлы

- `app/.../feature/outline/OutlineViewModel.kt` — `clearNarrowing()`
  (:887-892) и `toggleFocus` (:860-874): ДО сброса запомнить startLine
  сфокусированного заголовка; после сброса выставить `scrollTarget` на
  него (существующий one-shot эффект OutlineScreen.kt:731-739 сам
  проскроллит). Фильтр при widen сохранять (как toggleFocus :866-868).
  Если фокуса нет (чистый фильтр) — якорь на первую видимую строку
  (или не скроллить — исполнитель фиксирует решение).
- `app/src/test/.../outline/OutlineViewModelTest.kt` — JVM-тест: widen
  из сужения выставляет scrollTarget = startLine фокуса; toggleFocus-off
  тоже; повторный widen без фокуса не дёргает скролл.
- Запрещено: OutlineScreen scroll-эффекты (T-244 one-shot guards не
  менять), NarrowingSession-семантику, save-pipeline.

## AC

- AC-1: после widen выбранная задача видна (scrollTarget выставлен,
  JVM-тест); на эмуляторе visual: сужение → «Показать весь файл» →
  задача на экране (скриншот).
- AC-2: M-x widen и долгий тап-toggleFocus дают тот же якорь.
- AC-3: OutlineViewModelTest/OutlineViewModelBufferTest зелёные
  (reload-skip T-238 не сломан); OutlineScreenTest точечно зелёный.

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest
```

Эмулятор тёплый, не гасить.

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

**Сделано.** VM запоминает строку задачи ДО сброса сужения и выставляет
одноразовый якорь; экран прокидывает его в **существующий** one-shot
scroll-эффект.

- `OutlineViewModel.kt` — новое состояние `_scrollAnchor: MutableStateFlow<Int?>`
  (`val scrollAnchor`) + `consumeScrollAnchor()`:
  - `clearNarrowing()`: если сужение активно — якорь = `focus?.startLine`,
    иначе (чистый фильтр) `firstVisibleStartLine()` = startLine первой
    строки текущего узкого вида (S-043 §7: «якорь на первую видимую
    строку»); без активного сужения якорь не выставляется (widen — no-op,
    FR-T4).
  - `toggleFocus()` off-ветка: `_scrollAnchor = anchor.startLine` (та же
    строка, что и снятый фокус); фильтр по-прежнему сохраняется.
  - `firstVisibleStartLine()` — приватный helper, переиспользует
    `visibleRows(state, narrowing, folding)` (тот же pipeline, что у
    `rows`), чтобы не зависеть от `WhileSubscribed`-эмиссии.
- `OutlineScreen.kt` (`OutlineRoute`) — `collectAsState` якоря +
  `LaunchedEffect`: `scrollTarget = line` и сразу `consumeScrollAnchor()`.
  Дальше работает **неизменённый** one-shot эффект
  `OutlineContent` (:732-739) и его T-244-guard — scroll-эффекты экрана
  не тронуты.
- Семантика `NarrowingSession`, save-pipeline, `rows` — без изменений.

**Решения (зафиксировано).**
1. Якорь без фокуса: **первая видимая строка** (S-043 §7), а не «не
   скроллить»: чистый фильтр тоже меняет состав списка, и удержание
   прежнего индекса LazyList уводит к началу файла.
2. Повторный widen без сужения — якорь **не** выставляется (нет что
   сбрасывать), т.е. скролл не дёргается.
3. Якорь одноразовый (`consumeScrollAnchor` в экране): повторный вход в
   экран не переигрывает старый якорь и не перебивает сохранённую
   scroll-позицию буфера (T-238).
4. Известное ограничение (не баг): эффект экрана дедуплицирует цели по
   `Int` (`appliedScrollTarget`); повторный widen на **ту же** строку не
   делает второй анимации — строка уже на этом месте.

**Файлы (3, +140/−0):**
- `app/.../feature/outline/OutlineViewModel.kt` (+38) — якорь + helper.
- `app/.../feature/outline/OutlineScreen.kt` (+12) — pipe якоря в scrollTarget.
- `app/src/test/.../outline/OutlineViewModelTest.kt` (+90) — 5 тестов якоря.

**Тесты.**
- JVM `:app:testDebugUnitTest` — **861 тест, 0 failures** (весь модуль);
  `OutlineViewModelTest` 85/85, в нём новые: `clearNarrowing anchors the
  scroll on the focused headline`, `toggleFocus off anchors the scroll on
  the unfocused headline`, `filter-only widen anchors the scroll on the
  first visible row`, `repeated widen without a narrowing does not move the
  scroll`, `consumeScrollAnchor clears the applied anchor`;
  `OutlineViewModelBufferTest` (reload-skip T-238) зелёный.
- Instrumented `OutlineScreenTest` — **73/73 PASS** (общий прогон с
  `FileDrawerTest`; scroll-эффекты/T-244-guards не сломаны).

**Visual sanity на эмуляторе (emulator-5554, portrait 411 dp).**
`large-edit.org` → скролл вглубь → долгий тап по `*** DONE Subtask 2.3.1`:
баннер «Фокус: Subtask 2.3.1» (сужение), затем тап «Показать весь файл» →
полный список открывается **на Subtask 2.3.1** (`outline-body-73` — первая
строка вьюпорта). До правки LazyList-индекс узкого списка (2 строки)
зажимался при widen к началу файла — то есть AC-1 подтверждён визуально.
Скриншоты: `/tmp/t253c.png` (сужение), `/tmp/t253e.png` (после widen).

**Отклонения.** Нет. `AC-2` (M-x widen ≡ долгий тап) подтверждён на уровне
единого пути: и баннер, и M-x `widen` (`MxCommands.WIDEN` →
`onClearNarrowing` → `viewModel::clearNarrowing`), и off-ветка
`toggleFocus` выставляют один и тот же якорь (JVM-тесты).

**План коммитов (исполнит primary):**
1. `feat(outline): keep the task on widen with a scroll anchor (S-043 FR-8, T-253)` —
   `OutlineViewModel.kt`, `OutlineScreen.kt`.
2. `test(outline): cover the widen scroll anchor (T-253)` —
   `OutlineViewModelTest.kt`.

**Окружение:** `memory_pressure -Q` free **44 %**; эмулятор и Gradle-демоны
оставлены тёплыми. Ориентация устройства — portrait (`user_rotation=0`).
