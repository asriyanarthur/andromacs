# T-368: occur-edit apply — cross-buffer/save-pipeline, конфликты, M-x/паритет

- **ID:** T-368
- **Статус:** `done` (2026-12-11, 1 круг; код `d00779e`; старт по команде
  владельца 2026-12-10 «начни делать задачи в оптимальном для тебя порядке…
  по очереди»; после T-367 `11c8ac5`; ревью пакета — T-369)
- **Milestone:** M86
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  FR-1 (M-x)/FR-5/FR-6/FR-7, TC-4; [ADR-0026](../adr/0026-occur-edit-batch-apply.md)
  п.2/3/7; [ADR-0023](../adr/0023-engine-computes-app-writes.md)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin; запись —
  существующий save-pipeline (CAS) или открытый буфер редактора;
  Rust-ядро не затрагивается (R-ENGINE).

## Контекст

Write-path: `core/io/src/main/java/com/example/andromacs/core/io/save/SavePipeline.kt`
(`SaveOutcome` Saved/Conflict/Error), SAF-адаптер
`app/src/main/java/com/example/andromacs/core/mirror/SafSavePipeline.kt`;
паттерн точечной записи — `MirrorPlanningRepository.setPlanning`
(`app/.../feature/planning/MirrorPlanningRepository.kt` L46–95: mirror
bytes → правка → `saveRepository.save`). Конфликт записи — поведение S-051
(refresh+журнал, без диалога; решение владельца 2026-12-10, M84).
`OccurSnapshot.sourceRevision == null` для dirty-редактора; источник может
быть открытым буфером (`BufferRegistry`, `BufferView.EDITOR/OUTLINE`).
Ядро/клавиши — T-366/T-367.

## Описание работы

1. Apply-репозиторий occur-edit (паттерн `MirrorPlanningRepository`):
   резолв цели в момент apply — открытый буфер редактора для `sourcePath` →
   additive cross-buffer entry point правки `EditorBuffer` (буфер dirty,
   файл не пишется; одна undo-запись на пакет — `C-/` возвращает все
   строки, ред. F-6 ревью); буфера нет → stale-токен (текущая ревизия
   файла != `sourceRevision` → Refused до guard, ред. F-2) → mirror bytes →
   line edits (apply-plan T-366) → `saveRepository.save` штатным
   fingerprint-CAS (без параметра ревизии: `sourceRevision` — токен
   stale-детекта, не параметр записи, ред. F-1); revision null и буфера
   нет → Refused «источник недоступен». Buffer-path — stale-токен:
   счётчик правок буфера (аддитивный счётчик VM и поле снапшота; растёт
   на любую правку, вкл. undo/redo) изменился со скана → Refused.
2. Конфликты (порядок: stale-токен → content guard → freshness mirror vs
   manifest/`SaveOutcome.Conflict`): любой отказ → отказ всего пакета,
   выход в read-only, правки отбрасываются с явным сообщением, снапшот
   пересканируется тем же запросом (источник недоступен — stale-снапшот),
   журнал (S-051, без диалога; ред. F-4); сообщение причины в UI
   (T-367 модель).
3. Успех apply: снапшот обновлён (тексты строк + spans перескан T-366 +
   метаданные: `sourceRevision` — новая ревизия из `SaveOutcome.Saved` /
   новое значение счётчика, stale-флаг, `sourceView`; ред. F-5 — второй
   цикл правок+apply без ложного stale), выход в read-only occur; журнал
   `ui.occur.edit_apply applied=N|refused=…`; abort —
   `ui.occur.edit_abort discarded=N`, источник не тронут.
4. Lifecycle FR-7: уход с экрана/смена буфера/новый occur → отброс правок;
   поворот — правки сохраняются (состояние в VM, T-367).
5. M-x: `occur-edit-mode`, `occur-cease-edit`, `occur-abort-edit`,
   `occur-mode-goto-occurrence` в `MxCommands.forOccur()`; команда вне
   своего режима — no-op + сообщение (ред. F-8); паритет-страж
   keymap↔registry (паттерн S-062, мутационный контроль; mode-зависимый
   `C-c C-c`: goto в read-only / cease в edit, ред. F-8).
