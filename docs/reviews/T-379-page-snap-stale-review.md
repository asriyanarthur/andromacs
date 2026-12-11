# Независимое ревью T-379 — C-v залипает: snap страницы из before-снимка (без stale-проекции)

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
