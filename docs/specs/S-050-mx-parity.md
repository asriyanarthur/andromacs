# S-050: M-x в редакторе — полный паритет с org-контекстом

- **ID:** S-050
- **Статус:** `implemented` (2026-12-03 — T-284 done; AC-1…AC-6
  подтверждены владельцем «принимаю», M67 закрыт)
- **Связанные ADR:** 0009 (чистые ядро/VM), 0019 (typed-навигация)
- **Milestone:** M67
- **Автор/дата:** primary, 2026-12-03
- **Правит/дополняет:** S-049 (целевая матрица), S-038 §5.6 (M-x редактора),
  S-041 (буферы), S-043 (FR-5/FR-12), S-044 (replace), S-045 (clocktable)

> Ред. 2026-12-15 (S-066/T-388): исторический дефолт «org-query в редакторе —
> нет» заменён editor-only контрактом S-066 FR-4: MATCH через `outline/query`
> применяется к sparse-проекции живого EditorBuffer. Числа команд M67 ниже —
> исторический снапшот того milestone, а не текущий лимит реестра.

## 1. Проблема

После M66 (S-049) реестр единый, но редактор показывает 20 команд из 35.
В нём нет команд, которые уже работают в outline и осмысленны над живым
буфером: `org-narrow-to-subtree`, `org-clock-in/out`, `org-refile`,
`org-set-property`, `org-version-history`, `org-agenda-list`, `org-capture`,
`org-export`. Из-за этого пользователь вынужден выходить в outline, хотя
курсор уже стоит на нужном заголовке.

## 2. Цель

Довести палитру редактора до **29 команд** (все применимые к редактируемому
org-буферу), сохранив канонический порядок и единый `REGISTRY`:

- локальные команды работают с живым (в т.ч. dirty) буфером через VM;
- cross-screen команды (`refile`, `properties`, `agenda`, `capture`,
  `version-history`, `export`) выполняются только на **чистом** буфере:
  иначе — баннер «Сохраните буфер перед переходом», буфер не меняется;
- `org-query` остаётся outline-only: его результат — спаны/строки outline,
  а в редакторе эквивалент уже есть (`isearch-forward`, `occur`,
  `query-replace`). Это осознанное уточнение целевой матрицы S-049
  (30 → 29), OQ-S050-1.

## 3. Не-цели

- Agenda-паритет (pending-row, 8 строчных команд) — S-051.
- Глобальный `org-clock-out` для остальных экранов — S-052 (OQ-S049-1).
- `org-query` в редакторе — OQ-S050-1 (дефолт: не добавлять).
- Новые экраны/кнопки: используются существующие `Screen.Refile`,
  `Screen.Properties`, `Screen.FileVersions`, `Screen.Capture`, agenda-навигация
  и экспорт-диалоги.

## 4. Пользовательские сценарии

- **US-1.** Курсор на заголовке → M-x `org-narrow-to-subtree` → редактор
  показывает только это поддерево, `widen` возвращает весь файл.
- **US-2.** Курсор на заголовке → M-x `org-clock-in` → в `:LOGBOOK:` появляется
  открытый `CLOCK:`; M-x `org-clock-out` закрывает его. Всё — один шаг undo,
  без форс-сейва.
- **US-3.** Чистый буфер → M-x `org-refile` → экран «Перенести» с текущим
  заголовком; возврат в редактор.
- **US-4.** Буфер с несохранёнными правками → M-x `org-agenda-list` → баннер
  «Сохраните буфер перед переходом», экран не меняется.
- **US-5.** Чистый буфер → M-x `org-export` → существующий flow
  формат → движок → SAF.

## 5. Функциональные требования

- **FR-1 (реестр).** В `modes` команд `org-narrow-to-subtree`, `org-clock-in`,
  `org-clock-out`, `org-refile`, `org-set-property`, `org-version-history`,
  `org-agenda-list`, `org-capture`, `org-export` добавляется `EDITOR`;
  `forEditor()` = 29. `org-query` не добавляется.
- **FR-2 (локальные команды).**
  - `org-narrow-to-subtree`: заголовок под курсором → `EditorNarrowingState`
    с окном `[startLine, endExclusive)`; `widen` снимает; буфер не меняется.
  - `org-clock-in`: `ClockEngine.clockIn` над живым буфером, target —
    поддерево заголовка; один `applyMxEdit` (dirty, один undo).
  - `org-clock-out`: `ClockEngine.clockOut` над живым буфером; один
    `applyMxEdit`; нет активного CLOCK → баннер `clock_error_no_active`.
