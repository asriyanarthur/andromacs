# Независимое ревью T-379 — C-v залипает: snap страницы из before-снимка (без stale-проекции)

> **Круг 2 (дельта, итог):** dogfood круга 1 (19a3dc1) НЕ помог — владелец:
> «сделай чтобы анимация не была такая странная; в Emacs он всегда вниз уходит
> и всё». Круг 2 заменяет подход: `animateScrollBy(±distance, tween(100,
> LinearEasing))` БЕЗ snap; страница = средняя высота × (ЦЕЛИКОМ видимые − 2);
> snapCutPx/snapPageEdge/distancePx/rowsDistancePx удалены. Раздел «Круг 2
> (дельта)» в конце файла. Вердикт круга 2: **PASS** (blocker 0 / major 0 /
> minor 2); minor круга 1 закрыт (ссылка обновлена, но см. Minor 2 круга 2).

- **Тип:** R-REVIEW-IND (docs/15-agent-workflow.md), свежий контекст (только спека +
  контракт + diff; история реализации не запрашивалась).
- **Вход:** S-058 шапка (правка T-379) + FR-3; контракт
  `docs/tasks/T-379-page-snap-stale-projection.md`; `git diff HEAD` (HEAD=707a4f2)
  по PageScroll.kt / PageScrollTest.kt / OutlineScreenRobolectricTest.kt /
  S-058 / BACKLOG / STATE / CHANGELOG.
- **Ревьюер:** субагент (независимый); код не правился.
- **Дата:** 2026-12-11.

## Вердикт: **PASS**

- **blocker: 0 · major: 0 · minor: 1** (+ наблюдения).
- Фикс корректен: доводка больше НЕ читает `layoutInfo` после анимации; считается
  из immutable-снимка видимых строк ДО + фактически потреблённого `consumed`.
  `cut < size` по построению → ошибочный snap-back на страницу конструктивно
  невозможен (сигнатура дефекта T-377/T-379 устранена). Дистанция/point-кламп/
  ScrollState-вариант не тронуты; регресс-пользователи (agenda/occur/search/
  outline) сохранены. M-v вверх без доводки — осознанная, задокументированная
  в спеке цена, НЕ противоречит FR-3.
- Minor: устаревшая KDoc-ссылка `[snapPageEdge]` на удалённую функцию.

## Ограничения ревью (честно)

- Shell **частично** доступен: `git diff`/`git log` исполнены (литеральная
  верификация diff против HEAD и `7aa954f`-контекста не требовалась — diff снят
  против HEAD=707a4f2). `gradlew`/`adb`/`maestro`/`git status` — `permission
  denied`. **Тесты ревьюером не исполнялись**: JVM PageScrollTest 19/19,
  Robolectric 95/95, instrumented, Maestro 11/11 — заявлены автором, не
  верифицированы. Вердикт основан на статическом анализе + ручной проверке
  арифметики по каждому JVM-кейсу. AC-4 (зелёные прогоны) и AC-5 (dogfood) —
  подтверждение за primary/владельцем.

## Матрица проверки

