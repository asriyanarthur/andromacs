# T-369: гейт M86 — occur-edit (Maestro, перф, ревью, деплой, dogfood)

- **ID:** T-369
- **Статус:** `in-progress` (старт 2026-12-11 — команда владельца «приступи
  к следующей задаче из тех которые можно взять»; S-065 accepted 2026-12-10
  «ок по постановке»; порядок M85→M86, после T-368)
- **Milestone:** M86 (закрывающая)
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  AC-1…AC-7
- **Обоснование выбора движка:** `не применимо` — гейт/деплой (R-ENGINE).

## Контекст

Финальная задача пакета M86 (T-366…T-368). Полный регресс-гейт — на пакет
(docs/15 § «Режимы разработки» п.5); деплой после коммита (R-DEPLOY); независимое ревью пакета
(R-REVIEW-IND); закрытие — «принимаю» владельца по dogfood-чек-листу.

## Описание работы

1. Новый Maestro-флоу occur-edit (номер — следующий свободный в `.maestro/`,
   зафиксировать при исполнении): occur → M-x `occur-edit-mode` (тап по
   описанию палитры) → `inputText`-правка → M-x `occur-cease-edit` →
   проверка строки источника (через outline/редактор); трассировка (R-TRACE);
   одноразовый прогон автором `--only 00,<новый>` до гейта.
2. Полный гейт: `scripts/check.sh` → `scripts/connected-shard.sh`
   (EXPECTED_TOTAL обновить) → полный Maestro шардингом ×2 → check-90 →
   перф-замер (occur 1000 строк, правка 50, apply — реестр таймингов; базы
   docs/11 до/после) → visual light/dark.
3. Независимое ревью пакета (R-REVIEW-IND): вход — S-065 + контракты
   T-366…T-368 + diff диапазона; отчёт в `docs/reviews/`; blocker/major
   закрыты до закрытия M86.
4. Деплой (R-DEPLOY): сборка после коммита → `cp` в папку тестирования →
   shasum → строка в реестре → dogfood-чек-лист владельцу.
5. Закрытие: архив M86, STATE/BACKLOG, отчёт пакета (круги/делегации/находки).

## Фикс-круг находок ревью (R-REVIEW-IND, отчёт [M86-S-065-review.md](../reviews/M86-S-065-review.md))

Ревью 2026-12-11: **0 blocker / 2 major / 12 minor**. Major и 8 minor
исправлены до полного гейта; репродьюсеры — тесты круга, мутационный
контроль: каждый фикс снят → red. 3 minor отложены как OQ (вне M86), один
закрыт doc-правкой. Круг входит в T-369 (паттерн M84/M85: ревью → фиксы → гейт).

- **1 (major) — чистый буфер, сохранённый после загрузки, считался
  «отстающим»:** `loadedRevision` обновлялся только в `load()` → после
  сохранения ревизия буфера оставалась прежней → `behind = true` → пакет шёл
  в ФАЙЛ (буфер не dirty, undo пакета нет) либо ложно отклонялся как
  `source_unavailable` для скана по грязному буферу. Фикс: `loadedRevision`
  следует успешному сохранению буфера (`save()`/`MineSaved`, содержимое не
  менялось в полёте). Побочно (S-041 FR-B5): `loadOnEnter` больше не
  перезагружает чистый буфер после его собственного сохранения.
- **2 (major) — DEL/insert по UTF-16-единице резали суррогатные пары:** emoji
  → непарный суррогат → `?` в файле. Фикс: `deleteBackward` удаляет кодпоинт;
  `insert`/`withPoint` не ставят point между половинами пары.
- **3 — скан без токена буфера + живой dirty-буфер:** отказ `buffer_dirty`
  (дубликаты строк проходили content guard); подсказка «сохраните буфер или
  выполните occur из редактора».
- **4 — mark в редактируемой строке не сдвигался** (`M-w` копировал «top
  bod»): `occurMarkColumnAfterEdit` — маркер держится за текстом (Emacs).
