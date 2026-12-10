# T-366: occur-edit ядро — OccurEditState, apply-plan, guards

- **ID:** T-366
- **Статус:** `done` (2026-12-10, 1 круг; старт по команде владельца
  «продолжай разработку»; M85 dogfood ожидается — R-DEBT 1 из 2, M86 не
  зависит от неподтверждённого поведения M85; спека
  [S-065](../specs/S-065-occur-edit-mode.md) accepted 2026-12-10; вход —
  ревью спеки/ADR выполнено 2026-12-10, находки F-1…F-11 закрыты;
  ревью пакета — T-369)
- **Milestone:** M86
- **Связь со спецификацией:** [S-065](../specs/S-065-occur-edit-mode.md)
  FR-2/FR-5 (модельная часть), TC-1/TC-2;
  [ADR-0026](../adr/0026-occur-edit-batch-apply.md) (accepted)
- **Обоснование выбора движка:** `не применимо` — нативно/Kotlin, чистое
  ядро; Org-семантика/Rust-ядро не затрагиваются (R-ENGINE).

## Контекст

`*Occur*` — read-only снапшот: `OccurSnapshot`
(`app/src/main/java/com/example/andromacs/feature/buffer/BufferRegistry.kt`
L43–50: sourcePath, sourceView, query, matches, truncated, sourceRevision;
`null` для dirty-редактора), `OccurMatch(line, text, spans)`
(`core/parser/src/main/java/com/example/andromacs/core/parser/OccurScan.kt`
L12–16 — одна запись на строку, абсолютный номер). `ListBuffer`
(`core/editor/.../ListBuffer.kt`) immutable, мутаций нет. Emacs-эталон
(31.1 `replace.el`): правка текста строки, префикс read-only, newline
обрезается; у нас — batch apply (ADR-0026).

## Описание работы

1. `OccurEditState.kt` (новый, `core/editor`, чистый JVM): отредактированный
   текст по абсолютному номеру строки, point внутри строки, dirty-множество;
   операции insert/deleteBackward/newline-обрезка (по первый `\n`)/no-join
   (Backspace в начале строки инертен); вход/выход edit-состояния.
   Edit-state — единственный владелец текстов в OCCUR_EDIT; point/mark —
   offset'ы ListBuffer, пересобранного из отредактированных текстов
   (пересборка — T-367, S-065 FR-2, ред. F-3 ревью); при укорачивании
   строки mark/point внутри неё клампятся к её концу.
2. Apply-plan (чистый): `planApply(snapshot, edits, targetKind, target)`
   → `Applied(buffer)` | `Refused(reason, line)`; принимает вид цели +
   строки цели, резолв цели (буфер/файл/недоступен) — T-368 (ред. F-10
   ревью); content guard по каждой dirty-строке (текущий текст строки
   цели == snapshot-текст), all-or-nothing; байты вне dirty-строк и
   разделители сохранены (переиспользовать примитивы `EditorBuffer`/
   line-ending-сохранения). **Уточнение контракта (primary, старт):**
   носитель строк цели — `EditorBuffer` (строки + разделители + BOM +
   финальный newline): побайтовая сохранность на голом `List<String>`
   невыразима; `target.lines` = «строки цели», `Applied.buffer.lines` =
   «newLines». `targetKind` — контекст для T-368 (резолв/stale-токен),
   на чистый план не влияет. Зависимость `core:editor → core:parser`
   (main) добавляется для переиспользования `OccurMatch`/`ContentSearch`
   (прецедент `core:emacs`/`core:io`; ADR-0009 соблюдён — оба pure JVM,
   циклов нет).
3. Перескан spans изменённых строк тем же запросом (переиспользовать
   `OccurScan`/`ContentSearch` построчно, без полного рескана).
4. JVM-тесты TC-1/TC-2 + мутационный контроль.

## Acceptance criteria

- AC-1: TC-1 — вставка/удаление/newline-обрезка/no-join/point/dirty;
  номер строки не редактируется.
- AC-2: TC-2 — apply-plan чистый (вид цели + строки цели; резолв — T-368):
  guard all-or-nothing (расхождение любой строки → Refused), побайтовое
  сохранение вне правок (CRLF/BOM/финальный newline).
- AC-3: spans перескан — строки без совпадений остаются, spans корректны.
- AC-4: `ListBuffer`/`OccurScan`/`OccurSnapshot` не изменены (аддитивность);
  существующие тесты `:core:editor`/`:core:parser` зелёные без правок.

## Definition of done

AC выполнены; тесты зелёные; docs обновлены; коммит Conventional; ревью
пакета — T-369. Круги/модель — в историю.