6. Тесты: JVM (резолв цели/stale-токен/guard/lifecycle/журнал/метаданные/
   undo-пакет) + instrumented (apply в открытый редактор → буфер dirty +
   `C-/` отменяет пакет; apply в файл → одна запись, индекс обновлён;
   stale-отказ, вкл. сдвиг строк при дубликатах; состояние после отказа;
   повторный apply).

## Уточнения контракта (primary, старт 2026-12-11)

1. **Резолв цели (уточнение FR-5 за рамками текста спеки):** живой буфер
   редактора — источник истины, если он dirty ИЛИ загружен с текущей
   ревизией зеркала; ЧИСТЫЙ буфер, отстающий от зеркала
   (`loadedMirrorRevision != текущей ревизии`), цель не получает — пакет
   идёт в файл (буфер перезагрузится на следующем входе по `loadOnEnter`).
   Иначе правки поверх устаревшего чистого буфера ушли бы в файл через
   диалог конфликта сохранения. **Ред. ревью M86 (находки 1, 3):** ревизия
   буфера следует его собственному успешному сохранению (иначе чистый
   сохранённый буфер выглядел «отстающим»); скан БЕЗ токена буфера + живой
   dirty-буфер → отказ `buffer_dirty`. **Круг 2 (N2):** после KEEP_THEIRS
   ревизия буфера — ревизия внешнего файла (`outcome.revision`).
2. **Счётчик правок буфера** — `EditorViewModel.editCount`: растёт на ЛЮБУЮ
   смену содержимого (набор, M-x, таблицы, mc, undo/redo, загрузка/внешняя
   перезагрузка — единая точка `publishEdited` в 8 путях публикации);
   сохранение (`markSaved`) содержимого не меняет — счётчик не двигает.
   Снапшот запоминает значение на скане (`OccurSource.editCount` читается
   вместе со строками буфера — одна пара «тексты + токен»).
3. **Пакет в буфер = одна правка:** `EditorViewModel.applyOccurEdits` —
   чистый `planApply` (guard) + один `applyMxEdit` → одна undo-запись.
   Маркер конца сужения (T-373): `editSpan: MxEditSpan?` → `editSpans:
   List<MxEditSpan>` (один span на строку пакета, минимальная область
   изменения — общий префикс/суффикс); маркер складывает дельты правок до E
   и не двигается правкой скрытого хвоста слитой строки (иначе пакет
   раскрывал бы следующую задачу — класс T-373). Вызовы с одним span
   (`replaceRange`/`mxInsertText`/`applyReplacement`) — прежний путь.
   **Ревью M86 (№13) / круг 2 (N1):** курсор/mark/mc-курсоры редактора
   сдвигаются по тем же span'ам — позиция внутри заменённого куска идёт в
   конец замены С дельтами предыдущих span'ов; в точке чистой вставки стоит.
4. **Порядок file-path:** токен ревизии (до чтения источника) → чтение
   зеркала → content guard → свежесть зеркала vs манифест (паттерн
   `MirrorPlanningRepository.load`) → одна запись `save()` (штатный CAS).
   `sourceRevision == null` без буфера и без хранилища — «источник
   недоступен», источник не читается.
5. **Файловая цель — за интерфейсом** `OccurEditFileStore` (`read`:
   байты + свежесть, `write`: save-pipeline); mirror-реализация
   `MirrorOccurEditFileStore`; wiring `AppContainer.occurEditFileStore` →
   `OccurRoute(fileStore)`. В прямых вызовах/тестах без store файловый
   путь = отказ «источник недоступен» (буферный работает).
6. **Снапшот — аддитивные поля:** `sourceEditCount` (токен buffer-path),
   `scanStart`/`scanEndExclusive` (диапазон скана — сужение outline —
   чтобы перескан после отказа покрыл те же строки), `stale` (перескан не
   удался — баннер FR-O6, `OccurFreshness` учитывает флаг).