| Фокус / требование | Статус | Доказательство |
|---|---|---|
| **snapCutPx: cut < size по построению** | ✅ | PageScroll.kt:108–113: выбирается первый item с `newOffset + size > viewportStart` → `cut = viewportStart − newOffset < size` структурно; `cut > 0` → `−cut`, иначе 0f. JVM `snapCut_neverExceedsTheCutRowSize…` (высокие строки 500px, consumed 900 → −400 < 500) |
| **snapCutPx: края (consumed=0 / край / вверх / вне снимка / пустые)** | ✅ | consumed==0f→0f (107); все items выше края → цикл без match → 0f (115); вверх → первый item ниже края → cut<0 → 0f; пустой visible → 0f. JVM `snapCut_beyondSnapshotOrZero`, `snapCut_up_isNoOp`, `snapCut_smallConsumedAtBottom` — арифметика сверена вручную (все assertEquals верны) |
| **snapCutPx: contentPadding / viewportStartOffset / отрицательные offset** | ✅ | `viewportStart = info.viewportStartOffset` (= −contentPadding.top, константа); JVM кейс start=−21: consumed 821→0f (ровно), 820→−99 (срез строки 7). Отрицательные newOffset обработаны арифметикой |
| **snapCutPx: contiguous / порядок visible** | ✅ (с оговоркой N5) | итерация в порядке списка, первый match = верхний пересекающий item; Compose `visibleItemsInfo` упорядочен по index → корректно. Не сортирует сам (полагается на гарантию Compose) |
| **beforeVisible — ЖИВОЙ список или копия?** | ✅ **копия (immutable snapshot)** | `val info = layoutInfo` (158) фиксирует экземпляр `LazyListLayoutInfo` ДО; `beforeVisible = info.visibleItemsInfo` (171) — список этого экземпляра. Compose создаёт новый `LazyListLayoutInfoImpl` + новый `List<LazyListItemInfo>` (immutable data-class items) на каждый measure; старый экземпляр in-place НЕ мутирует → снимок валиден после анимации. Ключевой пункт фикса — подтверждён (см. N1) |
| **consumed==0f vs прежний after==before** | ✅ эквивалентно/робастнее | край списка: `animateScrollBy` возвращает 0 → выход без доводки (нет «подталкивания» M-v у начала / C-v у конца). Прежний `after==before` читал live-проекцию (мог быть stale); новый `consumed` — фактическая дельта, без stale. Суб-пиксельный consumed (<1px) нерелевантен (distance ≫ 1px) |
| **Дистанция / point-кламп не менялись** | ✅ | `distancePx`/`rowsDistancePx`/`textDistancePx`/`pageRows`/`clampIndex`/`visibleRowIndices` — без изменений (diff только: +snapCutPx, тело animateScrollPage, −snapPageEdge, комментарии). Запреты контракта соблюдены |
| **ScrollState-вариант (версии/clocktable) не тронут** | ✅ | PageScroll.kt:194–210 без diff; callers FileVersionsScreen:518, ClocktableScreen:420 |
| **Регресс-пользователи LazyList-варианта** | ✅ | outline:1371, occur:807, search:330, agenda:1319 (isRow). agenda: snap по НЕфильтрованному beforeVisible — согласовано с прежним snapPageEdge (`visibleItemsInfo.firstOrNull()`, тоже без isRow); выравнивание по границе заголовка/часовой линии корректно и не менялось (isRow влияет только на дистанцию) |
| **M-v вверх без доводки vs S-058 FR-3** | ✅ нет противоречия | FR-3 (73–76) задаёт дистанцию (visible−2), кламп курсора, редактор без изменений — **НЕ требует** «верхний край всегда с целой строки» (это был KDoc удалённого snapPageEdge, не FR). Шапка S-058 (24–29) явно фиксирует цену T-379 (M-v вверх обычно без доводки, верхняя строка может быть срезана «как нижняя в Emacs»). Осознанное решение, задокументировано |
| **T-377 тесты не сломаны** | ✅ | `ctrlV_singlePresses_strictlyForward_burstNeverReturns` (2385): одиночные — строго вперёд (snap-back ≤ высоты строки ≪ страницы); burst — net вперёд (отменённая анимация не доходит до snap; consumed фактический). Новый код удовлетворяет |
| **pageDown_neverSticks (контрактный тест)** | ✅ соответствует контракту / ⚠️ N2 | 150 строк, 25×C-v, монотонность (`current >= lastIndex`) + конец (`lastIndex > 100`). Контрактный список выполнен. Ограничение мутационного смысла — N2 |
| **Спека/контракт/BACKLOG/STATE/CHANGELOG согласованы** | ✅ | S-058 шапка +правка T-379; BACKLOG +T-379; STATE R-DEBT=3; CHANGELOG Fixed-запись. Контракт (запреты, AC, тесты) соответствует diff |

## Дефекты

### Minor 1 — Устаревшая KDoc-ссылка `[snapPageEdge]` на удалённую функцию

- **Где:** `app/src/main/java/com/example/andromacs/ui/keys/PageScroll.kt:74`
  (KDoc `visibleRowIndices`: «Вниз: все видимые — верхний край выровнен по
  строке ([snapPageEdge])»).
- **Суть:** `snapPageEdge` удалён этим diff (заменён `PageScroll.snapCutPx`),
  но KDoc-ссылка `[snapPageEdge]` осталась → dangling reference (Dokka/IDE
  не резолвит; вводит читателя в заблуждение). Должна ссылаться на
  `[PageScroll.snapCutPx]`.
