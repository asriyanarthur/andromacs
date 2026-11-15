# T-200: Гейты M43 — JVM, instrumented, Maestro 19/19, check-90, деплой

- **ID:** T-200
- **Статус:** `done` (2026-11-15 — JVM 1921/0 check.sh SUCCESS; instrumented:
  единственное падение — устаревший тест, исправлен T-201 и подтверждён
  прогоном OutlineScreenTest 19/19; Maestro 19/19 PASS + check-90 10/10,
  OUT_DIR `.maestro/out/20261115-194851`; perf.outline.load 34–72 мс,
  flatten ≤ 2 мс — лучше базы M40; деплой a0a490b, 47 968 043 Б, sha256
  `9f30afb9…`, копия совпадает; эмулятор/adb/демоны остановлены, free 68–74%.
  AC-7 спеки S-036 — ожидается подтверждение владельца)
- **Milestone:** M43
- **Связь со спецификацией:** S-036 (AC-6…AC-8)

## Контекст

T-197…T-199 реализовали S-036 (outline без шеврона: выделение ↑/↓, Tab —
свёртка выбранного поддерева, Shift+Tab — глобальный цикл, «…» у свёрнутых,
экранная панель `outline-keybar`). Задача — прогнать все гейты и задеплоить
debug-APK. Исполнители: **tester** (прогоны) и **deployer** (сборка+копия),
координирует primary; правки кода — только новыми задачами executor'у.

## Описание работы

1. **JVM-сьют** (tester): `./scripts/check.sh` или как минимум
   `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk"
   ./gradlew test lint` — все модули зелёные (база M42: JVM 1870/0 + новые
   тесты T-197…T-199).
2. **Instrumented** (tester): `./gradlew :app:connectedDebugAndroidTest` на
   эмуляторе arm64 — обновлённый `OutlineScreenTest` зелёный.
3. **Maestro** (tester): полный сьют — теперь **19 флоу** (добавлен
   `.maestro/38_outline_tab_fold.yaml`); после флоу 90 — `check-90` 10/10
   (методика T-187, `docs/tasks/T-187-check90-snapshot.md`).
4. **Perf** (tester): флоу `40_perf_home_org` — `perf.outline.load`/
   `perf.outline.flatten` в базе M40 (275–287 мс), журнал без `error.*`
   кроме допустимых.
5. **Деплой** (deployer, ПОСЛЕ коммита primary): стандартная процедура AGENTS.md —
   `:app:assembleDebug` → cp `app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk`
   в `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → `shasum -a 256`
   исходника и копии совпадают → путь/имя/размер в отчёте.
6. **Память**: после прогонов — `adb emu kill` всем AVD, `adb kill-server`
   (если adb не нужен), `./gradlew --stop` + убить GradleDaemon/KotlinCompileDaemon.
7. **primary**: обновить STATE.md (M43), BACKLOG.md (статусы T-197…T-200),
   спеку S-036 → `implemented` (после AC-8), CHANGELOG.md; коммиты.

## Acceptance criteria

- AC-1: JVM-сьют зелёный (0 падений), lint без новых ошибок.
- AC-2: instrumented outline-тесты зелёные на эмуляторе.
- AC-3: Maestro 19/19 PASS, включая новый флоу 38; check-90 10/10.
- AC-4: perf в базе (флоу 40), в журнале нет новых error-событий.
- AC-5: debug-APK собран с чистого дерева (после коммита), скопирован в папку
  тестирования, sha256 совпадает; отчёт содержит путь/имя/размер.
- AC-6: эмуляторы и демоны остановлены (экономия RAM).
- AC-7: AC-8 спеки (подтверждение владельца) — ожидается отдельно.

## Definition of done

- Все AC; STATE/BACKLOG/спека/CHANGELOG обновлены; коммит(ы) Conventional Commits.

## Необходимые тесты

- Прогоны существующих + новых (см. описание); нового кода нет.

## Риски

- Аппаратный Tab на эмуляторе может не доходить без focus (FR-C5) — при
  падении TC-6/флоу 38: root-cause от tester'а, фикс — отдельной задачей
  executor'у (не править в рамках гейта).
- Новый флоу 38 зависит от фикстуры 00_setup_folder — теги/имена брать из
  существующих флоу 30/35.

## Зависимости

- От: T-197, T-198, T-199; на: —.

## Оценка сложности

M

## Затронутые файлы

- `docs/STATE.md`, `docs/BACKLOG.md`, `docs/specs/S-036-outline-tab-folding.md`,
  `CHANGELOG.md`, этот файл (код не меняется; при падении гейтов — новые задачи).

## Запреты

- Tester/deployer не правят код; primary не запускает Maestro/adb/сборку сам.
- `:app:assembleRelease` не запускать (не подписан).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Гейты прогнаны (tester/deployer): JVM 1921/0, Maestro 19/19, check-90 10/10, perf в базе+, деплой a0a490b; падение instrumented закрыто T-201. Статус done |