7. **Отказ → перескан тем же запросом:** корпус — живой буфер (скан
   EDITOR) либо `repository.load` (путь скана outline); источник
   недоступен — прежние строки + `stale = true`. Успех — тексты + spans
   (`rescanMatches` T-366) + метаданные (buffer: `sourceView = EDITOR`,
   `sourceRevision = null`, новое значение счётчика; file: новая ревизия
   из `SaveOutcome.Saved`).
8. **Асинхронность apply:** `ceaseEdit()` запускает сопрограмму VM; исход —
   one-shot `OccurViewModel.notice` (`OccurEditNotice(event, token)`,
   паттерн `replaceDone`), экран показывает сообщение 3 с (успех —
   primaryContainer, отказ/предупреждение — errorContainer). В полёте:
   ввод, abort и повторный `C-c C-c` инертны; уход с экрана в полёте — слот
   обновляется (источник уже изменён), уведомление не показывается;
   `kill *Occur*` в полёте — слот не воскрешается. **Ред. ревью M86
   (находки 5, 6):** abort в полёте возвращает `null` (инертен) — экран не
   показывает «Правки отброшены»; живость сессии читается непосредственно
   перед публикацией уведомления (уход во время перескана). **Круг 2:**
   слот перепроверяется ПОСЛЕ перескана (новый occur за время rescan не
   затирается); спаны файла пересчитываются ДО записи.
9. **M-x:** квартет `occur-edit-mode`/`occur-cease-edit`/
   `occur-abort-edit`/`occur-mode-goto-occurrence` — `MxCommands.OCCUR_FILE`
   (только OCCUR, паттерн `EDITOR_FILE`/`AGENDA_FILE`); константы
   `OCCUR_CMD_*` = идентификаторы реестра; журнал `ui.mx.command
   target=buffer`. Диспетчер `runMxCommand` перенесён ниже локальных
   функций экрана (порядок объявлений Kotlin). Команда вне своего режима
   (`occur-edit-mode` в edit; `cease`/`abort`/`goto` вне своего) — no-op +
   сообщение (ред. F-8). Паритет — `OccurKeymapParityTest` (полный перебор
   аккордов обеих карт, mode-зависимый `C-c C-c`).
10. **Журнал:** `ui.occur.edit_apply applied=N` (в т.ч. `0` — выход без
    dirty, §8) / `refused=<token>`: `source_revision_changed`,
    `buffer_edited`, `mirror_stale`, `conflict`, `line_changed`,
    `line_missing`, `source_unavailable`, `save_error`. **Ред. ревью M86:**
    `buffer_dirty`, `line_unsupported`; `save_error` — только сбой самой
    записи (сбой до записи → `source_unavailable`).
11. **Расхождение формулировки спеки/ADR («`C-/` в редакторе»):** клавиша
    `C-/` в редакторе НЕ связана (undo — ↶ в строке статуса или M-x
    `undo`, T-031). Пакет = одна undo-запись, один шаг undo возвращает все
    строки; чек-лист T-369 п.1 переформулирован.

## Acceptance criteria

- AC-1: TC-4 — резолв цели (буфер/файл/недоступен), stale-токен (ревизия
  файла/счётчик правок буфера, вкл. сдвиг строк при дубликатах),
  all-or-nothing guard, lifecycle-отброс, журнал apply/abort; spans
  перескан; метаданные после успеха + повторный apply (ред. F-5).
- AC-2: источник — открытый редактор: apply правит буфер (dirty), файл не
  пишется; одна undo-запись на пакет — `C-/` в редакторе возвращает все
  строки (ред. F-6); сохранение редактора записывает правки
  (интеграционный тест).
- AC-3: источник — файл без редактора: одна запись save-pipeline (штатный
  fingerprint-CAS, без параметра ревизии), индекс/повестка обновлены;
  байты вне dirty-строк сохранены.
