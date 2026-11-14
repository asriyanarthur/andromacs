# T-162: Фикс оконного редактора — десинхронизация координат fieldValue ↔ окно

- **ID:** T-162
- **Статус:** `done` (2026-11-14 — root-cause: scroll feedback-loop +
  ложный `changed`; invariant `fieldValueWindow`; scroll→window отчёт отключён
  (возврат — отдельной задачей); JVM AC-1/AC-2 зелёные; финал гейта T-161
  подтвердил на эмуляторе: сохранение побайтовое, окно стабильно — 5 событий
  `perf.editor.window` вместо 2196)
- **Milestone:** M36
- **Связь со спецификацией:** [S-029](../specs/S-029-windowed-editor.md) AC-2
  (байт-в-байт); [ADR-0020](../adr/0020-windowed-editor.md) §3/§4; данные —
  T-161 «Раунд 1»
- **Обоснование выбора движка (ADR-0017 §4):** нативно; Emacs не участвует.

## Контекст (данные гейта T-161, раунд 1)

Набор в оконном редакторе **портит документ**: маркер, набранный в одной
позиции, размазан по файлу («T» — строка 1, 11 строк — граница окна ~400,
хвост — у EOF 10431); воспроизведено независимо от Maestro чистым
`adb shell input text`. Окно телепортируется `start` 0 ↔ 10439; **2196 событий
`perf.editor.window` за 20 символов** (shifts 417→523) — явный feedback-loop.
Краша/ANR нет (AC-1 выполнен), сохранение проходит — но байты недопустимо
изменены (AC-2 FAIL).

## Гипотезы root-cause (проверить по коду, не чинить вслепую)

1. **Рассинхрон координатных систем:** текст поля (`fieldValue`) соответствует
   окну `fieldValueWindow`, а `submitText`/`onValueChange` могут применять
   `value.text` к **свежему** `editWindow`-пропу (или наоборот): если VM
   опубликовала сдвиг окна, а перепись `fieldValue` ещё не прошла
   (recomposition/composing/pendingWindowSync), `onWindowTextChanged(editWindow,
   старыйТекст+символ)` пишет текст СТАРОГО окна в диапазоне НОВОГО — вставка
   уезжает. Инвариант: **правка применяется только к окну, которому фактически
   соответствует текущий `fieldValue.text`**; при несовпадении — синхронизация
   до правки или отложение.
2. **Scroll feedback-loop:** `snapshotFlow { scrollState.value }` →
   `localTop = pixels / lineHeight` → `onWindowScrolledToLine(window.startLine
   + localTop)`: при смене окна `scrollState.maxValue`/значение меняются
   скачком (коррекция `scrollTo(value − delta×lineHeight)`), следующий виток
   snapshotFlow считает `localTop` по НОВОМУ scroll, но СТАРОМУ
   `latestEditWindow` (rememberUpdatedState догоняет на следующем кадре) →
   ensureVisible уводит окно к EOF → текст поля переписывается → скролл
   корректируется → цикл (2196 событий).
3. **`changed = value.text != text`** в `onValueChange`: `text` — уже от нового
   окна → сравнение даёт ложное `changed`/ложный `submitText`.

## Описание работы

1. Восстановить инвариант координат (гипотезы 1/3): все вызовы
   `onWindowTextChanged`, `reportSelection`, `PendingDatePick`, сравнение
   `changed` — строго в системе координат `fieldValueWindow`/
   `fieldValueStartOffset`; при расхождении с пропом — не применять правку до
   синхронизации (или отклонить stale-вызов; решение обосновать).
2. Убрать feedback-loop (гипотеза 2): scroll-репорты — только при
   стабильной паре (окно, scroll), подавление во время `pendingWindowSync`/
   коррекции скролла; сдвиги окна — чанками (единицы на сеанс набора, не
   тысячи). Проверить `lastWindowStartLine`-логику коррекции.
3. **Регрессионные unit-тесты** на чистых функциях/VM: (а) публикация нового
   окна во время «набора» — правка уходит в старое окно или откладывается,
   документ не портится; (б) последовательность «сдвиг окна → коррекция
   скролла → snapshotFlow» не порождает повторный сдвиг (счётчик сдвигов
   ограничен); (в) сценарий гейта: 20 вставок подряд в середине окна —
   итоговый буфер = исходный + ровно вставленный текст (побайтово, JVM).
4. Поведение ≤150 КиБ и narrowing-режима (S-017) не менять; существующие
   тесты без ослаблений.

## Acceptance criteria

- AC-1: сценарий (в) зелёный на JVM: имитация набора 20+ символов с периодическими
  сдвигами окна даёт побайтово корректный документ.
- AC-2: число `perf.editor.window`-событий на сеанс набора — единицы/десятки
  (чанки), не тысячи (unit-тест на счётчик сдвигов).
- AC-3: `:core:editor:test`, `:app:testDebugUnitTest` — 0 failures, старые
  ассерты целы.
- AC-4: на эмуляторе (tester, перезапуск T-161): набор маркера → файл
  отличается ТОЛЬКО маркером (check-90.sh зелёный), флоу 90 стабилен.

## Definition of done

- AC-1…AC-3 (AC-4 — tester); обновлён только этот файл; коммит — primary.

## Риски

- Фикс «в лоб» (блокировать все сдвиги во время набора) ухудшит UX у границы
  окна → приемлемо временно: корректность важнее, чанк-сдвиг восстановим после.