- **Класс:** minor (документация в изменённом файле; на поведение не влияет).
- **Тест-репродьюсер:** не требуется (документационный). Статически:
  `grep snapPageEdge app/` → PageScroll.kt:74 (ссылка на несуществующую функцию).
- **Рекомендация:** заменить `[snapPageEdge]` → `[PageScroll.snapCutPx]` в
  KDoc `visibleRowIndices`.
- **Связанное (вне diff, наблюдение):** комментарии
  `AgendaCursorFocusTest.kt:855, 910` также упоминают `snapPageEdge` —
  pre-existing, файл не менялся задачей; теперь имя устарело. Ассерты этих
  тестов от up-доводки НЕ зависят (проверено: C-v down-гард 907–918 полагается
  на down-snap, сохранённый; M-v-ассерты 928–957 — видимость/кламп point, не
  пиксельное выравнивание верха) → тесты совместимы с T-379. Рекомендуется
  подчистить комментарии отдельной задачей и прогнать AgendaCursorFocusTest
  (shared-code регресс, не входит в явный instrumented-список T-379).

## Наблюдения (не дефекты)

- **N1 — beforeVisible: immutable-снимок (круз фикса).** Корректность держится
  на том, что `LazyListLayoutInfo`, захваченный ДО анимации (`val info =
  layoutInfo`), не мутирует in-place: Compose foundation создаёт новый
  `LazyListLayoutInfoImpl` с новым `List<LazyListItemInfo>` (immutable
  data-class элементы) на каждый measure-pass; `layoutInfoState.value`
  обновляется на новый экземпляр, старый (`info`) сохраняет before-состояние.
  Поэтому `info.visibleItemsInfo`, прочитанный после `animateScrollBy`, —
  валидный BEFORE-снимок. Это устраняет root-cause (прежний код читал
  `layoutInfo` ПОСЛЕ — свежий, но stale под нагрузкой). Допущение проверено по
  контракту Compose; при гипотетическом будущем in-place reuse списка фикс
  сломался бы — но это не текущий дефект. Рекомендуется явно отметить в комментарии
  «info — immutable snapshot per layout pass» для защиты от регресса.
- **N2 — pageDown_neverSticks: ограниченный мутационный смысл для device-дефекта.**
  Тест исполняется в Robolectric, где stale-проекция под нагрузкой (IME/
  рекомпозиции устройства) НЕ воспроизводится: `layoutInfo` после
  `animateScrollBy` + `waitForIdle` свежий. Поэтому прежний код (snapPageEdge)
  в Robolectric, вероятно, тоже не залипал бы → тест не различает old/new
  (проверяет «новый код монотонно вперёд + конец», но не «ловит прежний
  stale-snap-back»). Комментарий теста («Stale-snap-back прежнего кода возвращал
  окно назад») несколько переоценивает его регресс-силу. **Настоящая
  construction-level гарантия** — JVM `snapCut_neverExceedsTheCutRowSize…`:
  cut ≈ странице (сигнатура old-бага) теперь невозможен структурно. Device-
  верификация — dogfood (AC-5) + Maestro. Итог: покрытие достаточное (JVM
  инвариант + integration smoke + device), но integration-тест сам по себе не
  является мутационным репродьюсером stale-бага. Не дефект против контракта
  (тест соответствует требуемому «монотонность + конец»).
- **N3 — M-v вверх без доводки: осознанная цена, не регресс.** FR-3 не требует
  up-snap; шапка S-058 фиксирует trade-off. Повторные M-v вверх надёжно двигают
  окно (нет snap-back → нет залипания); верхняя строка может быть срезана (≤
  высоты строки, не накапливается неограниченно). visibleRowIndices(up) =
  только целиком видимые → кламп point корректен. AgendaCursorFocusTest
  up-ассерты совместимы. UX-контракт S-058 FR-3 не нарушен.
- **N4 — agenda isRow и snap.** snap по всему beforeVisible (включая заголовки
  дней/часовые линии) — идентично прежнему snapPageEdge (firstOrNull без
  фильтра). Выравнивание верхнего края по границе любого элемента (строка или
  заголовок) корректно и не менялось. isRow фильтрует только дистанцию
  (перекрытие по строкам). Регресса нет.