- **5 — abort в полёте apply показывал «Правки отброшены»:** `abortEdit()`
  возвращает `Int?` (`null` — инертен), экран молчит.
- **6 — «висячее» уведомление после ухода во время перескана:** живость
  edit-сессии читается непосредственно перед публикацией.
- **7 — point после abort/отказа уезжал на следующую строку:** кламп к строке
  edit-сессии.
- **8 — одинокий CR в строке EDITOR-скана → IAE → «ошибка записи»:** отказ
  значением `line_unsupported` (примитив записи превратил бы CR в перенос).
- **10 — подсветка dirty-строки по спанам скана съезжала:** спаны считаются
  по отредактированному тексту (та же query).
- **13 — курсор/mark/mc редактора-цели не сдвигались под дельту пакета:**
  сдвиг через span'ы правки + `selectionRequest`.
- **14 — сбой чтения ревизии выдавался за «ошибку записи»:** `save_error` —
  только сбой самой записи; сбой до записи — `source_unavailable`.
- **Справочно:** спека/ADR говорили «`C-/` в редакторе» — док-правка (undo —
  ↶/M-x `undo`); в abort/leave-тесты добавлен `writes == 0` (AC-3).

### Самопроверка фиксов (R-DISCIPLINE)

| Находка | Фикс (файл) | Проверка (мутация → red) |
|---|---|---|
| 1 | `EditorViewModel`: `loadedRevision` после save/MineSaved | JVM `OccurEditApplierTest` +2, `EditorViewModelOccurApplyTest` +1 (ред. 1 тест) — 2 + 2 red |
| 2 | `OccurEditState`: кодпоинтный DEL, границы пар | `:core:editor` `OccurEditStateTest` +5 — 2 + 2 red |
| 3 | `OccurEditApplier`: `BUFFER_DIRTY` | `OccurEditApplierTest` +1 — red |
| 4 | `OccurScreen.applyEdit` + `occurMarkColumnAfterEdit` | JVM `OccurEditRowLogicTest` +7; instrumented `editMode_markAfterPointShiftsOnInsert_mwCopiesTheWholeLine` — red |
| 5 | VM `abortEdit(): Int?`; экран молчит | JVM `ceaseEdit_whileAnApplyIsInFlight_isInert`; instrumented `editMode_abortWhileApplyInFlight_doesNotClaimDiscard` — 1 + 1 red |
| 6 | VM `sessionAlive()` перед публикацией | JVM `leaveDuringThePostRefusalRescan_dropsTheNotice` — red |
| 7 | `OccurScreen`: кламп point к строке сессии | instrumented `editMode_abortKeepsPointOnTheEditedLine` — red |
| 8 | `OccurEditApply.planApply`: `Refused(UNSUPPORTED_LINE)` | `:core:editor` `OccurEditApplyPlanTest` +1 — red; `OccurEditApplierTest` `LINE_UNSUPPORTED` |
| 10 | `OccurScreen`: спаны dirty-строки | JVM `OccurEditRowLogicTest` +2; instrumented `editMode_spansOfADirtyRowFollowTheEditedText` — red |
| 13 | `EditorViewModel.shiftPointForPackage` | JVM `EditorViewModelOccurApplyTest` +4 — 3 red |
| 14 | Applier: try вокруг write; VM catch → `source_unavailable` | JVM `OccurViewModelTest` +2 — 1 + 1 red |

### Отложенные (вне гейта; OQ — S-065 §16 и реестр OPEN-QUESTIONS)

- **9** — аппаратные key-события: символ по таблице раскладки, не
  `getUnicodeChar` (не-US раскладки/Caps Lock/AltGr) — слой S-060, UK
  владельца шлёт коммиты IME — **OQ-S065-6**.
- **11** — файловый путь apply вне общего `mirrorMutex`; `SAVE_ERROR` после
  recovery-копии — системный вопрос save-pipeline (паттерн
  `MirrorPlanningRepository`) — **OQ-S065-5**.