## Зависимости

- От: T-158/T-159 (код), T-161 раунд 1 (данные); на: перезапуск гейта T-161
  (совместно с T-163).

## Оценка сложности

M

## Затронутые файлы

- `app/.../feature/editor/EditorScreen.kt`, `EditorViewModel.kt` (+тесты)

## Запреты

- НЕ менять core/editor-контракты T-156/T-157 (баг найдётся там — остановись и
  опиши); НЕ трогать `.maestro/*` (T-163 параллельно); НЕ запускать
  эмулятор/check.sh/Maestro; НЕ коммитить; docs — только свой task-файл.

## Отчёт о фиксе (2026-11-14)

### Root-cause: цепочка (гипотезы 2 + 3, не 1)

1. `EditorScreen`, scroll-коллектор `snapshotFlow { scrollState.value }`:
   `line = fieldValueWindow.startLine + pixels/lineHeight` →
   `onWindowScrolledToLine(line)`.
2. Синхронизирующий `LaunchedEffect` после сдвига переписывает
   `fieldValue = TextFieldValue(text, …)` и **сразу** корректирует скролл
   (`scrollState.scrollTo(value − delta×lineHeight)`); Compose вдобавок делает
   bring-into-view каретки.
3. `scrollState.value` меняется → коллектор эмитит, но
   `rememberUpdatedState(fieldValueWindow)` ещё на кадр отстаёт: `line`
   считается как **новый старт окна + старый/новый scroll** → значение уезжает
   на ~chunk (200 строк).
4. `onWindowScrolledToLine` → `ensureVisible` сдвигает окно ещё на chunk →
   шаг 2 → шаг 3: ratchet по 200 строк (0→200→400→…→EOF; журнал: start 0↔10439,
   2196 `perf.editor.window`).
5. Окно ушло от каретки; при переписи `absoluteSelection` клампится в новое окно
   (`localSelection`), и следующие символы вставляются у края окна. Плюс
   `onValueChange` сравнивал `value.text != text` с **пропом нового окна** —
   ложный `changed` и лишние `submitText` в моменты рассинхрона. Итог гейта:
   «T» на строке 1, хвост на ~400, остаток у EOF.

Гипотеза 1 (правка через чужое окно) не была первичной: `submitText` уже
использовал `fieldValueWindow`; но без фикса петли `fieldValueWindow` успевал
разъехаться с кареткой, что и давало «вставку не туда».

### Что изменено (`EditorScreen.kt`, `EditorViewModel.kt`)

- **Scroll→window отчёт отключён** (удалён `snapshotFlow`-коллектор). Окно
  двигается только кареткой (`reportSelection` → `onSelectionChanged` →
  `ensureVisible`) чанками, единицы за сеанс набора. Возврат chunked-scroll —
  отдельной задачей (T-162 §Риски: корректность важнее; UI-регрессия известна).
- **`changed`** теперь сравнивается с собственным предыдущим текстом поля
  (`value.text != fieldValue.text`), а не с пропом окна.
- **Инвариант координат:** `submitText`/`reportSelection`/`PendingDatePick`
  работают только с `fieldValueWindow`/`fieldValueStartOffset` — окном,
  которому фактически принадлежит `fieldValue.text`. При сдвиге окна перепись
  `fieldValue` и `fieldValueWindow` выполняется даже если текст совпал
  (pathological identical lines).
- **VM `onWindowTextChanged`:** правка применяется к переданному окну (всегда
  валидная согласованная пара `(window, text)`), контроллер ре-анкорится на
  него (`setWindow`) — stale-вызов после публикации нового окна не может
  записать старый текст в новый диапазон; вызовы вне narrowing-границ
  отклоняются; undo-снапшот фиксирует переданное (видимое) окно.
- Стартовая каретка в оконном режиме — начало окна (не конец 400-строчного
  окна), чтобы первый ввод шёл в видимую область.
- Composing-guard (T-158 follow-up) сохранён; `pendingScrollLine` удалён вместе
  с коллектором.

### Тесты (JVM)

- `typing with cursor-driven window shifts keeps the document byte-exact`:
  21 вставка у каретки с чанк-сдвигом окна → буфер = исходный + ровно маркер
  (побайтово), `windowShifts <= 5`.
- `late edit from the previous window re-anchors instead of corrupting the new
  range`: сдвиг опубликован, поле ещё старое, поздняя правка применяется к
  старому окну, документ корректен, `windowShifts <= 2`.
- Существующие VM/UI/навигационные тесты без ослаблений.

### Верификация

`JAVA_HOME=… ./gradlew :core:editor:test :app:testDebugUnitTest
:app:assembleDebug` — BUILD SUCCESSFUL; `:core:editor` 210/0, `:app` unit 359/0.
Эмулятор/check.sh/Maestro не запускались (запрет; AC-4 — tester/T-161).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-14 | Создано по итогам гейта T-161 (раунд 1) |
| 2026-11-14 | Фикс: отключён scroll→window feedback-loop, инвариант `fieldValueWindow`, `changed` по тексту поля, ре-анкор VM; JVM AC-1/AC-2 зелёные |
| 2026-11-14 | Подтверждено гейтом T-161: сохранение побайтовое (check-90 10/10), окно стабильно (5 событий вместо 2196 телепортов) — статус `done` |
