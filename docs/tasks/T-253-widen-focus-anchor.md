# T-253: Widen сохраняет фокус задачи (якорь скролла) (M57)

- **ID:** T-253
- **Статус:** `todo`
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
