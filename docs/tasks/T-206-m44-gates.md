# T-206: Гейты M44 — JVM, instrumented, Maestro 20/20, check-90, деплой

- **ID:** T-206
- **Статус:** `done` (2026-11-15 — первый прогон: JVM 1939/0 SUCCESS,
  connected 107/0, Maestro 19/20 (падал 40 — порядок сьюта после 39,
  исправлен T-207); повтор: sanity 4/4 + полный сьют **20/20**, check-90
  10/10, OUT `.maestro/out/20261115-222647`; perf.load 73–123 мс гейт /
  5–14 мс повтор того же кода (среда), flatten ≤ 4 мс, error.* = 0; деплой
  `fe03c38` → 47 970 195 Б, sha256 `17a74d1b…` совпадает; эмулятор/adb/
  демоны остановлены, free 73%. AC-7 спеки — подтверждение владельца —
  ожидается)
- **Milestone:** M44
- **Связь со спецификацией:** S-037 (AC-5…AC-7)

## Контекст

T-202 (откат выделения), T-203 (ядро), T-204 (TODO/DONE), T-205 (inplace-
поиск) реализованы. Задача — прогнать гейты и задеплоить. Исполнители:
**tester** (прогоны) и **deployer** (сборка+копия); координация и docs —
primary. Правки кода — только новыми задачами executor'у.

## Описание работы

1. **JVM** (tester): `./scripts/check.sh` — SUCCESS (test всех модулей, lint,
   assembleDebug). Ожидание: база M43 1921/0 минус удалённые тесты отката
   (OutlineSelection 15, allParentsCollapsed 2, VM selection/cycle ~8,
   FaceText «…» — СОХРАНЕНЫ) плюс новые T-203…T-205 (≥25). Итог — 0 падений.
2. **Instrumented** (tester): эмулятор AVD andromacs_test (headless),
   `./gradlew :app:connectedDebugAndroidTest` — полный сьют зелёный
   (обновлённый OutlineScreenTest: без keybar/selection, с TODO/DONE и find).
3. **Maestro** (tester): `.maestro/run.sh` — **20 флоу**: 38_outline_tab_fold
   удалён; новые `38_outline_find` и `39_outline_todo_cycle`; обновлён
   `35_outline_narrow_tap` (свёртка через меню). check-90 10/10 (T-187).
4. **Perf** (tester): флоу 40 — `perf.outline.load` в базе M43 (34–72 мс),
   `error.*` = 0.
5. **Деплой** (deployer, ПОСЛЕ финального коммита primary):
   `:app:assembleDebug` → cp в «/Users/asriyanarthur/all/projects/2021-01-01 progs/»
   (`andromacs-app-debug-arm64-v8a.apk`) → shasum -a 256 совпадает →
   путь/имя/размер в отчёте. `:app:assembleRelease` не запускать.
6. **Память:** после прогонов — эмуляторы kill, `adb kill-server`,
   `./gradlew --stop` + jps-kill демонов; `memory_pressure -Q`.
7. **primary:** STATE.md (M44), BACKLOG.md, S-037 → `implemented`,
   task-файлы, CHANGELOG; коммиты.

## Acceptance criteria

- AC-1: JVM 0 падений; lint OK.
- AC-2: connected-сьют зелёный.
- AC-3: Maestro 20/20 PASS; check-90 10/10.
- AC-4: perf в базе; журнал без новых error.
- AC-5: APK с чистого дерева задеплоен, sha256 совпадает, отчёт с путём/размером.
- AC-6: эмуляторы/демоны остановлены.
- AC-7: S-037 AC-7 — подтверждение владельца (ожидается отдельно).

## Definition of done

- Все AC; docs обновлены; коммиты Conventional Commits.

## Необходимые тесты

- Прогоны существующих/новых сьютов; кода нет.

## Риски

- Флоу 39: пункт меню «Переключить TODO/DONE» матчится по тексту — при
  проблемах использовать contentDescription/ID (как в 38 M43).
- Флоу 38 (find): `inputText` требует фокус в поле — панель открывает поле
  с автофокусом? Если нет — шаг tapOn по hint-тексту перед inputText.

## Зависимости

- От: T-202…T-205; на: —.

## Оценка сложности

M

## Затронутые файлы

- `docs/STATE.md`, `docs/BACKLOG.md`, `docs/specs/S-037-outline-menu-todo-find.md`,
  `CHANGELOG.md`, этот файл.

## Запреты

- Tester/deployer код не правят; primary Maestro/adb/сборку сам не запускает.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Гейты прогнаны (tester×2, deployer): JVM 1939/0, connected 107/0, Maestro 20/20 после T-207, check-90 10/10, деплой fe03c38. Статус done |
