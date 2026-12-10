# T-372: тач-выделение не работает при активном mark

- **ID:** T-372
- **Статус:** `done` (2026-12-10, 1 круг; дефект dogfood владельца на сборке
  `862c265` при перепроверке п.3/п.7 M85 — п.3/п.7 подтверждены; ревью
  пакета M85 — T-365). Ожидает перепроверку владельцем на новом APK.
- **Milestone:** M85 (дефект dogfood, паттерн T-360/T-371)
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-2 (тач-выделение — законный источник региона, снимает mark);
  [S-064](../specs/S-064-multiple-cursors.md) FR-6 (тап двигает master);
  T-371 D-C (очередь эхо IME — предполагаемый источник регрессии)
- **Обоснование выбора движка:** `не применимо` — синхронизация поля/VM
  редактора; Org-семантика не затрагивается (R-ENGINE).

## Контекст

Владелец (2026-12-10, сборка `862c265`): «выделение через тач не работает
в режиме mark». Журнал сессии: `set-mark-command`/движения hardware,
`mc/mark-all-like-this` source=ime (п.3 подтверждён), новых крашей нет
(краш-лог Dec 7–8 — исторический класс T-335). Тач-выделение не
журналируется — точный сценарий восстанавливается репродьюсером.

**Подтверждено репродьюсерами (3/5 red на `862c265`):**

- **D-A (очередь эхо, оба режима):** с активным mark поле чередует
  collapsed/region программные выборки; очередь `imeEchoSelections` (≤16,
  T-371 D-C) содержит mark-регион и курсоры пути движения. Пользовательское
  тач-выделение, совпавшее с любой из них (повторное выделение того же слова
  тачем после клавиатурного региона), матчится как эхо IME и поглощается:
  `fieldValue` не обновляется, VM не уведомляется (mark не снят), следующая
  рекомпозиция/движение откатывает поле к mark-региону. Риск был предсказан
  в T-371 § Риски («та же выборка — no-op, безопасно») — для тач-выделения
  допущение неверно: событие несёт НАМЕРЕНИЕ пользователя (снять mark,
  легализовать регион для M-w), а не эхо reconciliation.
- **D-B (whole-file/narrowed молчит):** `reportSelection` делал
  `if (!windowed) return` — в whole-file/narrowed пользовательская выборка
  (тап/тач) вообще не доходила до VM: mark не снимался (S-059 FR-2),
  modeline врал, следующее движение якорилось от старого mark-региона и
  затирало тач-регион. Предсуществующий дефект (не регрессия T-371).
  home.org владельца — оконный (журнал `perf.editor.window`), но whole-file
  путь воспроизведён репродьюсером `wholeFile_markActive_longClickOtherWord`.

## Описание работы (фикс)

1. **D-A (очередь эхо):** жестовый observer поля (Initial-pass `pointerInput`,
   уже есть для date-picker) на `awaitFirstDown` чистит `imeEchoSelections`:
   тач на поле — намерение пользователя, не эхо IME; пользовательская
   выборка, совпавшая с недавней программной (mark-регион/курсор пути),
   применяется, а не поглощается. Программные записи (`issueFieldSelection`/
   синк-эффекты) наполняют очередь заново — эхо после потреблённых коммитов
   снова под guard'ом (T-371 D-C не регрессирует).
2. **D-A (no-event):** Compose НЕ стреляет `onValueChange` при неизменившемся
   диапазоне (long-press слова, уже выделенного mark-регионом) — observer на
   тап/long-press (drag ≤ touchSlop) вызывает `onClearMark()` (S-059 FR-2).
   Скролл/fling (drag > slop) mark не трогает.
3. **D-B (whole-file/narrowed):** `reportSelection` (composition == null)
   вызывает `onSelectionChanged(origin + start, origin + end)` — та же
   семантика снятия mark, что оконный путь. Композиция не трогается (коммит
   пришлёт апдейт без composition).

## Acceptance criteria

- AC-1: `EditorTouchSelectionTest` зелёный: при активном mark тач-выделение
  (long-click слова) применяется — поле держит тач-регион, mark снят
  (`editor-mark-modeline` исчез), в т.ч. когда тач-регион совпадает с
  mark-регионом; whole-file и оконный режим.
- AC-2: регресс editor-классов зелёный без правок ожиданий
  (включая `EditorRegionMotionTest` 6/6 — фикс T-371 жив); JVM editor +
  check.sh зелёные.
- AC-3: Maestro точечный (00,50,97,90) PASS.
- AC-4: мутационный контроль: откат фикса → репродьюсы red.

## Definition of done

