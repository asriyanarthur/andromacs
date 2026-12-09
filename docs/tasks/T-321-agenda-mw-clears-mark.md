# T-321: `M-w` в повестке снимает mark (OQ-054)

> S-задача (форма TEMPLATE-S): фикс одной функции + инструментированный тест.

- **ID:** T-321
- **Статус:** `done` (закрыт вместе с M80 — 2026-12-08; dogfood «работает»
  2026-12-07)
- **Milestone / связь:** M80 / [S-059](../specs/S-059-mark-copy-yank.md) FR-4;
  [OQ-054](../OPEN-QUESTIONS.md)
- **Движок:** `не применимо`

## Цель

`kill-ring-save` в повестке снимает регион — как требует S-059 FR-4 и как уже
делают редактор (T-314) и просмотр версии (T-316). Решение владельца
2026-12-07: «пусть M-w снимает mark, с учётом того что мы хотим все буферы
сделать редактируемыми — это будет логично». Сейчас `copyRegionCommand`
(`AgendaScreen.kt:948`) копирует, но mark оставляет активным — следующий
`C-SPC`-цикл и движение продолжают «залипший» регион.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` —
  `copyRegionCommand`: после копии `onClearMark()` (параметр уже существует,
  T-315 проводит его из `viewModel.clearMark`).
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt` —
  новый тест `region_altW_clearsMark_thenAltWShowsBanner`.

## AC

- AC-1: `C-SPC`, `n`, `M-w` → текст в системном буфере; подсветка региона и
  modeline «Mark · строк N» исчезли; курсор на месте (point и есть конец
  построчного региона). **Выполнено** — instrumented
  `region_altW_clearsMark_thenAltWShowsBanner` (modeline снят после M-w).
- AC-2: повторный `M-w` (региона нет) → баннер «Mark is not set», копии нет.
  **Выполнено** — тот же тест (второй `M-w` → `agenda-no-mark`).
- AC-3: прежние пути снятия не сломаны: `C-g`, тап, повторный `C-SPC`
  (deactivate-mark, тест `repeatedSetMarkDeactivatesTheRegion`). **Выполнено**
  — `region_ctrlGclearsTheRegion` зелёный; `AgendaScreenTest` 89/89.

## Проверки (факт)

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest          # зелёный
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=\
com.example.andromacs.feature.agenda.AgendaScreenTest   # 89/89, 0 failed
scripts/visual-sanity.sh   # бут через AppContainer, light/dark читаемы
```

## Dogfood

1. Повестка → `C-SPC` → `n` → `M-w`: строки скопированы (вставьте в другое
   приложение), подсветка и «Mark · строк N» пропали сразу.
2. Сразу ещё `M-w` → баннер «Mark is not set», копии нет.
3. `C-SPC` → `M-w` → наберите букву/`n` — курсор ходит без региона.

## Запреты

- `regionText`/`regionRowsOf`/VM не изменяются; kill-ring не трогается
  (общий ring — T-322); журнал `ui.agenda.key command=kill-ring-save`
  не меняется.

## История

| Дата | Что |
|---|---|
| 2026-12-07 | Создано по решению владельца (OQ-054: «приводить к спеке»). Круги: 1; GLM-5.3. |
| 2026-12-07 | Реализовано (в одном коммите с T-322 — общий горячий файл `AgendaScreen.kt`, R-PARALLEL). JVM `:app` зелёный; `AgendaScreenTest` 89/89 (+1 новый). Круги: 1; GLM-5.3. |
| 2026-12-09 | Статус в файле приведён к архиву: `done`, задача закрыта вместе с M80 (2026-12-08) |