- AC-4: stale/изменённая строка → отказ всего пакета + журнал, без диалога
  и частичной записи (S-051); после отказа — read-only occur, правки
  отброшены с явным сообщением, перескан тем же запросом (источник
  недоступен — stale-снапшот) (ред. F-4).
- AC-5: M-x-команды в реестре/журнале, команда вне режима — no-op +
  сообщение; паритет-страж зелёный (mode-зависимый `C-c C-c`);
  save-pipeline контракты не изменены.

## Definition of done

AC выполнены; unit + connected затронутых классов (R-INSTR); docs обновлены;
коммит Conventional; ревью пакета — T-369. Круги/модель — в историю.

## Dogfood-чек-лист

Не применимо (продуктовый dogfood — T-369).

## Необходимые тесты

- unit `:app`: apply-репозиторий (фейки save/буферов), lifecycle, паритет;
- unit `:core:io` — регресс без правок (контракты не меняются);
- instrumented: `OccurScreenTest`-кейсы apply/отказ (с T-367).

## Результат (2026-12-11, круг 1)

Реализация полная (контракт + уточнения 1–11):

- **Apply-ядро** — `OccurEditApplier` (новый, `feature/occur`): резолв цели
  в момент apply (живой буфер редактора → файл), stale-токены в порядке
  FR-5 (ревизия файла до чтения источника → счётчик правок буфера), guard
  all-or-nothing (`planApply` T-366), свежесть зеркала vs манифест, одна
  запись `save()`; исход — `OccurApplyOutcome.Applied(snapshot, count,
  toBuffer)` / `Refused(reason)` (8 причин — значения, не исключения).
- **Файловая цель** — интерфейс `OccurEditFileStore` + mirror-реализация
  `MirrorOccurEditFileStore` (паттерн `MirrorPlanningRepository`);
  wiring `AppContainer.occurEditFileStore` → `OccurRoute(fileStore)`.
- **Cross-buffer entry point** — `EditorViewModel.applyOccurEdits`: одна
  правка буфера = одна undo-запись; маркер EGV (T-373) — `editSpans` с
  минимальной областью изменения каждой строки.
- **Счётчик правок буфера** — `EditorViewModel.editCount` (8 путей
  публикации через `publishEdited`; save не двигает) + read-only
  `loadedMirrorRevision` (резолв «чистый буфер отстаёт от зеркала»).
- **VM/экран**: асинхронный `ceaseEdit()`, one-shot `notice`, перескан
  после отказа тем же запросом (диапазон скана сохранён), выход режима
  после того как экран получил новый снапшот (без кадра с прежними
  текстами), `stale`-флаг снапшота для недоступного источника; сообщения
  результата (primaryContainer) и отказа (errorContainer).
- **M-x/паритет**: квартет `MxCommands.OCCUR_FILE` (14 команд палитры),
  `OCCUR_CMD_*` = id реестра, no-op + сообщение вне режима,
  `OccurKeymapParityTest` (полный перебор аккордов, mode-зависимый
  `C-c C-c`, мутационный контроль).
- **Снапшот**: аддитивные `sourceEditCount`, `scanStart`,
  `scanEndExclusive`, `stale`; `OccurFreshness` учитывает `stale`.

Тесты (JVM, новые): `OccurEditApplierTest` 18, `EditorViewModelOccurApplyTest`
14, `OccurKeymapParityTest` 6, `MirrorOccurEditFileStoreTest` 4;
`OccurViewModelTest` +9 (10 новых, seam-тест снят), `OccurFreshnessTest` +2,
`OccurLauncherTest` +2, `MxCommandsTest` +1 (счётчики палитры 50→54,
OCCUR 10→14, диспетчер). Instrumented `OccurScreenTest` 60→66: seam-тест
переписан (`ceaseWithoutAFileSource_refusesAndExits`), ЙЦУКЕН-хорд-тест —
под apply; новые — apply в файл (one write, строки outline обновились),
apply в буфер редактора (файл не пишется, один undo возвращает пакет),
отказ по ревизии (перескан, без записи), выход без dirty, M-x-квартет
(вход/abort/no-op вне режима), M-x goto. Полнота connected 527 → **533**.