AC выполнены; docs обновлены; коммит Conventional; деплой итерационный
(владелец перепроверяет тач-выделение); ревью пакета M85 (T-365) включает
диапазон. После подтверждения владельца — закрытие M85 (п.3/п.7 уже
подтверждены 2026-12-10).

## Dogfood-чек-лист

Перепроверка владельцем на новом APK:
1. `C-SPC` → `C-f`×N (регион растёт) → long-click ДРУГОГО слова —
   тач-выделение слова применяется, mark снят (modeline региона исчез).
2. `C-SPC` → `C-f`×N по слову → long-click ТОГО ЖЕ слова — выделение
   живёт, mark снят, `M-w` копирует слово.
3. Тач-выделение без mark (контроль) — работает как прежде.
4. Большой файл (>150 КиБ): п.1–2 в оконном режиме.
5. Регресс T-371: `C-SPC` → `C-f`/`C-n` быстрым темпом — регион растёт.

## Необходимые тесты

- instrumented `EditorTouchSelectionTest` (новый, репродьюсеры);
- регресс: EditorRegionMotionTest/EditorKeysTest/EditorMarkKillRingTest/
  EditorMultiCursorTest/EditorMultiCursorWindowedTest/
  EditorWindowedNarrowedTest/EditorMxCommandsTest/EditorFindReplaceTest/
  EditorScreenStateTest;
- JVM `:app` editor-пакет; Maestro 00,50,97,90.

## Риски

- Различение эха/пользовательской выборки не должно вернуть дефект T-371
  D-C (поздние эхо после коммита откатывают курсор) — регресс
  EditorRegionMotionTest обязателен.
- Тач-жест в instrumented может отличаться от устройства (IME/toolbar);
  при расхождении — adb-репро на эмуляторе + уточнение сценария у владельца.

## Зависимости

- От: dogfood M85 (сборка 862c265); на: закрытие M85 (T-365).

## Оценка сложности

S–M (≤1 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorTouchSelectionTest.kt` (новый)

## Результат (2026-12-10, круг 1)

- Репродьюсеры `EditorTouchSelectionTest` **7/7** (whole-file/оконный ×
  другое слово / то же слово / тап в queued-курсор / mc-тап двигает master /
  контроль без mark). До фикса — 3/5 red (D-A same-word ×2, D-B whole-file
  other-word); mc-тап и tap-queued добавлены для мутационной проверяемости.
- Регресс editor-классов **115/115** без правок ожиданий (10 классов,
  включая T-371 `EditorRegionMotionTest` 6/6 — фикс T-371 жив).
- **Мутационный контроль (3 мутации, red→green):**
  - M1 откат D-B (`reportSelection` whole-file → `return`) →
    `wholeFile_mc_tapMovesMaster` red (master не двигается, fan-out не от тапа).
  - M2 откат observer `onClearMark()` → оба same-word red (Compose не стреляет
    `onValueChange` при неизменившемся диапазоне — mark не снят).
  - M3 откат `imeEchoSelections.clear()` на тач-down → `tapAtQueuedCursor` +
    `mc_tapMovesMaster` red (выборка, совпавшая с очередью, поглощается).
  - Все восстановлены, 7/7 green.
- check.sh: **SUCCESS** (JVM + lint + assembleDebug).
- Maestro точечный (00,50,97,90): **4/4 PASS**, check-90 FAIL=0
  (оконный large-edit, PSS 213 МБ).
- Visual sanity: не применимо — изменение синхронизации выборки (поведение),
  без дельты layout/theme/новых контролов; выборка проверена instrumented
  (ассерты TextRange/modeline) и Maestro editor-флоу.

## Точка возобновления

Задача закрыта 2026-12-10 (круг 1, коммит `b4243ee`). Фикс зелёный:
репродьюсеры 7/7, регресс editor-классов 115/115 (T-371 жив), мутации 3/3
red→green, check.sh SUCCESS, Maestro 00/50/97/90 PASS. Деплой итерационный (`b4243ee`) —
[реестр](../history/deployments.md); владелец
перепроверяет тач-выделение по чек-листу выше. П.3/п.7 M85 подтверждены
владельцем 2026-12-10 — закрытие M85 (T-365) после подтверждения T-372.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по замечанию владельца (тач-выделение в режиме mark, сборка 862c265); гипотеза D-A — очередь эхо T-371 поглощает пользовательскую выборку |
| 2026-12-10 | Круг 1 (primary, qwen4-max): репродьюсеры подтвердили D-A (очередь эхо + no-event Compose) и D-B (whole-file reportSelection молчал); фикс — чистка очереди на тач-down, onClearMark на жесте, репорт выборки в VM для whole-file; 7/7, регресс 115/115, мутации 3/3, check.sh SUCCESS, Maestro 4/4; статус done |