# T-379: Outline/списки — C-v залипает (snap-back по stale-проекции, устранение зависимости)

- **ID:** T-379
- **Статус:** `in-progress`
- **Milestone:** вне milestone (дефект dogfood владельца, сборка `8eb3475`)
- **Связь со спецификацией:** S-058 FR-3 (страницы C-v/M-v); продолжение T-377
- **Обоснование выбора движка:** `не применимо` — арифметика скролла списков.

## Контекст

Dogfood 2026-12-11 (сборка `8eb3475`, home.org, outline, overview 144
свёрнутых): «C-v залипает, не может пройти позицию; двигается как-будто по
outline заголовкам, а не по экранам; удалось пробиться только многократным
частым C-v». Журнал 12:36:07–12:36:40: 24 × `ui.outline.key
command=scroll-up-command source=ime` + 1 × scroll-down; серия медленных
нажатий (~2 с) без продвижения, затем частая серия (~150–400 мс) — продвинуло.

Root-cause: продолжение T-377. `snapPageEdge` читает `layoutInfo` ПОСЛЕ
анимации; под нагрузкой проекция stale → cut ≈ высоте страницы → доводка
откатывает окно назад. T-377 (withFrameNanos + guard `cut < first.size`)
снизил частоту, но не устранил: одиночные нажатия завершают snap-back,
а частая серия отменяет его следующей анимацией (scroll mutex) — отсюда
«пробиться только частым C-v». Guard не спасает при высоких строках
(cut ≈ страница < size высокой строки) и при многокадровом отставании.

## Решение

Доводка НЕ читает `layoutInfo` после анимации вообще: считается из снимка
видимых строк ДО анимации + фактически потреблённого `animateScrollBy`
смещения (оно возвращается вызовом). Строка j после скролла:
`offset(j) − consumed`; первая строка, пересекающая верхний край, если
срезана сверху (cut > 0) — докрутка назад на cut. `cut < size` по построению.
Строки вне снимка (вверх за край / вниз за страницу) — доводки нет (0f):
ошибочный snap-back невозможен конструктивно. Цена: M-v вверх обычно без
доводки (верхняя строка может остаться срезанной — как нижняя в Emacs).

## Описание работы

- `PageScroll.snapCutPx(visible, consumed, viewportStartOffset): Float` —
  чистая арифметика (JVM-тесты).
- `animateScrollPage`: снимок `visibleItemsInfo` + `viewportStartOffset` ДО;
  `consumed = animateScrollBy(...)`; `consumed == 0f` → выход (край);
  `snapCutPx` → докрутка; `withFrameNanos` на выходе сохранён (pageCursor).
  `snapPageEdge` удалён.
- Тесты: PageScrollTest (snapCutPx: типичный вниз/выровненный/край/вверх/
  за пределами снимка; cut < size всегда); Robolectric outline — 25 × C-v
  на 150 строках: монотонно вперёд, конец достигается (нет залипания);
  существующие T-377 тесты (строго вперёд + burst) зелёные.

Запреты: не менять дистанцию страницы (rowsDistancePx/distancePx), point-кламп,
ScrollState-вариант (версии/clocktable), редактор (S-047/T-376).

## Acceptance criteria

- AC-1: серия одиночных C-v в outline (overview, длинный файл) двигает окно
  на страницу за нажатие, БЕЗ возвратов/залипания; M-v симметрично (без
  откатов); конец файла достигается.
- AC-2: доводка ≤ высоты срезанной строки всегда (по построению, JVM-тесты);
  края списка без «подталкивания».
- AC-3: регресс не сломлен: T-377 тесты, agenda/occur/search страницы
  (общий animateScrollPage), point-кламп.
- AC-4: тесты зелёные (JVM + Robolectric + instrumented outline); Maestro-
  подсеть со скролл-флоу.
- AC-5: dogfood владельца на home.org (overview) подтверждён.

## Dogfood-чек-лист

1. home.org в outline (всё свёрнуто): медленные одиночные C-v (~раз в 2 с)
   — каждый листает окно вперёд на экран, залипания/возвратов нет. (AC-1)
2. M-v назад — без откатов/прыжков; повторный C-v после M-v — вперёд. (AC-1)
3. Листание до конца файла: конец достигается, дальше — инертно (без
   «подталкивания»). (AC-2)
4. В суженном поддереве и после occur-прыжка C-v — тот же ровный ход. (AC-3)
5. Повестка и *Occur*: C-v/M-v — страницы как прежде. (AC-3)

## Необходимые тесты

- JVM `PageScrollTest`: snapCutPx (вниз/вверх/край/вне снимка/инвариант cut).
- Robolectric `OutlineScreenRobolectricTest`: `pageDown_neverSticks…`
  (150 строк, 25 × C-v, монотонность + достижение конца); T-377 тесты.
- Instrumented: `OutlineScreenTest` (R-INSTR).
- Maestro: `00,30,30b,30c,38,39a,70,80,99,101,fold_persist` (списки со
  скроллом) + затронутые по результатам.

## Риски

- M-v вверх без доводки → верхняя строка может быть срезана (осознанно,
  как нижняя в Emacs; зафиксировано в спеке S-058 примечанием при закрытии).
- Общий animateScrollPage (agenda/occur/search) — подсеть Maestro + JVM.

## Зависимости

- От: S-058 FR-3, T-377 (прежний фикс). На: dogfood владельца.

## Оценка сложности

S–M (1 файл + тесты; shared-код — подсеть).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/keys/PageScroll.kt`
- `app/src/test/java/com/example/andromacs/ui/keys/PageScrollTest.kt`
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по dogfood владельца (C-v залипает, 8eb3475); root-cause: stale-layout snap-back пережил T-377; решение — snap из before-снимка + consumed |
| 2026-12-11 | Круг 1 (primary qwen4-max): snapCutPx + animateScrollPage без post-animation layoutInfo; PageScrollTest 19/19 (+7), outline Robolectric 95/95 (pageDown_neverSticks), instrumented OutlineScreenTest, Maestro 11/11 (00,30,30b,30c,38,39a,70,80,99,101,fold_persist). Ревью R-REVIEW-IND PASS 0/0/1 ([отчёт](../reviews/T-379-page-snap-stale-review.md)): minor-1 (dangling KDoc snapPageEdge) закрыт; комментарии AgendaCursorFocusTest обновлены, класс прогнан зелёный (рекомендация ревью). Оговорка N2: Robolectric не воспроизводит device-stale — мутационный смысл у JVM-инварианта cut<size, device — dogfood |