### Мутационный контроль (7 мутаций, red → green)

| # | Мутация | Red |
|---|---|---|
| M1 | stale-токен ревизии отключён | 2 (applier: внешняя вставка строки с дубликатами; VM: отказ по ревизии) |
| M2 | счётчик правок буфера не проверяется | 2 (applier + VM: BUFFER_EDITED) |
| M3 | чистый буфер-отстающий получает пакет | 1 (apply идёт в файл, буфер не тронут) |
| M4 | пакет правится построчно (много undo-записей) | 5 (один undo-шаг возвращает пакет; счётчик = +1; маркер) |
| M5 | маркер: span всей строки вместо минимальной области | 2 (скрытый хвост слитой строки раскрывается; видимый префикс) |
| M6 | сохранение двигает счётчик | 1 |
| M7 | уведомление после ухода с экрана | 1 |

### Самопроверка AC

- **AC-1 (TC-4):** резолв цели — `OccurEditApplierTest` (буфер/файл/
  недоступен/буфер-отстающий/скан без буфера); stale-токены — там же
  (ревизия до чтения источника, вкл. сдвиг строк с дубликатами; счётчик:
  правка после скана, undo/redo); guard — `LINE_CHANGED`/`LINE_MISSING`
  (файл и буфер); lifecycle — `OccurViewModelTest` (leave в полёте, inert
  в полёте, kill слота); журнал — `applied=N`/`refused=<token>`; spans —
  `file success updates the snapshot texts spans and revision`;
  метаданные + повторный apply — `second cycle after a buffer/file apply`.
- **AC-2:** `EditorViewModelOccurApplyTest` (dirty, одна undo-запись,
  redo, отдельность от ранних правок, байты BOM/CRLF, save пишет
  применённые строки) + instrumented
  `editMode_ceaseAppliesToTheEditorBuffer_undoReturnsTheWholePackage`.
- **AC-3:** `file applies as ONE write with every byte outside the dirty
  lines preserved` (CRLF+BOM), `MirrorOccurEditFileStoreTest` (делегирование
  save — штатный CAS, контракты `:core:io` не менялись); индекс/повестка —
  штатный `save()` (существующий путь, без изменений); instrumented
  `ceaseAppliesToTheFile_readOnlyWithTheSavedLines` (outline показывает
  сохранённую строку).
- **AC-4:** `ceaseEdit_refusedByRevision_rescansExitsAndNotifies`,
  `…refusedWithUnreadableSource_marksTheSnapshotStale`,
  `…withoutAFileStore_refusesAsUnavailable`; conflict/save error — applier;
  без диалога и частичной записи — `writes == 0` во всех отказных тестах;
  instrumented `ceaseRefusedWhenTheSourceChanged_rescansAndExits`.
- **AC-5:** `MxCommandsTest` (реестр/диспетчер/алиасы/OCCUR-only),
  `OccurKeymapParityTest` (паритет, mode-зависимый `C-c C-c`, мутация);
  прочие поверхности — `EditorKeymapParityTest`, `AgendaKeymapParityTest`
  зелёные без правок ожиданий; instrumented `occurMx_editCommands_…`,
  `readOnly_mxGotoOccurrence_…`. Контракты save-pipeline не изменены
  (`git diff -- core/io` пуст).

### Проверки

| Проверка | Результат |
|---|---|
| JVM точечный (occur/mx/editor VM/parity, 30 классов) | 408/408 |
| Мутационный контроль (7 мутаций) | red→green, 7/7 пойманы |
| Instrumented OccurScreenTest (66) | 66/66, 0 fail (1 м 51 с) |
| Instrumented регресс: Occur + 11 editor-классов (EditorViewModel — все пути публикации) | 191/191, 0 fail (4 м 11 с) |
| Maestro точечный 00,99,101 (read-only occur без регресса) | PASS 3/3 (2 м 09 с) |
| Visual light/dark: сообщение «Применено», палитра с квартетом | PASS — `build/visual-sanity/occur-edit-t368/` |
| Одноразовый Maestro zz-флоу (M-x occur-edit-mode → `inputText` → M-x occur-cease-edit → outline показывает строку) | PASS light + dark; флоу удалён после прогона |
| `check.sh` (cargo + JVM test/lint/assembleDebug) | SUCCESS (`:app` JVM 1549/0, 115 классов) |