## Результат (2026-12-10, круг 1)

- `OccurEditState.kt` (новый, `core/editor`): `OccurEditState` (immutable;
  тексты по абсолютному номеру, point line+column, dirty-множество;
  insert с обрезкой по первый `\n`/`\r`, deleteBackward no-join, withPoint
  с клампом, revert; enter-фабрика), `OccurApplyTargetKind`,
  `OccurApplyPlan` (Applied/Refused LINE_CHANGED/LINE_MISSING),
  `OccurEditApply.planApply` (guard all-or-nothing по snapshot-тексту до
  записи; один проход `replaceRanges` — разделители/BOM/финальный newline
  побайтово вне правок) и `rescanMatches` (ContentSearch, regex только по
  dirty-строкам; переставшие совпадать остаются с пустыми spans).
- Зависимость `core:editor → core:parser` (main) — для
  `OccurMatch`/`ContentSearch`; прецедент `core:emacs`/`core:io`, ADR-0009
  соблюдён (оба pure JVM), циклов нет.
- Тесты: `OccurEditStateTest` **18** + `OccurEditApplyPlanTest` **20** = 38
  новых, зелёные с первого прогона; `:core:editor`/`:core:parser` полные —
  green без правок существующих тестов (AC-4); `check.sh` SUCCESS.
- **Мутационный контроль** (3 мутации, red→green): (1) отключена
  newline-обрезка → 4 теста red; (2) отключён content guard → 3 теста red
  (вкл. double-apply «guard против snapshot-текста»); (3) dirty не
  снимается при возврате к оригиналу → 1 тест red. Восстановлено, green.
- R-INSTR/Maestro/visual — не применимо: чистое JVM-ядро, app-код/UI/
  testTags не затронуты (честный SKIP). Деплой — на гейте T-369 (паттерн
  M85: T-362…T-364 без промежуточного деплоя; поведение APK не меняется).
- Самопроверка AC: AC-1 — OccurEditStateTest (insert/delete/truncation/
  no-join/point/dirty + абсолютные номера); AC-2 — OccurEditApplyPlanTest
  (guard all-or-nothing, CRLF/BOM/mixed/финальный newline, чистый план);
  AC-3 — rescan-тесты (4) + end-to-end state→plan→rescan; AC-4 — git diff
  только контрактные файлы, ListBuffer/OccurScan/OccurSnapshot не тронуты.

## Dogfood-чек-лист

Не применимо (чистое ядро); продуктовая проверка — T-367/T-368/T-369.

## Необходимые тесты

- unit `:core:editor`: `OccurEditStateTest`, `OccurEditApplyPlanTest`.

## Риски

- Расхождение с Emacs-семантикой → канон S-065 §5/§8 + replace.el (локальный
  бандл Emacs 31.1); отступления зафиксированы ADR-0026.
- Line-endings в apply → тесты-инварианты (ADR-0020 §3 паттерн).

## Зависимости

- От: S-065 accepted; независимое ревью S-065/ADR-0026 — вход
  задачи (R-REVIEW-IND); на: T-367, T-368.

## Оценка сложности

M (1–1,5 дня)

## Затронутые файлы

- `core/editor/src/main/java/com/example/andromacs/core/editor/OccurEditState.kt` (новый)
- `core/editor/src/test/java/com/example/andromacs/core/editor/…` (новые тесты)

## Точка возобновления

Задача закрыта 2026-12-10 (круг 1). Следующая — **T-367** (клавиши/UI/ввод
OCCUR_EDIT): ядро готово — `OccurEditState.enter(matches)`,
`state.texts` для пересборки ListBuffer, `withPoint` для тапа/движений,
`OccurEditApply.planApply/rescanMatches` для T-368. Контракт T-367 —
[файл](T-367-occur-edit-keys-ui.md).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (S-065 proposed) |
| 2026-12-10 | S-065 accepted («ок по постановке»); статус todo |
| 2026-12-10 | Контракт уточнён по ревью постановки S-065 (F-3/F-10/F-11): edit-state — владелец текстов, кламп mark/point; planApply чистый (вид цели + строки, резолв — T-368); ADR accepted |
| 2026-12-10 | Круг 1 (primary, qwen4-max): старт по «продолжай разработку»; уточнение контракта — носитель строк цели `EditorBuffer` (байтовая сохранность), `targetKind` — контекст T-368; зависимость core:editor→core:parser (main); реализация + 38 тестов + мутационный контроль (3 мутации red→green); check.sh SUCCESS; коммит `ad7002a`; статус done |