- **N5 — JVM-покрытие граничных случаев.** Не тестированы явно: несортированный
  visible (порядок гарантирован Compose), item с отрицательным offset ДО скролла
  (срезан сверху в contentPadding-зоне), «зазор» над первой строкой (cut<0 →
  0f — покрыт up-кейсом косвенно). Арифметика их обрабатывает; рекомендуется
  добавить для полноты (не блокирует). Инвариант cut<size и основные ветки
  покрыты хорошо.
- **N6 — burst / scroll-mutex.** При частой серии отменённая анимация
  (`animateScrollBy`) не возвращает consumed нормально (coroutine cancellation)
  → snap не исполняется для отменённой страницы; новая страница стартует свежею.
  Это дополнительно исключает ошибочный snap-back под burst (прежний «пробить
  частым C-v» теперь не нужен — одиночные тоже работают). Поведение робастно.

## Итог

Фикс T-379 устраняет root-cause конструктивно: доводка страницы вычисляется из
immutable-снимка видимых строк ДО анимации + фактического `consumed`, без чтения
`layoutInfo` после анимации. `cut < size` по построению → откат на страницу
(сигнатура T-377/T-379) невозможен; `consumed==0f` корректно обрабатывает края
без «подталкивания». Дистанция, point-кламп, ScrollState-вариант и все
регресс-пользователи (outline/agenda/occur/search) сохранены. M-v вверх без
доводки — задокументированная в спеке цена, не противоречащая FR-3. JVM-тесты
snapCutPx арифметически верны (сверены вручную по всем кейсам) и несут
construction-level инвариант; integration-тесты монотонности соответствуют
контракту (с оговоркой N2 о мутационном смысле в Robolectric).

**Вердикт: PASS** (blocker 0 / major 0 / minor 1). Minor 1 (KDoc-ссылка) —
тривиальная документарная правка, не блокирует. До закрытия: primary подтверждает
AC-4 (зелёные JVM/Robolectric/instrumented/Maestro, рекомендуется также
AgendaCursorFocusTest как shared-code регресс) и AC-5 (dogfood владельца на
home.org overview — медленные одиночные C-v без залипания). Код ревьюером не
правился.

---

# Круг 2 (дельта, итог) — замена подхода: короткий линейный tween без snap

- **Событие:** dogfood круга 1 (сборка `19a3dc1`) НЕ помог — залипает, при
  открытой IME «вниз, потом вверх». Владелец: «сделай чтобы анимация не была
  такая странная; в Emacs он всегда вниз уходит и всё». Круг 2 — замена подхода:
  страница = `animateScrollBy(±distance, tween(100, LinearEasing))` БЕЗ snap;
  дистанция = средняя высота строк × `pageRows(ЦЕЛИКОМ видимые строки)`.
  Мгновенный `scrollToItem` отклонён внутри круга (краш «performMeasureAndLayout
  during measure layout» при вызове внутри кадра; пойман instrumented-репродьюсером).
- **Вход:** S-058 шапка (итоговая правка T-379) + FR-3; контракт T-379 (круг 2);
  `git diff 060180a` (handoff круга 1) по PageScroll.kt / PageScrollTest.kt /
  OutlineScreenRobolectricTest.kt / OutlineScreenTest.kt (+pageDown_realRender_series) /
  .opencode/agents/{reviewer,architect}.md / docs/15 / S-058 / T-379 / process-notes.
- **Ограничения:** shell частично доступен (`git diff`/`git log` исполнены
  literally; `gradlew`/`adb`/`maestro` запрещены). Тесты ревьюером не исполнялись;
  гейт автора (JVM 8/8, Robolectric 95/95, instrumented OutlineScreenTest +
  AgendaCursorFocusTest, Maestro-подсеть) — заявлен, не верифицирован. Вердикт —
  статический анализ + ручная проверка арифметики/краёв. **AC-5 (dogfood на
  устройстве владельца) — единственное реальное подтверждение фикса; pending.**

## Вердикт круга 2: **PASS**

