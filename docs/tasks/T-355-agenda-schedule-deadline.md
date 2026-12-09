# T-355: Повестка — `s`/`d` (SCHEDULED/DEADLINE) через save-pipeline

- **ID:** T-355
- **Статус:** `done` (коммит `4a59106`; 2 круга — круг 2 закрыл ревью M84
  M-2/m-2…m-6; JVM зелёные, instrumented 127/0 (2 класса), Maestro 00,81 — 2/2
  дважды (до и после фиксов), visual PASS; полный гейт M84 — T-357)
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) FR-1, FR-3, FR-5
- **Движок (R-ENGINE):** `нативно` (планирование — модель v1; запись — save-pipeline)

## Цель

Клавиши `s`/`d` планируют строку под point через существующий date-picker и
save-pipeline; текст буфера повестки напрямую не меняется.

## Контракт (ред. 2026-12-10, дизайн primary)

- Имена команд: `s` → `org-agenda-schedule`, `d` → `org-agenda-deadline`
  (новые AGENDA-only записи реестра M-x, Kind.HEADING; исполняются СРАЗУ на
  строке под point — не pending-row). Старые `org-schedule`/`org-deadline`
  (pending-row) остаются «только M-x» (`mxOnly`, T-356).
- Исполнитель — общий для клавиши и M-x: entry под point (живой `liveState()`,
  паттерн D-2 ревью M83) → существующий `AgendaPlanningDialog` (тот же
  `planningTarget`, чтение существующей даты через `onReadPlanningDate` —
  переиспользовать ветку `handleRowTap` ORG_SCHEDULE/ORG_DEADLINE, выделить
  общую функцию `openPlanningPicker(entry, type)`).
- Запись — существующий `onSetPlanning` (AppRoot → `planningRepository.
  setPlanning`, один вызов save-pipeline); конфликт/ошибка — S-051:
  `logAgendaEditFailure` + `agendaRefresh` (ред. спеки 2026-12-10, OQ-S062-2).
- Отмена date-picker — no-op (`planningTarget = null`, буфер не тронут).
- Point на заголовке/пусто/нет entry — no-op + журнал `ui.agenda.key
  command=<имя> source=…` (без записи); строки движка несут startLine —
  пишет тот же путь, отказ → журнал S-051 (OQ-S053-5).
- Журнал клавиатурного пути (паритет `org-todo`): `ui.agenda.key
  command=org-agenda-schedule|org-agenda-deadline source=hardware|ime` +
  `ui.mx.command id=<имя> target=agenda-row`. M-x-путь пишет те же события
  (source=mx) — AC-3 T-356.
- Гейты диспетчера: `keysBlocked` (панель/диалог/drawer/loading/empty) и
  `pendingCommand == null` — как у `org-todo`.
- Keymap: `bind(Chord(KeyCode.S), Binding.Command("org-agenda-schedule"))`,
  `bind(Chord(KeyCode.D), Binding.Command("org-agenda-deadline"))` в
  `agendaKeymap()`; IME-коммиты `s`/`d` (и ЙЦУКЕН позиции `ы`/`в`) резолвятся
  тем же Keymap (chordFor/Layouts) — отдельных псевдонимов не нужно.

## Файлы

- `app/.../feature/agenda/AgendaScreen.kt` (keymap + диспетчер + picker),
  `app/.../feature/mx/MxCommands.kt` (+2 записи, forAgenda),
  `app/src/main/res/values/strings.xml` (mx_desc_*);
- date-picker редактора/повестки — переиспользовать, не менять;
- тесты: JVM (keymap, реестр) + instrumented `AgendaScreenTest` (picker,
  запись-колбэк, отмена, no-op, read-only-инвариант буфера);
- запрещено: save-pipeline, протокол S-016, `MirrorPlanningRepository`,
  движковые строки (no-op), текст буфера напрямую.

## AC

- AC-1 (TC-1): `s`/`d` пишут timestamp в файл (E2E Maestro; instrumented —
  вызов `onSetPlanning` с путём/строкой/типом/датой); конфликт отклоняется
  save-pipeline (покрыт тестами `MirrorPlanningRepository` — CONFLICT →
  Failed, без записи); отмена — no-op.
- AC-2 (TC-2): read-only-инвариант буфера: instrumented — текст буфера до и
  после `s`/`d`/`t` (и после confirm, до refresh) идентичен; JVM —
  point-манипуляции VM не меняют текст буфера.
- AC-3: point на заголовке/пусто — no-op + журнал; затронутые тесты зелёные.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-062 (R-TASK). Круги: 0. |
| 2026-12-10 | Контракт уточнен (дизайн primary): имена org-agenda-schedule/deadline, общий исполнитель клавиша/M-x, конфликт — S-051 (ред. спеки, OQ-S062-2). Круг 1 (qwen4-max). |
| 2026-12-10 | Круг 1 реализация: keymap s/d, openPlanningPicker (общий с pending-row), planningAtCursor (живой point, журнал FR-4), M-x org-agenda-* сразу на point. JVM green (67 точечных + полный :app), instrumented 124/0 (+9: picker/OK/отмена/no-op header/IME/C-u RET/M-x). E2E флоу 81 PASS (после фикса T-359). AC-1…AC-3 проверены; ожидает ревью пакета и гейт T-357. |
| 2026-12-10 | Круг 2 (ревью M84, причина «дефект»: ложно-зелёные стражи M-1/M-2 + minor m-2…m-6): M-2 ассерт года picker во флоу 81; m-2 живой pending (livePendingCommand) + журнал исполненной команды RET-pending + M-x снимает pending; m-3 отмена чтения (last-key wins); m-4 liveCursorEntry (полностью живой VM-entry); m-5 +2 теста (пустая повестка, RET-pending журнал), m-6 ассерты секции/латентности. Отложено: m-1 (атрибуция id отказа — amend контракта, решение владельца). |