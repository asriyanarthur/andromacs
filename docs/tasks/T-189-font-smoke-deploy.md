# T-189: Дым M41 (встроенный шрифт) на эмуляторе + деплой

- **ID:** T-189
- **Статус:** `done` (2026-11-15 — дым M41 зелёный: 5/5 флоу, check-90 10/10; деплой — за deployer)
- **Milestone:** M41 (гейт)
- **Связь со спецификацией:** [S-034](../specs/S-034-bundled-monospace-font.md)
  AC-3, TC-3/TC-4
- **Зависимости:** T-188 слит и закоммичен (HEAD содержит встроенный шрифт).
- **Исполнитель:** tester (прогоны, НЕ правит код); деплой — deployer
  стандартной процедурой после зелёного дыма.

## Описание работы

1. Эмулятор arm64, debug-APK текущего HEAD (`./gradlew :app:assembleDebug`,
   JAVA_HOME=/opt/homebrew/opt/openjdk@17, ANDROID_HOME="$HOME/Library/Android/sdk").
2. Дым-прогон: `.maestro/run.sh --only 30a,50,90,92` (или эквивалент —
   посмотреть флаги run.sh): цель 4/4 PASS + `check-90.sh` **10/10**
   (побайтовость large-edit.org подтверждает, что метрики/оффсеты оконного
   редактора от шрифта не поехали).
3. Скриншоты (2 шт., приложить пути): редактор с `tables.org` (после
   открытия файла в редакторе) и outline-строка с таблицей — столбцы ровные,
   шрифт визуально JetBrains Mono; жирные TODO-ключевые/заголовки той же
   ширины глифа.
4. Журнал: нет новых `ui.faces.scanner_error` / `error.outline.raw_slice`;
   `perf.editor.highlight` / `perf.outline.load` в прежних диапазонах
   (справочно).
5. Падения: не чинить; root-cause + гипотеза + точное место.
6. Память: после прогона эмулятор погасить (`adb emu kill`/`-kill-all`,
   `adb kill-server`); Gradle-демоны оставить (следом деплой).

## Acceptance criteria

- [x] 4/4 флоу + check-90 10/10; OUT_DIR в отчёте.
- [x] 2 скриншота: таблицы ровные в редакторе и outline.
- [x] Журнал без новых ошибок; perf без регресса.
- [x] Отчёт компактный (PASS/FAIL, числа, пути).

## Результат (tester, 2026-11-15, HEAD 61eff0e)

- Сборка: `:app:assembleDebug` BUILD SUCCESSFUL (APK 68 416 273 Б,
  sha256 `90c23be3…`, `res/font/jetbrains_mono_{regular,bold,italic,bold_italic}.ttf`).
- Прогон: `.maestro/run.sh --only 00,30a,50,90,92 --keep-emulator --no-build`
  → **PASS=5 FAIL=0**: 00_setup_folder, 30a_outline_body, 50_narrow_edit,
  90_editor_large_typing, 92_table_edit. **check-90: 10/10 PASS** (байт-в-байт,
  маркер offset=19).
- OUT_DIR: `.maestro/out/20261115-141941`.
- Замечание по команде из §2: `run.sh` делает `pm clear` перед установкой,
  поэтому без флоу 00 приложение стоит на экране «Выберите папку» и все флоу
  падают на `Assertion is false: "Agenda" is visible` (первый прогон
  `--only 30a,50,90,92` → 0/5, артефакты `.maestro/out/20261115-141413`).
  Рабочая форма: `--only 00,30a,50,90,92`.
- Скриншоты (в OUT_DIR): `shot-editor-tables.png` (редактор, таблица по
  столбцам ровная, моноширинный JetBrains Mono), `shot-outline-demo.png`
  (outline-строки с телом, demo.org). `tables.org` в outline показывает только
  заголовок «* TODO Таблица» — таблица лежит в preamble, тело под заголовком
  пустое (см. `shot-outline-tables-preamble.png`), поэтому по §3 снят demo.org.
- Журнал: 0 `ui.faces.scanner_error`, 0 `error.outline.raw_slice` (весь прогон
  + crash-буфер пуст). perf: `perf.editor.highlight` 0/17/62 мс,
  `perf.outline.load` 114 мс (tables.org), 599/451 мс (large-edit.org) —
  в прежнем диапазоне 579–758 мс; `perf.editor.window` bytes=14921 lines=400.
- Память: до 76% free, после `adb emu kill` + `adb kill-server` — 61% free;
  Gradle/Kotlin-демоны оставлены (PIDs 60659/60676) для деплоя.