- **blocker: 0 · major: 0 · minor: 2** (+ наблюдения).
- Подход конструктивно устраняет прежний failure-mode: второй анимации
  (snap-back) больше НЕТ → «вниз-вверх» невозможен by construction; одиночный
  C-v всегда выполняет `animateScrollBy(+distance>0)` → net вперёд (залипание
  только у края списка). Spring заменён коротким линейным tween (100 мс) —
  «странная» анимация устранена. Дистанция по полным строкам (window-height),
  point-кламп/ScrollState-вариант/регресс-пользователи сохранены; FR-3 не нарушен.
- Minor круга 1 закрыт (KDoc-ссылка `[snapPageEdge]` обновлена), но заменена
  новым вводящим в заблуждение комментарием (см. Minor 2).
- **Оговорка:** эмулятор/Robolectric НЕ воспроизводят device-залипание (авторские
  замеры ровные ещё в круге 1 — «устройство отличается»). Статическая гарантия
  сильная, но фикс на устройстве владельца подтверждает только dogfood (AC-5).

## Матрица проверки круга 2

| Фокус / требование | Статус | Доказательство |
|---|---|---|
| **Страница по ЦЕЛИКОМ видимым строкам** | ✅ | PageScroll.kt:108–115: `fullRows = rows.count { offset >= viewportStartOffset && offset+size <= viewportEndOffset }`; `average = rows.sumOf{size}/rows.size`; `distance = average × pageRows(fullRows)`. Срезанная снизу строка страницу не увеличивает (window-height Emacs) |
| **fullRows=0 (высокая строка) → не инертно** | ✅ | `pageRows(0)=max(1,−2)=1` → distance=average>0 → страница едет на одну среднюю строку; `rows.isEmpty()→return` (инертно только на пустом). JVM pageRows-тесты (max(1,…)) |
| **Края списка (consumed клампится animateScrollBy)** | ✅ | `animateScrollBy(±distance)` сам клампится у границ; snap/доводки НЕТ → нет «подталкивания». consumed не читается для скролла (только debug-лог before/after). C-v у конца / M-v у начала — инертны |
| **M-v симметрия** | ✅ | `if (down) distance else -distance`, тот же tween(100, LinearEasing); конструктивно нет возврата |
| **Burst без settle (tween 100 мс, mutex)** | ✅ | короткая анимация; следующая отменяет прежнюю через scroll-mutex → net вперёд, откатов нет (второй анимации нет вовсе). Robolectric T-377 burst-тест (фикстура 120 строк) |
| **Удаление функций: нет ссылок в коде** | ✅ | `grep snapCutPx\|snapPageEdge\|distancePx\|rowsDistancePx app/*.kt` — только комментарии (исторические/устаревшие, см. Minor 2); кодовых вызовов нет. `textDistancePx`/`pageRows`/`clampIndex`/`visibleRowIndices` сохранены |
| **ScrollState-вариант не тронут** | ✅ | PageScroll.kt:194–210 (ScrollState.animateScrollPage) + textDistancePx — без diff; callers версии/clocktable |
| **point-кламп не менялся** | ✅ | clampIndex/visibleRowIndices — логика без изменений; pageCursor (OutlineScreen) не в diff. Down-кламп может попасть на срезанную верхнюю строку — принятый trade-off (FR-3 «первой видимой», срезанная = видима) |
| **Регресс-пользователи (agenda/occur/search/outline)** | ✅ | общий animateScrollPage; agenda isRow фильтрует строки для average/fullRows (заголовки/часовые линии не крадут перекрытие) — согласовано с прежним rowsDistancePx intent. Подсеть Maestro (70/80 agenda, 99/101 occur, 38 search) |
| **pageDown_realRender_series (instrumented)** | ✅ | OutlineScreenTest.kt:167–214: 200 строк, 8×C-v, `mainClock.autoAdvance=false` + `advanceTimeBy(150)`×8 (урок: Thread.sleep не двигает тест-клок); монотонность (`>=last`) + net (`last>10`); tween по кадрам — краша нет (animateScrollBy, не scrollToItem внутри кадра); autoAdvance восстановлен |
| **Robolectric T-377 фикстура 120 строк** | ✅ | burst не упирается в конец (было 80 → burst у края не мог «продвинуть дальше»); обосновано в комментарии |
| **Наследование модели reviewer/architect** | ✅ | `.opencode/agents/{reviewer,architect}.md`: поле `model` удалено → наследование модели основной сессии (ожидаемое поведение OpenCode); explore/general не в diff (deepseek без изменений); docs/15 + process-notes согласованы |
| **Спека S-058 (итоговая правка) / FR-3** | ✅ | шапка: tween 100 мс без snap, полные строки−2, scrollToItem отклонён (краш); FR-3 (страница/перекрытие/point-кламп/редактор) не нарушен (см. N7) |
| **AC-4 / AC-5** | ⚠️ не верифицировано | тесты не исполнялись ревьюером; dogfood устройства владельца — pending (единственное реальное подтверждение) |

