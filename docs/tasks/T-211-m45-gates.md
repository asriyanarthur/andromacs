# T-211: Гейты M45 — JVM, instrumented, Maestro 22/22, check-90, деплой

- **ID:** T-211
- **Статус:** `todo`
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (AC-6…AC-8)

## Контекст

T-208…T-210 реализовали S-038: FuzzyMatch+PlanningEdit (core), M-x полоса/
палитра/pending-цель/поиск-внизу (outline), org-schedule/org-deadline
(planning-repo + DatePicker). Задача — гейты и деплой. Исполнители:
**tester** (прогоны), **deployer** (сборка+копия); docs — primary.
Правки кода — только новыми задачами executor'у.

## Описание работы

1. **JVM** (tester): `./scripts/check.sh` — SUCCESS. База M44: 1939 прогонов
   (app 501×2, parser 299, editor 258, io 243, emacs 99, logging 26, git 12);
   ожиление: +FuzzyMatch ≥8 (parser), +PlanningEdit ≥10 (editor), +registry/
   VM/repo (app) — итог ~1990+, 0 падений.
2. **Instrumented** (tester): эмулятор AVD andromacs_test headless →
   `./gradlew :app:connectedDebugAndroidTest` — зелёный (обновлённый
   OutlineScreenTest: M-x sheet, pending-баннер, «Найти» внизу, planning-пункт).
3. **Maestro** (tester): `.maestro/run.sh` — **22 флоу** (добавлены
   `39a_mx_palette`, `39b_mx_schedule`; остальные без изменений — 38
   проверяет «Найти», теперь внизу: шаги не менялись, но убедиться, что
   порядок панелей не сломал assert-ы). check-90 10/10 (T-187).
   Порядок сьюта: 39b мутирует demo.org (SCHEDULED у «Задача два») —
   проверить, что 39a (идёт РАНЬШЕ по сортировке: 39a < 39b) и флоу 40+
   не зависят от этого; при обратном — root-cause, фикс новой задачей.
4. **Perf** (tester): флоу 40 — perf.outline.load/flatten против базы M44
   (load: гейт-прогон 73–123 мс, прогретый 5–14; flatten ≤ 4 мс); error.* = 0.
5. **Деплой** (deployer, ПОСЛЕ финального коммита primary): `:app:assembleDebug`
   → cp в «/Users/asriyanarthur/all/projects/2021-01-01 progs/»
   (`andromacs-app-debug-arm64-v8a.apk`) → shasum -a 256 совпадает →
   путь/имя/размер/GIT_COMMIT в отчёте. `:app:assembleRelease` не запускать.
6. **Память:** эмуляторы kill, adb kill-server, ./gradlew --stop + jps-kill;
   memory_pressure -Q.
7. **primary:** STATE.md (M45), BACKLOG.md, S-038 → `implemented`, task-файлы,
   CHANGELOG; коммиты.

## Acceptance criteria

- AC-1: JVM 0 падений, lint OK.
- AC-2: connected зелёный.
- AC-3: Maestro 22/22, check-90 10/10.
- AC-4: perf в базе M44; error.* = 0.
- AC-5: APK с чистого дерева, sha256 совпадает, отчёт путь/имя/размер.
- AC-6: эмуляторы/демоны остановлены.
- AC-7: S-038 AC-8 — подтверждение владельца (ожидается отдельно).

## Definition of done

- Все AC; docs обновлены; коммиты Conventional Commits.

## Необходимые тесты

- Прогоны сьютов; нового кода нет.

## Риски

- 39a/39b: матчи по текстам sheet/баннера — при падении читать лог шага,
  типовой фикс: index/regex (не теги, testTagsAsResourceId выключен).
-Floу 38 (поиск) после переноса панели вниз — assert-ы по текстам, позиция
  не важна; риск низкий.

## Зависимости

- От: T-208…T-210; на: —.

## Оценка сложности

M

## Затронутые файлы

- `docs/STATE.md`, `docs/BACKLOG.md`, `docs/specs/S-038-mx-command-palette.md`,
  `CHANGELOG.md`, этот файл.

## Запреты

- Tester/deployer код не правят; primary Maestro/adb/сборку не запускает.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
