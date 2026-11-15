# T-201: Фикс устаревшего instrumented-теста `tappingRow_narrowsToThatHeadline`

- **ID:** T-201
- **Статус:** `done` (2026-11-15 — AC-1/AC-2 выполнены, компиляция
  androidTest зелёная; прогон `OutlineScreenTest` на эмуляторе — tester,
  гейт T-200)
- **Milestone:** M43
- **Связь со спецификацией:** S-036 (гейт T-200 AC-2), S-032 (модель жестов)

## Контекст

Гейт T-200: `:app:connectedDebugAndroidTest` — 101 pass / **1 fail** /
1 skip. Падает `OutlineScreenTest::tappingRow_narrowsToThatHeadline`:
`expected:<Fix the door handle> but was:<null>`.

Root-cause (отчёт tester'а, OUT_DIR `.maestro/out/20261115-194851`,
лог `/tmp/m43gates/connected.log:131`): тест написан в T-109 (S-019, короткий
тап = narrowing) и не обновлён в T-165 (S-032: короткий тап = меню строки,
долгий тап = narrowing, `combinedClickable.onClick = refileMenuOpen`).
Connected-сьют с M36 не перезапускался — падение всплыло только сейчас.
Продуктовый код M43 не виноват; остальные тесты outline (TC-7/TC-8,
`foldMenu_*`, `keybarDown_*`) зелёные.

## Описание работы

1. Файл: `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`,
   тест `tappingRow_narrowsToThatHeadline` (~строка 271): сейчас
   `composeRule.onNodeWithTag("outline-row-0").performClick()` и assert
   `focused?.title == "Fix the door handle"`.
2. Привести в соответствие с S-032 FR-C1: narrowing — **долгий тап**
   (`performTouchInput { longClick() }` по `outline-row-0`) ИЛИ короткий тап →
   меню → клик `outline-focus-0` (выбрать один вариант; предпочтительнее
   долгий тап — он проверяет именно жест из S-032; второй сценарий уже
   покрыт другими тестами меню).
3. Переименовать тест, если имя врёт (например
   `longTappingRow_narrowsToThatHeadline`), и обновить комментарий.
4. Проверка: компиляция `JAVA_HOME=/opt/homebrew/opt/openjdk@17
   ANDROID_HOME="$HOME/Library/Android/sdk" ./gradlew :app:compileDebugAndroidTestKotlin`.
   Прогон на эмуляторе — tester'ом после коммита (одиночный класс
   OutlineScreenTest).

## Acceptance criteria

- AC-1: тест соответствует S-032 (долгий тап → `onToggleFocus` с «Fix the
  door handle»); `compileDebugAndroidTestKotlin` зелёный.
- AC-2: Продуктовый код не изменён (diff — только androidTest-файл + этот
  task-файл + CHANGELOG при желании).
- AC-3: Прогон tester'ом: `OutlineScreenTest` на эмуляторе — 0 падений.

## Definition of done

- AC-1/AC-2 выполнены; обновлены этот файл (статус/история). Коммит делает
  primary после ревью: `test(outline): ...` (Conventional Commits). Прогон
  connected — tester (T-200).

## Необходимые тесты

- Обновлённый instrumented-кейс (прогон — tester, не executor).

## Риски

- `longClick()` в Compose-тестах требует точного жеста —
  `performTouchInput { longClick() }` стандартен и уже используется в
  instrumented-тестах repo (см. соседние тесты narrowing).

## Зависимости

- От: T-199; на: T-200 (закрытие гейта AC-2).

## Оценка сложности

S

## Затронутые файлы

- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `docs/tasks/T-201-stale-narrow-test.md`

## Запреты

- Не трогать main-исходники (`app/src/main`, `core/`).
- Не запускать эмулятор/instrumented/Maestro (только компиляция).
- НЕ коммитить. После компиляции остановить демоны Gradle.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) по отчёту tester'а T-200 |
| 2026-11-15 | Реализовано (executor). Вариант — **долгий тап** (предпочтительный по задаче): `tappingRow_narrowsToThatHeadline` → `longTappingRow_narrowsToThatHeadline`, `performClick()` по `outline-row-0` заменён на `performTouchInput { longClick() }` (+ импорты `longClick`/`performTouchInput`), комментарий ссылается на S-032 FR-C1 и гейт T-200. Паттерн взят из `AgendaScreenTest::longPress_reportsFileAndLine` (там `combinedClickable` уже проверяется `longClick`). Запасной вариант (короткий тап → `outline-focus-0`) не понадобился. AC-1/AC-2: `:app:compileDebugAndroidTestKotlin` — BUILD SUCCESSFUL, main/`core/` не тронуты. AC-3 (прогон на эмуляторе) — tester в T-200. |