- **FR-3 (cross-screen, clean-only).** `org-refile`, `org-set-property`,
  `org-agenda-list`, `org-capture`, `org-version-history`, `org-export`:
  при `dirty == true` — баннер `editor_mx_save_first`, навигация/экспорт не
  запускаются. При чистом буфере — существующие колбэки AppRoot.
- **FR-4 (цель заголовка).** `org-refile`/`org-set-property` берут строку
  заголовка под курсором (`mxHeadingLine`); нет заголовка — баннер
  `editor_mx_no_headline`, экран не меняется.
- **FR-5 (экспорт).** `org-export` использует `EmacsExportViewModel` +
  `EmacsExportDialogs` (тот же flow, что outline) с `relativePath` редактора;
  `null`-репозиторий скрывает команду (FR-T5).
- **FR-6 (журнал).** `ui.mx.command` сохраняется; `target=buffer` для
  локальных, `target=file` для cross-screen/экспорта. Запрос палитры не
  логируется.
- **FR-7 (порядок).** Канонический: heading-группа, затем file/buffer по id.

## 6. Нефункциональные требования

- `forEditor()`/фильтры — чистые JVM-функции.
- Локальные команды не делают I/O и не форсируют save.
- Экспорт не блокирует UI (существующий VM).

## 7. UX/UI требования

- Новые команды видны в существующей палитре с текущими описаниями/алиасами.
- Баннеры: `editor-mx-message` (авто-скрытие ~2.5 с), тексты:
  `editor_mx_save_first`, `clock_error_no_active`, `clock_error_already`,
  `clock_error_malformed`.
- `org-export` при отсутствии движка показывает существующий
  `export-engine-required` диалог (FR-7 S-016).

## 8. Edge cases

| Ситуация | Ожидание |
|---|---|
| Нет заголовка под курсором (`narrow`, `clock-in`, `refile`, `properties`) | `editor_mx_no_headline`, буфер не меняется |
| Уже идёт CLOCK | `clock_error_already`, буфер не меняется |
| Нет активного CLOCK | `clock_error_no_active` |
| Битый `:LOGBOOK:` | `clock_error_malformed` |
| Dirty + cross-screen | `editor_mx_save_first`, навигации нет |
| `org-export` без репозитория/движка | команда скрыта / диалог «включите движок» |
| Нет версий файла | `org-version-history` скрыта (`onOpenVersions == null`) |

## 9. Security / Privacy

- UUID/пути/запросы не логируются; экспорт — существующий `.exports/` flow.
- Прямых записей в файл локальными командами нет: только VM-буфер + save.

## 10. Performance

- `forEditor` O(35); локальные команды — O(размер буфера) как существующие
  M-x правки; экспорт — существующий.

## 11. Изменения в архитектуре

- `EditorViewModel`: `mxNarrowToSubtree`, `mxClockIn`, `mxClockOut`
  (+ результат-перечисление).
- `EditorScreen`/`EditorRoute`: новые колбэки, clean-only гейт, экспорт-VM.
- `AppRoot`: проводка refile/properties/versions/agenda/capture/export.
- `MxCommands`: `EDITOR` в `modes` девяти команд.
- `strings.xml`: `editor_mx_save_first`.

## 12. План реализации

1. **T-284:** VM-команды + палитра/диспетчер + проводка + тесты.
2. После dogfood: S-051 (agenda), S-052 (глобальный clock-out + clocktable
   isearch).

## 13. Критерии приёмки

- **AC-1:** `forEditor()` = 29; канонический порядок; `MxCommandsTest` зелёный.
- **AC-2:** `org-narrow-to-subtree`/`widen` работают в редакторе; буфер не
  меняется.
- **AC-3:** `org-clock-in`/`org-clock-out` меняют живой буфер одним undo-шагом;
  ошибки — баннеры.
- **AC-4:** cross-screen команды при dirty показывают `editor_mx_save_first`
  и не меняют экран; при чистом буфере работают.
- **AC-5:** `org-export` открывает существующий flow; без движка — объяснение.
- **AC-6:** unit/instrumented затронутых классов зелёные; сборка не сломана.

## 14. Тест-кейсы

- **TC-1 (unit):** `forEditor` 29, порядок, диспетчеры совпадают.
- **TC-2 (unit VM):** narrow/widen; clock-in/out; no headline; already clocked.
- **TC-3 (instrumented):** палитра содержит новые пункты; dirty-гейт; экспорт
  диалог (движок выключен).
- **TC-4 (visual):** баннеры light/dark.

## 15. Зависимости

- От: S-049/T-282.
- На: S-051 (agenda), S-052 (clock-out/isearch).

## 16. Open Questions

- OQ-S050-1: `org-query` в редакторе — **дефолт: нет** (результаты —
  outline-спаны; эквиваленты isearch/occur/replace уже есть). Пересмотр —
  запрос владельца.