## Дефекты круга 2

### Minor 2 — Устаревшие/вводящие в заблуждение комментарии описывают ОТКЛОНЁННЫЙ scrollToItem-вариант как реализованный

- **Где:**
  - `PageScrollTest.kt:11–14` (шапка): «страница списка — МГНОВЕННАЯ
    (`scrollToItem(first ± page)`), без анимации… дистанция теперь целое число
    строк» — **ложно**: реализован `animateScrollBy(tween(100))`, дистанция —
    float px (`average × pageRows(fullRows)`), не целое число строк.
  - `PageScroll.kt` KDoc `visibleRowIndices` (~50): «верхний край выровнен по
    строке (scrollToItem в [animateScrollPage])» — **ложно**: scrollToItem НЕ
    используется (отклонён, краш), выравнивания верха НЕТ вовсе (верхняя строка
    может быть срезана — прямо сказано в KDoc animateScrollPage).
  - Контракт T-379, история строка 125: «страница МГНОВЕННАЯ scrollToItem(first ±
    page), анимация и snap-back УДАЛЕНЫ» — противоречит разделу «Решение»
    (tween 100 мс) и коду.
  - `AgendaCursorFocusTest.kt:855, 910` (вне diff, pre-existing с круга 1):
    комментарии ссылаются на `PageScroll.snapCutPx`/«после snap» — функция
    удалена, snap больше нет.
- **Суть:** комментарии/история описывают промежуточный отклонённый вариант
  (мгновенный scrollToItem) или удалённый snap как текущее поведение → вводят
  читателя в заблуждение (особенно KDoc visibleRowIndices, обосновывающий
  down-кламп «выровненным верхом», которого нет).
- **Класс:** minor (документация/комментарии; на поведение не влияет; ассерты
  AgendaCursorFocusTest от snap не зависят — проверено в круге 1).
- **Тест-репродьюсер:** не требуется (документационный). Статически: сверка
  комментариев с кодом (tween, без snap, float-дистанция).
- **Рекомендация:** привести шапку PageScrollTest, KDoc visibleRowIndices,
  историю контракта и комментарии AgendaCursorFocusTest к фактическому
  подходу (tween 100 мс, без snap/выравнивания, дистанция = average ×
  pageRows(fullRows)).

### Minor 3 — Контракт T-379: разделы не обновлены под круг 2 (запреты/тесты/файлы)

- **Где:** `docs/tasks/T-379-page-snap-stale-projection.md`:
  - «Запреты» (61–62): «не менять дистанцию страницы (rowsDistancePx/distancePx)»
    — эти функции УДАЛЕНЫ, дистанция ИЗМЕНЕНА решением владельца круга 2;
    запрет устарел и противоречит «Решению».
  - «Необходимые тесты» (90): «JVM PageScrollTest: snapCutPx (вниз/вверх/край/…)»
    — snapCutPx удалён; фактические тесты круга 2: pageRows/textDistancePx/clamp
    (8) + pageDown_realRender_series.
  - «Затронутые файлы» (112–116): отсутствуют OutlineScreenTest.kt (новый
    pageDown_realRender_series), .opencode/agents/{reviewer,architect}.md,
    docs/15, process-notes — все в diff круга 2.
- **Класс:** minor (гигиена контракта R-CONTRACT; решения владельца в «Решении»
  и шапке спеки явно превалируют, но внутренние противоречия контракта могут
  ввести в заблуждение будущее ревью).
- **Тест-репродьюсер:** не требуется (документационный). Статическая сверка
  разделов контракта с diff/кодом.
- **Рекомендация:** обновить Запреты (дистанция/доводка изменены владельцем;
  актуальные запреты: ScrollState-вариант/point-кламп/редактор), Необходимые
  тесты (фактический список круга 2), Затронутые файлы (полный список diff).

## Наблюдения круга 2 (не дефекты)

