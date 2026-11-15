# T-191: Дым M41-ревизии (Roboto Mono) + деплой

- **ID:** T-191
- **Статус:** `done` (дым; деплой — отдельным шагом deployer)
- **Milestone:** M41 (гейт ревизии шрифта)
- **Связь со спецификацией:** [S-034](../specs/S-034-bundled-monospace-font.md)
  ред. 2026-11-15 (TC-3/TC-4 для Roboto Mono)
- **Зависимости:** T-190 слит и закоммичен.
- **Исполнитель:** tester (прогоны, НЕ правит код); деплой — deployer после
  зелёного дыма.

## Описание работы

1. debug-APK текущего HEAD (JAVA_HOME=/opt/homebrew/opt/openjdk@17,
   ANDROID_HOME="$HOME/Library/Android/sdk"), эмулятор arm64, установка.
2. Дым: `.maestro/run.sh --only 00,30a,50,90,92 --no-build` (ОБЯЗАТЕЛЬНО
   включая 00 — run.sh делает pm clear; без 00 все флоу падают на «Agenda»).
   Цель: 5/5 PASS + check-90 **10/10** (побайтовость — шрифт не сдвинул
   метрики окна).
3. Скриншоты (ровно 2, пути в отчёт): (а) редактор с tables.org — таблица
   ровная, шрифт визуально Roboto Mono; (б) outline demo.org — **кириллица**
   рендерится (нет «квадратов»), жирные TODO-ключевые/заголовки той же
   ширины глифа. Кириллица — критично: google-webfonts-helper-вариант мог
   прийти с subset'ом; при tofu — FAIL с указанием на subsets.
4. Журнал: 0 новых `ui.faces.scanner_error` / `error.outline.raw_slice`;
   perf.editor.highlight / perf.outline.load справочно.
5. Падения — не чинить: root-cause + гипотеза + точное место.
6. Память: после прогона эмулятор погасить (adb emu kill/-kill-all,
   adb kill-server); Gradle-демоны ОСТАВИТЬ (следом деплой).
   memory_pressure -Q до/после.

## Acceptance criteria

- [x] 5/5 флоу + check-90 10/10; OUT_DIR в отчёте.
- [x] 2 скриншота: таблица ровная, кириллица без tofu, bold-спаны ровные.
- [x] Журнал чист; отчёт компактный (PASS/FAIL, числа, пути).

## Результат (2026-11-15, HEAD 98e8fc2, дерево чистое)

- Сборка `:app:assembleDebug` — BUILD SUCCESSFUL (инкрементальная, 2 с).
- Дым `--only 00,30a,50,90,92 --no-build`: **PASS 5/5** (00, 30a, 50, 90, 92);
  «demo.org обновлён, дубликата нет». check-90: **PASS 10/10** (409237 + 21 =
  409258 Б, байт-в-байт, crash-буфер/ANR чист, pid жив). PSS 96193 КБ.
- OUT_DIR: `.maestro/out/20261115-144745`
- Скриншоты: `a_editor_tables.png` (редактор tables.org, таблица выровнена,
  моноширинный Roboto Mono), `b_outline_cyrillic.png` (outline demo.org —
  кириллица без tofu: «Заголовок один», «TODO Задача два», «Подзаголовок»,
  «Сделано три»; bold TODO/DONE той же ширины глифа) — в OUT_DIR.
- Журнал: 0 `ui.faces.scanner_error`, 0 `error.outline.raw_slice`.
  perf.outline.load 210 мс (demo) / 608 мс (large), perf.editor.highlight
  44–67 мс (401 строка, 561 span), perf.editor.window lines=400 shifts=0.
- Память: эмулятор погашен, adb-server остановлен; Gradle/Kotlin-демоны
  ОСТАВЛЕНЫ для деплоя. free 76% → 63%.
- Деплой (deployer) — не выполнялся в этой задаче.
