# T-356: Повестка — RET-варианты и паритет keymap ↔ M-x

- **ID:** T-356
- **Статус:** `done` (коммит `4a59106`; 2 круга — круг 2 закрыл ревью M84
  M-1/m-5; паритет-страж с мутационным контролем, журнал-паритет клавиша/M-x;
  JVM зелёные, instrumented 127/0; полный гейт M84 — T-357)
- **Milestone / связь:** M84 / [S-062](../specs/S-062-agenda-keymap-parity.md) FR-2, FR-4
- **Движок (R-ENGINE):** `нативно`

## Цель

`C-u RET` открывает строку с сужением; каждая команда клавиатуры повестки
(класс редактирования/открытия) имеет запись M-x с тем же именем и наоборот;
журнал одинаков для обоих путей.

## Контракт (ред. 2026-12-10, дизайн primary)

- `RET` → команда `org-agenda-open` (переименование журнального `ret`;
  поведение прежнее: `openRowAtCursor` → `handleRowTap(entry, false)`,
  pending-row ветка сохраняется). Новая AGENDA-only запись реестра,
  Kind.FILE (немедленная навигация), видна всегда (onOpen не-null).
- `C-u` → `Binding.Prefix(PrefixMap("C-u", {ENTER → org-narrow-to-subtree}))`
  в `agendaKeymap()`; исполнение — `org-narrow-to-subtree` на строке под
  point: `onOpen(path, startLine, true)` (тот же путь, что «Открыть с
  сужением» меню и M-x pending-row). Префикс умирает по таймауту/прочим
  клавишам (механика Keymap, T-313); C-g обходит префикс (root).
- `MxCommand.mxOnly: Boolean = false` — явная пометка «только M-x» (FR-4).
  `mxOnly = true`: org-schedule, org-deadline, org-clock-in,
  org-id-get-create, org-refile, org-set-property (pending-row без клавиш).
  `org-todo` (`t`), `org-narrow-to-subtree` (`C-u RET`), org-agenda-* — false.
- M-x-диспетчер повестки: org-agenda-schedule/deadline/open исполняются
  СРАЗУ на строке под point (не pending-row); журнал идентичен клавиатурному
  пути: `ui.agenda.key command=<имя> source=mx` + `ui.mx.command id=<имя>
  target=agenda-row` (org-agenda-open — `ui.agenda.key command=org-agenda-open`,
  как RET).
- Паритет-тест (TC-3, JVM): полный перебор аккордов agendaKeymap (+префикс
  C-u) → множество имён команд; (а) каждая не-mxOnly HEADING-команда
  forMode(AGENDA) + org-agenda-open связана клавишей; (б) mxOnly-команды
  клавишей не связаны; (в) имена клавиатурных команд редактирования есть в
  реестре AGENDA. Движения/навигация вне паритета (OQ-S053-3, logName
  EmacsMotion).
- Справка повестки (§7 спеки): раздел «Клавиши» в AgendaHelpScreen
  (t/s/d/RET/C-u RET + движения) — новые строки-ресурсы.

## Файлы

- `app/.../feature/agenda/AgendaScreen.kt` (keymap, диспетчер, журнал),
  `app/.../feature/mx/MxCommand.kt` (mxOnly), `MxCommands.kt` (+3 записи,
  forAgenda), `AgendaHelpScreen.kt` + `strings.xml`;
- тесты: JVM `AgendaKeymapParityTest` (новый), `AgendaKeymapTest`,
  `AgendaCursorContractTest`, `MxCommandsTest` (составы); instrumented
  `AgendaScreenTest`/`AgendaCursorFocusTest` (C-u RET, журнал обоих путей);
- запрещено: имена команд вне реестра S-049 (для класса редактирования),
  журнал ui.agenda.key (менять формат), поведения прочих поверхностей
  (`ret` outline/occur/search не переименовывать).

## AC

- AC-1 (TC-3): множества команд keymap↔реестр совпадают (кроме явно «только M-x»).
- AC-2: C-u RET открывает с сужением (onOpen focus=true); RET — как раньше.
- AC-3: журнал `ui.agenda.key command=<имя>` для клавиши и M-x идентичен
  (имя/события; source различается: hardware|ime vs mx).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest,com.example.andromacs.feature.agenda.AgendaCursorFocusTest
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-062 (R-TASK). Круги: 0. |
| 2026-12-10 | Контракт уточнен (дизайн primary): org-agenda-open, C-u→org-narrow-to-subtree, mxOnly-пометка, раздел «Клавиши» справки. Круг 1 (qwen4-max). |
| 2026-12-10 | Круг 1 реализация: RET→org-agenda-open (журнал переименован), C-u префикс→org-narrow-to-subtree на point, MxCommand.mxOnly (6 pending-row команд), +3 записи реестра/forAgenda, справка «Клавиши повестки». Паритет-тест полным перебором аккордов (AgendaKeymapParityTest, 5), журнал-паритет instrumented (ключ vs M-x, source hardware/mx). JVM green, instrumented 124/0. Ожидает ревью пакета и гейт T-357. |
| 2026-12-10 | Круг 2 (ревью M84, «дефект»): M-1 паритет-страж классификацией с whitelist + мутационный тест (org-agenda-redo ловится); m-5 +тест open-паритета журнала, FR-4 спеки уточнён (pending-row журнал S-051); m-2(б) отложен (паритет с меню, санкционировано контрактом). |