- **12** — невалидный UTF-8 вне dirty-строк переписывается через U+FFFD —
  дефолт «источник — валидный UTF-8» (S-065 §9) — **OQ-S065-4**.
- Наблюдение: `EmacsMotion` `C-b`/`C-f` считают UTF-16-единицы во всех
  списочных поверхностях (данные occur-edit не портятся) — **OQ-S065-7**;
  `OccurEditKeysTest.mutation_*` — слабый контроль (не дефект продукта).

## Круг 2 ревью (R-REVIEW-IND, отчёт [M86-S-065-review-round2.md](../reviews/M86-S-065-review-round2.md))

Проверка фикс-круга: из 14 находок круга 1 закрыты 10, частично 1 (№13),
отложены 3 (OQ-S065-4…6 — допустимо). Фиксы внесли **1 major + 5 minor** —
исправлены тем же кругом:

- **N1 (major)** — `shiftPointForPackage`: позиция внутри заменённого куска
  теряла дельты предыдущих span'ов (курсор/mark уезжали строкой выше). Фикс:
  `result − offset + span.from + replacementLength`; в точке чистой вставки
  позиция стоит (Emacs, insertion-type nil).
- **N2** — `TheirsLoaded` (KEEP_THEIRS): `loadedRevision = outcome.revision`.
- **N3** — колонка point при выходе из edit-режима считалась из offset'ов
  (строки выше тоже правились) → пара (row, col) edit-сессии.
- **N4** — после поворота пара (row, col) восстанавливается эффектом входа +
  `rememberSaveable`. Instrumented-теста нет (честный пропуск): харнесс
  `OccurScreenTest` не эмулирует recreate (nav-состояние харнесса не
  saveable); уровень VM покрыт (`OccurViewModelTest`, поворот).
- **N5** — mark: диапазон правки ТОЧНЫЙ (обе операции occur-edit правят в
  point), не выведенный из префикса/суффикса — повторяющиеся символы.
- **N6** — движения occur не оставляют point между половинами суррогатной
  пары (вперёд — за пару, прочие — перед ней); DEL после `C-f` над emoji
  удаляет emoji, после `C-b` — символ перед ним (Emacs).
- Наблюдения ревьюера (внесены): спаны пересчитываются ДО записи файла;
  слот перепроверяется после перескана; KDoc `OccurEditState.revert()`;
  FR-5/§8 спеки.

| Находка | Фикс (файл) | Проверка (мутация → red) |
|---|---|---|
| N1 | `EditorViewModel.shiftPointForPackage` | JVM `EditorViewModelOccurApplyTest` +3 — 2 + 1 red |
| N2 | `EditorViewModel`: ветка `TheirsLoaded` | JVM `OccurEditApplierTest` +1, `EditorViewModelTest` (+ассерт) — 1 + 1 red |
| N3 | `OccurScreen`: `lastEditCol`, кламп по паре | instrumented `editMode_abortAfterEditingARowAbove_keepsThePointColumn` — red |
| N4 | `OccurScreen`: эффект входа + `rememberSaveable` | код-ревью (теста нет — см. выше) |
| N5 | `OccurScreen.applyEdit` + `occurMarkColumnAfterEdit(mark, old, from, to, new)` | JVM `OccurEditRowLogicTest` (переписан, 9) |
| N6 | `OccurScreen.movePoint`/`setPointAt` + `occurCharBoundary` | JVM `OccurEditRowLogicTest` +2; instrumented +2 (C-f над emoji — мутация red) |

`check.sh` SUCCESS: `:app` JVM 1582/0 (117 классов; было 1575), `:core:editor`
475/0; instrumented OccurScreenTest 74/74 + регресс 6 классов редактора
96/96; полнота connected 538 → 541.

## Гейт-находки (авторские прогоны)