**Maestro-урок для флоу T-369 (TC-6):** механика «M-x вход → `inputText`
→ M-x apply» работает (палитра — тап по описанию; после закрытия палитры
фокус возвращается хосту ввода, коммит идёт в строку). Матчер
`text` — полносовпадающий regex (п.17): в occur строка = текст снапшота
(`XYZ.*Текст…`), в outline та же строка идёт с лидирующими отступами —
нужно `.*XYZ.*Текст…` (первый прогон zz-флоу упал именно на этом, продукт
работал). В палитре `*Occur*` запрос «occur» теперь оставляет 4 пункта
квартета — фильтровать по полному id (`occur-edit-mode`).

## Риски

- Гонка «буфер закрыли/открыли между scan и apply» → резолв в момент apply,
  guard по содержимому цели, отказ с подсказкой.
- Dirty-редактор источника → apply только в буфер; файл не пишется (тест).
- Cross-buffer API задевает активный редактор → additive entry point,
  регресс существующих классов редактора.

## Зависимости

- От: T-366, T-367; на: T-369.

## Оценка сложности

M–L (1,5–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/occur/…` (apply-репозиторий, новый)
- `app/src/main/java/com/example/andromacs/feature/editor/EditorViewModel.kt` (additive entry point)
- `app/src/main/java/com/example/andromacs/feature/buffer/BufferRegistry.kt` (резолв/обновление снапшота)
- `app/src/main/java/com/example/andromacs/feature/mx/MxCommands.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt` (wiring)
- тесты `:app` (unit + instrumented)

## Точка возобновления

Задача закрыта 2026-12-11 (круг 1, код `d00779e`, docs `7e861c1`). Следующая
— **T-369** (гейт M86): Maestro-флоу occur-edit (механика и матчеры —
§ Результат «Maestro-урок для флоу T-369»), полный гейт (полнота 533),
независимое ревью пакета (diff `ad7002a^..d00779e`), деплой + dogfood
(чек-лист 7 пунктов; формулировки п.1/п.2 уточнены), закрытие M86.
Старт — по слову владельца. Контур остановлен в конце блока.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
| 2026-12-10 | Контракт уточнён по ревью постановки S-065 (F-1/F-2/F-4/F-5/F-6/F-8): штатный fingerprint-CAS вместо «CAS по sourceRevision», stale-токен до guard, состояние после отказа, метаданные после успеха, undo-пакет, mode-зависимый паритет |
| 2026-12-11 | Ред. круга 2 ревью M86 (T-369): уточнения 1/3/8 — ревизия после KEEP_THEIRS, сдвиг курсора по span'ам (N1), перепроверка слота после перескана, спаны до записи |
| 2026-12-11 | Ред. ревью M86 (фикс-круг T-369): уточнения 1/8/10 — ревизия буфера следует сохранению, скан без токена + dirty-буфер → `buffer_dirty`, abort в полёте инертен и молчит, уведомление только живой сессии, токены `buffer_dirty`/`line_unsupported`, `save_error` только для записи |
| 2026-12-11 | Круг 1 (primary, glm-5.4): старт по команде владельца; уточнения контракта 1–11 (резолв «чистый буфер-отстающий», счётчик правок `editCount`, `editSpans` маркера EGV, интерфейс файловой цели, поля снапшота, перескан, асинхронный apply/notice, M-x-квартет, журнал; «`C-/` в редакторе» не связан — чек-лист T-369 поправлен); реализация + JVM +56 + instrumented +6; мутации 7/7 red→green; OccurScreenTest 66/66, регресс Occur+editor 191/191, Maestro 00/99/101 3/3, visual light/dark, check.sh SUCCESS; коммит `d00779e`; статус done |