- **N7 — tween без snap vs S-058 FR-3: противоречия нет.** FR-3 задаёт страницу
  (visible−2 → уточнено шапкой: полные строки−2), перекрытие ~2 строки,
  point-кламп, редактор без изменений. Отсутствие выравнивания верха (срезанная
  верхняя строка) — осознанная цена, зафиксирована в шапке S-058 и KDoc; FR-3
  не требует «целой строки сверху». Down-кламп на срезанную строку допустим
  («первой видимой»). M-v симметричен. Burst/края робастны. Регресса FR-3 нет.
- **N8 — временный debug (ui.page.debug + Log.i «T379» + ui.page.series).**
  В продукте: `android.util.Log.i("T379", …)` (прямой Log, минуя AppLog) +
  `AppLog.event("ui.page.debug", …)`; в instrumented-тесте: ui.page.series.
  Помечен «временно, снять после dogfood» (комментарий + риск контракта).
  Атрибуты числовые (down/distance/before/after) — приватность не нарушена.
  Отслеживаемый долг: ОБЯЗАТЕЛЬНО снять после подтверждения AC-5 (прямой
  android.util.Log в продукте — гигиена). Не блокирует (явно временный,
  tracked). Рекомендуется завести явный пункт removal в контракте/BACKLOG.
- **N9 — pageDown_realRender_series закрывает оговорку N2 круга 1 частично.**
  Появился instrumented-замер на РЕАЛЬНОМ рендере (не Robolectric) — методика
  верная (mainClock.advanceTimeBy, не Thread.sleep). Но эмулятор ≠ устройство
  владельца (авторские замеры ровные ещё в круге 1). Реальное подтверждение
  фикса — только dogfood AC-5 на home.org устройства. Тест — полезный
  regression/smoke, не гарантия device-фикса.
- **N10 — root-cause устранён конструктивно.** Пост-анимационного чтения
  `layoutInfo` для СКРОЛЛА больше нет (вторая анимация удалена). Чтение
  `firstVisibleItemIndex/Offset` после анимации — только для debug-лога (live
  state, не layoutInfo; на скролл не влияет). «Вниз-вверх» невозможен by
  construction (нет отрицательной анимации для down). Залипание (net 0) —
  только у края. Spring→tween(100, linear) убирает «странную» анимацию.
- **N11 — наследование модели подтверждено.** reviewer/architect без `model` →
  наследуют модель основной сессии (стандартное поведение OpenCode subagent);
  explore/general не тронуты (deepseek-v4.1-flash); docs/15/process-notes
  согласованы с решением владельца. Процессное изменение корректно.

## Итог круга 2

Замена подхода корректна и конструктивно устраняет прежний failure-mode:
snap-back (вторая анимация) удалён вовсе → «вниз-вверх» невозможен; одиночный
C-v всегда двигает окно вперёд (залипание только у края); spring заменён
коротким линейным tween (100 мс) по решению владельца. Дистанция — по ЦЕЛИКОМ
видимым строкам (window-height), fullRows=0 не инертно (pageRows=1), края
клампятся самим animateScrollBy, M-v симметричен, burst робастен. Удаление
snapCutPx/snapPageEdge/distancePx/rowsDistancePx полное (кодовых ссылок нет);
ScrollState-вариант, point-кламп, регресс-пользователи (agenda/occur/search/
outline) сохранены; FR-3 не нарушен. Instrumented pageDown_realRender_series
(реальный рендер, mainClock.advanceTimeBy) + обновлённые T-377-тесты. Наследование
модели reviewer/architect корректно.

Два minor — документарные (устаревшие комментарии об отклонённом scrollToItem/
snap; необновлённые разделы контракта). Не блокируют.

**Вердикт круга 2: PASS** (blocker 0 / major 0 / minor 2). До закрытия:
исправить Minor 2/3 (тривиальные документарные правки); снять временный debug
(N8) после dogfood; **primary/владелец подтверждает AC-5 (dogfood home.org
overview на устройстве — медленные одиночные C-v без залипания/«вниз-вверх»)**
— это единственное реальное подтверждение фикса (эмулятор device-дефект не
воспроизводит), и AC-4 (зелёные JVM/Robolectric/instrumented/Maestro-подсеть).
Код ревьюером не правился.
