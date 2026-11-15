# T-213: Фикс instrumented-падений гейта M45 — палитра M-x и SearchScreen IME

- **ID:** T-213
- **Статус:** `done` (2026-11-16 — правки только в androidTest; `:app:compileDebugAndroidTestKotlin` + `:app:testDebugUnitTest` зелёные; перепрогон connected — tester, T-211)
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (гейт T-211, AC-6)

## Контекст

Гейт T-211 (отчёт tester'а, OUT `.maestro/out/20261116-001544`; connected:
118 тестов, 4 падения, детерминированно при ретрае 3/3):

1. **3 падения — тесты палитры M-x** (`OutlineScreenTest`):
   `tappingTheMxBar_opensThePalette`, `headingCommandWithoutAFocus_waitsForARowAndRunsThere`,
   `systemBack_cancelsTheTapARowModeBeforeLeavingTheFile` —
   `TestTag='outline-mx-item-org-todo' is not displayed` / узла нет.
   Root-cause (tester): в `MxPaletteSheet` список `LazyColumn(heightIn(max=360.dp))`,
   элемент ~60 dp → компонуется ~6 первых; после T-210 `org-todo` стал 8-м
   в `HEADING` (добавлены org-deadline/org-schedule по id-порядку) и без
   скролла/фильтра не существует в дереве.
2. **1 падение — environmental** (`SearchScreenTest::typing_sendsQuery`):
   `expected:<door> but was:<>` — `performTextInput` не доставил текст.
   Модуль search не менялся с T-113; в гейте M44 (2026-11-15) тот же сьют
   был 107/0. Вероятно IME/фокус на headless-AVD.

## Описание работы

1. **Тесты палитры (основной фикс — ТОЛЬКО тесты):** в трёх кейсах перед
   кликом `outline-mx-item-org-todo` вводить запрос в `outline-mx-input`
   (например `composeRule.onNodeWithTag("outline-mx-input").performTextInput("todo")`),
   чтобы fuzzy-фильтр оставил org-todo первым/единственным — паттерн
   реального использования и устойчивость к порядку реестра. Альтернатива
   (если ввод в тесте капризен): `performScrollToNode(hasTestTag(...))` —
   но предпочтителен фильтр. main-код (`MxPaletteSheet`, `MxCommands`)
   НЕ менять.
2. **SearchScreenTest::typing_sendsQuery — стабилизировать:** посмотреть тест
   и SearchScreen (поле ввода, focus). Минимальные варианты: явный
   `performClick()` по полю перед `performTextInput`; или
   `performTextReplacement`; или `Espresso.closeSoftKeyboard()` перед ассертом,
   если доставка зависит от IME. Выбрать минимальный, объяснить в отчёте.
   Main-код search НЕ менять (падение environmental, не продуктовое).
3. Проверка: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk"
   ./gradlew :app:compileDebugAndroidTestKotlin :app:testDebugUnitTest` —
   зелёные. Прогон на эмуляторе — tester после коммита (T-211).
4. CHANGELOG не нужен (тесты); обновить этот файл (статус/история).

## Acceptance criteria

- AC-1: три теста палитры используют fuzzy-фильтр (или scroll) и не зависят
  от порядка `HEADING`-списка; main-код не изменён.
- AC-2: `typing_sendsQuery` стабилизирован (минимальная правка, обоснование).
- AC-3: `compileDebugAndroidTestKotlin` + `:app:testDebugUnitTest` зелёные;
  прогон tester'ом: connected 118/0 (1 skip ABI — норма).

## Definition of done

- AC-1/AC-2; коммит primary: `test(app): фикс падений connected-гейта M45 (T-213)`.

## Необходимые тесты

- Правки самих instrumented-тестов; прогон — tester.

## Риски

- Если `typing_sendsQuery` продолжит падать после стабилизации — зафиксировать
  как environmental в отчёте, не блокировать деплой (модуль не менялся с M44).

## Зависимости

- От: T-209/T-210; на: T-211 (перепрогон connected + закрытие гейта).

## Оценка сложности

S

## Затронутые файлы

- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/search/SearchScreenTest.kt`
- `docs/tasks/T-213-instrumented-m45-fixes.md`

## Запреты

- Не менять main-исходники (`app/src/main`, `core/`), Maestro-флоу.
- Не запускать эмулятор/instrumented/Maestro; НЕ коммитить; демоны остановить.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-16 | Создано (primary) по отчёту tester'а T-211 |
| 2026-11-16 | Реализовано (subagent): все три теста палитры вводят `todo` в `outline-mx-input` перед работой с `outline-mx-item-org-todo` (в `tappingTheMxBar_opensThePalette` проверка «пустой запрос листает команды» перенесена на первую строку списка — `org-clock-in`); `typing_sendsQuery` получил `performClick()` по `search-input` перед `performTextInput` (фокус/input-session на headless-AVD). main-код и Maestro не тронуты. Проверка: `:app:compileDebugAndroidTestKotlin` + `:app:testDebugUnitTest` — BUILD SUCCESSFUL; instrumented-прогон не запускался (запрет), остаётся за tester'ом (T-211) |