- **Флоу 111, часть C** — E2E-закрепление major 1: «правка в редакторе →
  M-x save-buffer → occur из этого же редактора → правка → apply» →
  «Применено строк: 1 — буфер не сохранён», undo снимает только пакет
  (флаги modeline `-UUU`/`*UUU` отличают clean/dirty). Авторский прогон
  PASS (4 м 46 с); на сборке ДО фикс-круга — FAIL ровно на этом ассерте
  (пакет ушёл в файл) — red→green на уровне E2E.
- **D-1 (наблюдение, предсуществующее — не M86):** после возврата из
  `*Occur*` (✕) в редактор поле НЕ в фокусе при видимой клавиатуре — ввод не
  доходит до тапа по полю; то же при входе в редактор из outline.
  Подтверждено на сборке без фикс-круга (APK до `68883c6`): тот же симптом.
  Все флоу с набором тапают поле (50/97/110); часть C — тап по узлу
  `editor-text`. Исправление — отдельная задача слоя ввода (S-060/T-329),
  сообщить владельцу.
- **Урок Maestro:** `tapOn: point` при открытой клавиатуре попадает в неё,
  а не в поле; `inputText` требует фокуса поля (узел с текстом/id), иначе
  ввод теряется молча. Запрос regex-диалога предзаполнен (`lastOccurQuery`)
  — перед новым запросом `eraseText`.

## Перф-замер гейта (S-065 §10; 2026-12-11, тихий эмулятор)

Проба `OccurScreenTest.perfProbe_thousandRows_fiftyEdits_oneFileWrite`
(3 прогона, разброс ≤ 3 мс): корпус 6000 строк ≈ 1,07 МБ, «token» в каждой
6-й → ровно 1000 совпадений (лимит снапшота, без усечения — скан проходит
весь файл).

| Операция | Замер | База/бюджет |
|---|---|---|
| Скан `OccurScan` (1,07 МБ → 1000 строк) | cold 15 мс, warm 12 мс | ≤ 300 мс/МБ (S-041 §10) — запас ×20 |
| Коммит в OCCUR_EDIT при 1000 строках (пересборка буфера O(снапшота)) — 50 коммитов | avg 34 мс, max 50 мс (33–35 по прогонам) | read-only `C-n` при тех же 1000 строках (путь M83): avg 40 мс, max 150 мс — фактор 0.8–0.9, не хуже |
| Движение `C-n` в edit-режиме — 49 | avg 37 мс, max 100 мс | то же |
| Apply 50 dirty-строк в файл (1,07 МБ, одна запись; fake-store без SAF I/O, с хэшем fingerprint) | 116 мс, `writes = 1` | одна запись на пакет (S-065 §6) |

Строка — в [docs/11](../11-performance.md) § «Гейт-базы»; существующие базы
гейта не менялись (пути `outline.load`/`flatten` код M86 не трогал).

## Acceptance criteria

- AC-1…AC-7 S-065 подтверждены прогонами и владельцем.
- AC-8: полный гейт зелёный; перф-замер в реестре таймингов и отчёте.
- AC-9: ревью пакета проведено, blocker/major закрыты; деплой в реестре;
  дерево чистое.

## Definition of done

AC выполнены; docs обновлены (STATE ≤80, BACKLOG без done-строк, архив M86,
CHANGELOG ≤3 строк); коммиты Conventional; handoff (R-HANDOFF).

## Dogfood-чек-лист

1. Occur из редактора (`M-s o`) → `e` → правка строки набором → `C-c C-c` →
   строка изменена в редакторе (dirty), occur read-only с новым текстом и
   сообщением «Применено строк: N — буфер не сохранён»; сохранение редактора
   записывает файл; один шаг undo в редакторе (↶ в строке статуса или M-x
   `undo`; клавиша `C-/` в редакторе не связана — T-031) отменяет весь
   пакет (все строки разом — ред. T-368).
2. Occur из outline (файл не открыт) → `e` → правки 2–3 строк → `C-c C-c` →
   файл записан один раз, строки в outline/повестке обновились; повторный
   `e` → правка → `C-c C-c` — второй apply успешен (ложного stale нет).
   Нюанс резолва цели (T-368): «не открыт» = буфер редактора этого файла не
   жив в сессии; если файл открывали редактором и не закрывали его буфер,
   правки уходят в БУФЕР (сообщение «буфер не сохранён»), файл пишет
   сохранение редактора — как в п.1.
