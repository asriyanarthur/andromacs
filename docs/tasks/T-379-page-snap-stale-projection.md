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

**Круг 2 (итог, решение владельца):** страница — **короткая прямая анимация
(100 мс, линейная)** в нужную сторону, БЕЗ snap-back и доводки по layoutInfo:
«сделай чтобы анимация не была такая странная; в Emacs он всегда вниз уходит
и всё». Страница — по ЦЕЛИКОМ видимым строкам (window-height): средняя
высота × (полные строки − 2). Верхняя строка может остаться срезанной — как
нижняя в Emacs. Возврата/залипания нет конструктивно. Debug `ui.page.debug`
(distance/before/after) — временно, до подтверждения dogfood.

Отклонённые варианты круга 2: мгновенный scrollToItem — краш
«performMeasureAndLayout during measure layout» при вызове внутри кадра
(пойман instrumented-репродьюсером); snapCutPx (круг 1) — не помог на
устройстве.

История круга 1 (не помогло, заменено кругом 2): доводка из before-снимка +
consumed устраняла stale-чтение, но владелец на устройстве (19a3dc1)
по-прежнему видел залипание и «вниз, потом вверх» (сама анимация + snap) —
устранено снятием snap и заменой spring на короткий линейный tween.

## Описание работы

- `animateScrollPage` (LazyListState): `rows = visibleItemsInfo.filter(isRow)`;
  пусто → инертно; `fullRows` = строки целиком в viewport; `distance =
  средняя высота × pageRows(fullRows)`; `animateScrollBy(±distance,
  tween(100, LinearEasing))`; БЕЗ snap; `withFrameNanos` на выходе
  (pageCursor).
- Удалены: `snapPageEdge`, `snapCutPx`, `distancePx`, `rowsDistancePx`
  (пиксельная дистанция-фолбэк/доводка больше не нужны).
- Тесты: PageScrollTest — pageRows/textDistancePx/clamp (8); Robolectric
  outline — `pageDown_neverSticks` + T-377 тесты (фикстура burst 120 строк:
  иначе burst у края); instrumented OutlineScreenTest
  (pageDown_realRender_series — замеры кадров; урок: Thread.sleep кадры
  тест-клока не двигает — mainClock.advanceTimeBy).

Запреты: не менять point-кламп, ScrollState-вариант (версии/clocktable),
редактор (S-047/T-376). Дистанция страницы — меняется по решению владельца
(круг 2: полные строки × средняя высота, tween 100 мс).

## Acceptance criteria

- AC-1: серия одиночных C-v в outline (overview, длинный файл) двигает окно
  на страницу за нажатие, БЕЗ возвратов/залипания; M-v симметрично (без
  откатов); конец файла достигается.
- AC-2: никакого «вниз-вверх»: страница — короткая прямая анимация (100 мс)
  в нужную сторону, без snap-back; верхняя строка может остаться срезанной
  (как нижняя в Emacs); края списка инертны.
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

- JVM `PageScrollTest`: pageRows/textDistancePx/clampIndex (8; пиксельная
  доводка удалена — snapCutPx-тесты круга 1 сняты вместе с функцией).
- Robolectric `OutlineScreenRobolectricTest`: `pageDown_neverSticks…`
  (150 строк, 25 × C-v, монотонность + достижение конца); T-377 тесты.
- Instrumented: `OutlineScreenTest` (R-INSTR).
- Maestro: `00,30,30b,30c,38,39a,70,80,99,101,fold_persist` (списки со
  скроллом) + затронутые по результатам.

## Риски

- Страница по полным строкам × средняя высота: на повестке с заголовками/
  часовыми линиями — приближение Emacs, подсеть Maestro.
- Debug-лог `ui.page.debug` — временный, снять после подтверждения dogfood.
- Мгновенный scrollToItem отклонён (краш внутри кадра) — не возвращать.

## Зависимости

- От: S-058 FR-3, T-377 (прежний фикс). На: dogfood владельца.

## Оценка сложности

S–M (1 файл + тесты; shared-код — подсеть).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/keys/PageScroll.kt`
- `app/src/test/java/com/example/andromacs/ui/keys/PageScrollTest.kt`
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
  (pageDown_realRender_series — репродьюсер/замеры на реальном рендере)
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaCursorFocusTest.kt`
  (комментарии под снятие snap)
- `.opencode/agents/reviewer.md`, `.opencode/agents/architect.md`
  (наследование модели основной сессии — поле model убрано)
- `docs/15-agent-workflow.md` (маршрутизация), `docs/history/process-notes.md`
- `docs/specs/S-058-emacs-keys-all-modes.md` (шапка — правка T-379)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по dogfood владельца (C-v залипает, 8eb3475); root-cause: stale-layout snap-back пережил T-377; решение — snap из before-снимка + consumed |
| 2026-12-11 | Круг 1 (primary qwen4-max): snapCutPx + animateScrollPage без post-animation layoutInfo; PageScrollTest 19/19, outline 95/95, Maestro 11/11. Ревью PASS 0/0/1 (minor закрыт); AgendaCursorFocusTest зелёный. Оговорка N2: Robolectric не воспроизводит device-stale |
| 2026-12-11 | Dogfood 19a3dc1: НЕ ПОМОГЛО — залипает; при открытой IME «вниз, потом вверх». Замеры на эмуляторе (pageDown_realRender_series): серия ровная (16 строк/нажатие) — устройство отличается; урок методики: Thread.sleep не двигает тест-клок Compose (кадры шагать mainClock.advanceTimeBy) |
| 2026-12-11 | Круг 2 (primary qwen4-max; причина: спека — решение владельца «как в Emacs, всегда вниз»): страница — короткая ПРЯМАЯ анимация (tween 100 мс, LinearEasing) по дистанции «средняя высота × (полные строки − 2)», snap-back УДАЛЁН; snapPageEdge/snapCutPx/distancePx/rowsDistancePx удалены; debug ui.page.debug оставлен до dogfood. Мгновенный scrollToItem отклонён внутри круга (краш «performMeasureAndLayout during measure layout» внутри кадра). Процесс: reviewer/architect — наследование модели основной сессии (поле model убрано). Гейт: JVM 8/8 + outline 95/95, instrumented OutlineScreenTest + AgendaCursorFocusTest, Maestro 11/11. Дельта-ревью PASS 0/0/2 ([отчёт](../reviews/T-379-page-snap-stale-review.md)): minor-2/3 (документарные) закрыты; N8 (debug — снять после dogfood), N9 (device-залипание не воспроизводится на эмуляторе — подтверждение только dogfood владельца) |