3. `e` → правки → `C-c C-k` → источник не тронут, строки occur прежние.
4. Изменить файл извне (другое приложение/синк) → `C-c C-c` → отказ с
   сообщением, правки отброшены, occur read-only с пересканированным
   снапшотом, частичной записи нет.
5. `C-c C-c` в read-only occur → прыжок к вхождению (как RET).
6. Newline при правке обрезается; Backspace в начале строки не склеивает;
   номер строки не редактируется.
7. Уход с экрана occur с dirty-правками → возврат: правки отброшены
   (подтверждение не спрашивается).

## Необходимые тесты

Новый Maestro-флоу + полный гейт (п.2); точечные перезапуски —
`--only 00,<затронутые>` (R-RERUN).

## Риски

- Флейки environment → testing-flaky.md перед расследованием;
- Гонки буфер/файл на apply → резолв в момент apply (T-368), тесты.

## Зависимости

- От: T-366…T-368; на: закрытие M86.

## Оценка сложности

M (1 день)

## Затронутые файлы

- `.maestro/<новый флоу>.yaml`, `scripts/connected-shard.sh` (EXPECTED_TOTAL),
  `docs/reviews/…`, `docs/history/deployments.md`, `docs/history/milestones/M86.md`,
  STATE/BACKLOG/CHANGELOG, этот файл.

## Точка возобновления

Стартовал 2026-12-11 (команда владельца). Порядок — § «Описание работы»
п.1–5; прогресс — § «История изменений» и здесь. Контур (эмулятор, демоны)
запущен. **Сделано:** п.1 (флоу 111, авторский прогон PASS), перф-проба
(S-065 §10), п.3 ревью пакета (0/2/12) → фикс-круг (major ×2 + minor ×8,
тесты red→green, мутационный контроль 15/15, `check.sh` SUCCESS — `:app`
JVM 1575/0). **Дальше:** повторное ревью фиксов → полный гейт (п.2) →
деплой (п.4) → закрытие M86 (п.5).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
| 2026-12-10 | Dogfood-чек-лист дополнен по ревью постановки S-065 (F-4/F-5/F-6): undo-пакет, второй apply, состояние после отказа |
| 2026-12-11 | T-368 закрыт: чек-лист п.1/п.2 уточнён — undo в редакторе = ↶/M-x `undo` (клавиша `C-/` не связана), «файл не открыт» = буфер редактора не жив в сессии (иначе правки идут в буфер); урок матчера для флоу TC-6 — в T-368 § Результат |
| 2026-12-11 | Старт (primary glm-5.4): команда владельца «сожми контекст и приступи к следующей задаче из тех которые можно взять» (после T-375); статус `in-progress` |
| 2026-12-11 | П.1: Maestro-флоу **№111** (`111_occur_edit.yaml`: abort, apply в файл ×2 — второй без ложного stale, apply в буфер редактора, undo-пакет); авторский прогон `--only 00,111` PASS (2 круга: pre-fill regex-диалога → `eraseText`). Перф-проба `OccurScreenTest.perfProbe_thousandRows_fiftyEdits_oneFileWrite` (полнота 533 → 534). Ревью пакета R-REVIEW-IND: [M86-S-065-review.md](../reviews/M86-S-065-review.md) — **0 blocker / 2 major / 12 minor** → фикс-круг до полного гейта |
| 2026-12-11 | Фикс-круг ревью (primary glm-5.4): major 1/2 + minor 3/4/5/6/7/8/10/13/14 исправлены (JVM +22, instrumented +4, мутационный контроль 15/15 red→green); 9/11/12 → OQ-S065-4…7; док-правка «`C-/`» (S-065, ADR-0026); visual occur-edit light/dark (TC-7); `check.sh` SUCCESS. Далее: повторное ревью → полный гейт |
