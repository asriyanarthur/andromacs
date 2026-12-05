# Ревью T-308/T-309 — C-l recenter-top-bottom

- **Дата:** 2026-12-06
- **Предмет:** `22328ba` (`feat(agenda,editor): C-l — recenter-top-bottom`);
  `c7b6ead` (закрытие minor'ов T-306) в предмет не входит
- **Вход:** S-057 FR-1…FR-6, §6…§8, AC-1…AC-7; контракты T-308 и T-309;
  diff `22328ba`; контекст S-047 FR-3c, S-053 FR-9
- **Ревьюер:** независимая сессия (R-REVIEW-IND), история реализации не
  передавалась
- **Итог:** круг 1 (`22328ba`) — 0 blocker, 2 major, 6 minor; круг 2
  (`8b79c14`) — 0 blocker, 0 major, 1 minor (D-9, документация): D-1…D-8
  закрыты

## Blocker

Нет.

## Major

### D-1. Повестка не журналирует `ui.agenda.key command=recenter`

- **Где:** `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt:915-919`
  (ветка `key == AgendaKey.RECENTER`).
- **Что не так:** FR-5 S-057 и п.4 контракта T-308 требуют журнал
  `ui.agenda.key` с `command=recenter`. Обработчик только делает
  `recenterRequest += 1` и возвращает `true`; `AppLog.event(...)` в ветке и в
  `LaunchedEffect(recenterRequest)` нет. Остальные команды повестки пишут
  журнал: `next-row`/`previous-row` — в `AgendaViewModel.moveCursor`
  (`AgendaViewModel.kt:610`), `org-todo` — `AgendaScreen.kt:318`, `ret` —
  `AgendaScreen.kt:529`. У редактора журнал есть (`runEmacsKey` пишет
  `ui.editor.emacs_key` после `when`), у повестки — нет.
- **Репро:** аппаратная клавиатура, повестка, `Ctrl+L` → строка
  перецентрируется, но в event-логе нет `ui.agenda.key {command=recenter}`;
  `grep -c "command=recenter"` по логу = 0.
- **Ожидаемое исправление:** в ветке `AgendaKey.RECENTER` писать
  `AppLog.event("ui.agenda.key", mapOf("command" to AgendaKey.RECENTER.logName, "source" to "hardware"))`
  (символьного/IME-пути у C-l нет). Юнит- или instrumented-проверка, что
  событие эмитится, — по образцу существующих тестов журнала.

### D-2. В редакторе `C-l` работает при открытой панели поиска (FR-6, §8)

- **Где:** `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt:2235-2237`
  (`allowed = editorFieldFocused || (key.motion == null && (findOpen || replaceSession != null))`).
- **Что не так:** у `EmacsKey.RECENTER` `motion = null`, поэтому при открытой
  панели поиска/замены (фокус в поле запроса, `editorFieldFocused == false`)
  команда проходит по второй ветке условия и прокручивает поле редактора за
  панелью. S-057 FR-6 и §8 («Панель поиска открыта (редактор) — `C-l` не
  перехватывается») этого не разрешают: S-047 FR-3c/§8 разрешают при
  открытой панели только экранные `C-s`/`C-r`/`C-g`, а не навигацию.
  Формулировка T-309 п.6 («навигационные команды разрешены, см. FR-3c
  S-047») описывает FR-3c неверно — контракт надо править, а не код под него.
- **Репро:** редактор → `C-s` → фокус в поле запроса → `Ctrl+L`: поле
  редактора прокручивается (строка уезжает в центр/верх/низ), панель остаётся
  открытой. Тестом не покрыто: instrumented-тест редактора проверяет только
  фокус поля (`emacsFocusAndHome`).
- **Ожидаемое исправление:** не исполнять `RECENTER` при `findOpen` (и при
  `replaceSession != null`) — например, явная проверка в ветке `RECENTER` или
  сужение «экранных» команд до известного набора `C-s`/`C-r`/`C-g`.
  Добавить instrumented-guard: панель открыта → `Ctrl+L` не меняет
  `VerticalScrollAxisRange`. Согласовать T-309 п.6 с S-047 FR-3c.

## Minor

### D-3. Быстрые повторные `C-l` в повестке пропускают стойку цикла

- **Где:** `AgendaScreen.kt:698-730`.
- **Что не так:** `recenterPosition = position.next()` выполняется только
  после `animateScrollToItem`/`animateScrollBy` (строка 729). Новое нажатие
  увеличивает `recenterRequest`, `LaunchedEffect` перезапускается и отменяет
  текущую анимацию **до** записи `next()`; эффект снова читает ту же стойку.
  Комментарий «позиция СНИМАЕТСЯ до прокрутки» описывает задумку, но снятие
  без сдвига состояния даёт повтор той же стойки. В редакторе, для сравнения,
  `next()` вызывается синхронно в обработчике (`EditorScreen.kt:2148`).
- **Репро:** повестка, удерживать `Ctrl+L` (авто-повтор) или два нажатия с
  интервалом < длительности анимации: цикл застревает на `CENTER`, стойка
  `TOP` пропускается; после паузы следующее нажатие даёт `TOP`.
- **Ожидаемое исправление:** продвигать позицию сразу после снятия:
  `val position = recenterPosition; recenterPosition = position.next()` — до
  первого `suspend`-вызова; в конце эффект позицию не трогает.

### D-4. Instrumented-тест инертности при панели фильтра ничего не проверяет

- **Где:** `AgendaScreenTest.kt:2565-2603` (`recenter_isInertWhileTheFilterPanelIsOpen`).
- **Что не так:** в фикстуре не задан `cursorKey` (нет `state.copy(cursorKey=…)`),
  поэтому `LaunchedEffect(recenterRequest)` выходит на `state.cursorKey ?: return`
  и без всякой панели. Уберите проверку `keysBlocked` для `RECENTER` — тест
  останется зелёным. Вторая часть проверки тоже не про прокрутку:
  `listBefore.top == listAfter.top` — это позиция контейнера на экране, она не
  меняется от скролла; строка 0 остаётся в пределах списка. Фактическая
  инертность повестки (FR-6) не покрыта.
- **Репро:** временно убрать `keysBlocked` из ветки `RECENTER` (или передать
  `filterPanelOpen = false`) → тест по-прежнему проходит.
- **Ожидаемое исправление:** поставить курсор на среднюю строку (как в
  `recenter_cL_*`), снять `VerticalScrollAxisRange`/границы строки до и после
  `Ctrl+L`, утверждать неизменность `value()` (и что строка не сместилась), а
  также что при закрытой панели тот же `Ctrl+L` двигает список (контрольный
  positive-case).

### D-5. Редактор центрирует мгновенным `scrollTo`, а не анимацией

- **Где:** `EditorScreen.kt:2149` (`recenterScope.launch { scrollState.scrollTo(target) }`).
- **Что не так:** S-057 §6 требует анимированную прокрутку (`animateScrollToItem`
  / `animateScrollBy`, системная длительность), §7 — «анимация без рывка».
  В редакторе прыжок мгновенный; в повестке — анимированный. Поведение двух
  поверхностей расходится, NFR не выполнен. (В T-309 метод не зафиксирован,
  история задачи прямо называет `scrollTo` — то есть это осознанный выбор,
  но он противоречит спеке.)
- **Репро:** длинный файл, point в середине, `Ctrl+L` → видимый мгновенный
  скачок без анимации.
- **Ожидаемое исправление:** `androidx.compose.foundation.gestures.animateScrollTo(target)`
  в том же scope (или иной Compose-animation), с проверкой, что конкурентная
  коррекция окна (chunked scroll, комментарий 2166+) не «дёргает» результат;
  если анимация сознательно не делается — зафиксировать исключение в S-057.

### D-6. Ждать стабильную высоту списка через `Thread.sleep` — хак; гонка viewport не закрыта

- **Где:** `AgendaScreenTest.kt:2451-2470` (`awaitStableListHeight`, 8×100 мс
  `Thread.sleep`), `AgendaScreen.kt:707-708` и `722-727`.
- **Что не так:** тест обходит гонку «клавиатура меняет высоту списка после
  нажатия» сном, а не ожиданием идла. При этом сама гонка в коде остаётся:
  `viewport` снимается один раз до анимации и повторно используется для
  доводки (`targetTop`), хотя высота могла измениться (IME, поворот,
  панель). На реальном устройстве `C-l`, нажатый во время показа клавиатуры,
  центрирует по старой высоте.
- **Репро:** повестка входит на экран и поднимает IME (~0.7 с); нажать `C-l`
  в этот интервал → строка встаёт не в центр нового viewport. В тесте
  маскируется `awaitStableListHeight`.
- **Ожидаемое исправление:** в тесте — детерминированное ожидание
  (Compose `waitForIdle`/`mainClock`, либо явный контроль высоты через
  `setContent` с фиксированным размером), без `Thread.sleep`-петли. В коде —
  перечитывать `viewport` (и `listState.layoutInfo`) после первой анимации
  для доводки; на время появления IME позиция — по актуальному layout.

### D-7. Документация и счётчики тестов расходятся с фактом

- **Где:** сообщение коммита `22328ba`, `docs/tasks/T-308-agenda-recenter-c-l.md:77`;
  `EmacsKeys.kt:8-13`; `EmacsKeysTest.kt` (`ctrlMapsAllTenCommands`);
  `AgendaKeys.kt:5-18`.
- **Что не так:** коммит и история T-308 говорят «`RecenterTest` 12/12» —
  фактически 13 тестов (проверено прогоном). KDoc `EmacsKey`: «15 commands …
  12 motions + 3 screen-level» — теперь 16/12/4. `ctrlMapsAllTenCommands`
  перечисляет уже 11 команд (имя устарело). KDoc `AgendaKey` перечисляет
  `f/b/n/p/t/RET`, но не `C-l`.
- **Репро:** `grep -c "@Test" RecenterTest.kt` → 13; отчёт Gradle →
  `tests="13"`; сверка KDoc.
- **Ожидаемое исправление:** поправить числа/KDoc и имя теста (или
  переименовать в `ctrlMapsAllCommands`).

### D-8. `agendaClippingIsDoneByTheList` — тавтология, клампинг повестки не проверен

- **Где:** `RecenterTest.kt:70-75`.
- **Что не так:** тест утверждает `agendaOffset(TOP, 80, 1000) == 0` — то же
  самое, что уже проверяет `agendaOffsetsPlaceTheRowAtEachStop`. AC-3 требует
  JVM-проверку клампинга; для повестки клампинг делегирован
  `animateScrollToItem` и в JVM не проверяется вообще (клампинг есть только
  в `editorScrollOffset`). Название теста обещает больше, чем он делает.
- **Репро:** убрать клампинг в `editorScrollOffset` — этот тест не покраснеет
  (он про повестку), а клампинг повестки не покрыт ничем.
- **Ожидаемое исправление:** либо удалить тест и записать в T-308, что
  клампинг повестки — свойство `LazyListState` и проверяется instrumented
  (крайние строки), либо вынести чистую функцию «целевой scrollOffset
  повестки с клампом по maxScroll» и покрыть её.

## Проверено и корректно

- **Цикл (FR-1):** `RecenterPosition.CENTER→TOP→BOTTOM→CENTER`,
  `next()` покрыт JVM; начальное состояние — `CENTER` на обеих поверхностях;
  сброс: повестка — `LaunchedEffect(state.viewMode, state.weekOffset)`
  (`AgendaScreen.kt:657-666`), редактор — `LaunchedEffect(fileKey)` при
  `fileKey = relativePath` (`EditorScreen.kt:827,1164`), то есть при смене
  файла/буфера, а не на каждую правку (правильно: `EditorBuffer` — новая
  копия на edit).
- **Курсор/point (FR-3):** ветка повестки не трогает `cursorKey` и не вызывает
  `moveCursor`; редактор не трогает `fieldValue`, selection, `submitText`,
  `onSelectionChanged`; undo/dirty не затрагиваются. Оба instrumented-теста
  это утверждают (`cursorKey`, `selection`, `text`).
- **Геометрия повестки (FR-2/FR-4):** `viewportEndOffset − viewportStartOffset`
  = высота контейнера при `contentPadding 8.dp` (start = −pad, end = H−pad);
  цель в координатах элемента + доводка по фактическому `offset` даёт центр
  ровно в середине контейнера, верх/низ — у краёв; два прохода не «двойной
  сдвиг», а коррекция оценки высоты (математика сходится: после доводки
  `currentTop == targetTop`). Строка за экраном оценивается по минимальной
  видимой строке, второй проход доводит по фактической.
- **Геометрия редактора (FR-2):** визуальная строка — `getLineForOffset` с
  тем же приёмом «`\n` относится к предыдущей строке», что у `C-n`/`C-p`
  (T-273); `lineTop/lineBottom` + верхний `EditorContentPadding` (16.dp),
  поскольку `verticalScroll` стоит **до** `padding` — координата текста
  действительно начинается с отступа; центр/верх/низ и клампинг
  `0..maxValue` покрыты JVM (`RecenterTest`).
- **Края:** viewport ≤ 0 → no-op; пустой текст → `false` (команда не
  потребляется); клампинг по `maxScroll`/краю `LazyColumn` — без исключений
  и прыжков на другую строку; последняя/первая строка упирается в край, как
  в S-057 FR-4.
- **Клавиши (FR-5, AC-3):** `AgendaKey.forHardwareKey(Key.L, ctrl=true) →
  RECENTER`, без Ctrl/с Alt → `null`; `EmacsKey.forChar('l', ctrl=true)` и
  `forHardwareKey(Key.L, ctrl=true)` → `RECENTER`, без Ctrl → `null`. На
  аппаратной клавиатуре работает на обеих поверхностях. Для экранной
  клавиатуры C-l приходит модифицированным key-событием (как прочие
  Emacs-комбинации), одиночная `l` остаётся инертной
  (`imeCommandChar('l') == 'l'`) — это зафиксировано тестом.
- **Инертность повестки:** `keysBlocked` (ошибка/загрузка/пусто, M-x,
  панель фильтра, планирование, файловый drawer) проверяется **до**
  `RECENTER`; preview-обработчик на корне видит событие при любом фокусе
  внутри. Код корректен (тест — см. D-4).
- **Журнал редактора:** `ui.editor.emacs_key {command=recenter-top-bottom,
  source=hardware}` эмитится в конце `runEmacsKey` после успешного
  исполнения (ранние `return false` не логируют — правильно).
- **Одна реализация:** цикл и геометрия — единственные `Recenter.kt`
  (`RecenterPosition`, `lineTopInViewport`, `editorScrollOffset`), обе
  поверхности используют их; импорт `feature.agenda` из `feature.editor`
  разрешён T-309. Дублирования цикла нет.
- **Чистота:** отладочных логов (`RecenterDbg`, `println`, `Log.d`) нет;
  мёртвого кода нет; новые импорты (`animateScrollBy`, `launch`,
  `Recenter*`) использованы; стиль и комментарии соответствуют окружению.
- **Тестовая база (по файлам):** `AgendaScreenTest` 85 `@Test`,
  `AgendaCursorFocusTest` 14, `EditorScreenTest` 68 — совпадает с AC-6
  S-057; новые тесты действительно выполняют `Ctrl+L` через key-input и
  проверяют три стойки (с допуском в одну строку) и неизменность позиции.

## Прогоны

- `. scripts/env.sh && ./gradlew :app:testDebugUnitTest --tests "*Recenter*" --tests "*EmacsKeys*" --tests "*AgendaKeys*"`
  — **BUILD SUCCESSFUL**:
  `RecenterTest` 13/13, `EmacsKeysTest` 14/14, `AgendaKeysTest` 8/8 (0
  skipped, 0 failures, 0 errors).
- Instrumented (`AgendaScreenTest`, `EditorScreenTest`) не запускались —
  эмулятор занят (по условию ревью); их код оценён по diff.
- Сверка счётчиков по файлам: `AgendaScreenTest` 85, `AgendaCursorFocusTest`
  14, `EditorScreenTest` 68.

## Круг 2 (2026-12-06, `8b79c14`)

- **Предмет:** `8b79c14` (`fix(agenda,editor): замечания ревью S-057`);
  между ним и `22328ba` — только реестр деплоя `1a47a0b` (не ревьюился).
- **Метод:** diff `8b79c14`, чтение текущих файлов, повторный JVM-прогон.
  Instrumented не перезапускались (факты прогона приняты; код тестов оценён
  по diff).
- **Итог круга 2:** 0 blocker, 0 major, 0 minor — D-1…D-9 закрыты
  (D-9 — документальный, исправлен после отчёта).

| ID | Статус | Чем закрыт |
|---|---|---|
| D-1 | закрыт | `AgendaScreen.kt:920-927` — `AppLog.event("ui.agenda.key", {command=recenter, source=hardware})` в ветке `AgendaKey.RECENTER`; ветка достижима только при `!keysBlocked` |
| D-2 | закрыт | `EditorScreen.kt:2128` — guard `if (findOpen \|\| replaceSession != null) return false`; `allowed` сужен до `C-s`/`C-r`/`C-g` при панели (`EditorScreen.kt:2242-2246`); T-309 п.6 переписан под S-047 FR-3c; instrumented `emacsHardware_ctrlL_isInertWhileFindPanelIsOpen` (`EditorScreenTest.kt:1642`) |
| D-3 | закрыт | `AgendaScreen.kt:703-704` — `next()` сразу после снятия позиции, до всех проверок и `suspend`; комментарий обновлён |
| D-4 | закрыт | `AgendaScreenTest.kt:2594-2645` — курсор на 101-й строке, `agendaScrollValue()` (`VerticalScrollAxisRange`) до/после, positive-case без панели (`assertNotEquals`) |
| D-5 | закрыт | `EditorScreen.kt:2155` — `scrollState.animateScrollTo(target)` вместо мгновенного `scrollTo` |
| D-6 | закрыт | `AgendaScreen.kt:724-731` — после анимации перечитываются `layoutInfo`, `viewportAfter`, `after.viewportStartOffset`; в тесте `composeRule.waitUntil` вместо `Thread.sleep` (`AgendaScreenTest.kt:2457-2471`) |
| D-7 | закрыт (кроме D-9) | KDoc `EmacsKey` 16/12+4, KDoc `AgendaKey` +`C-l`, тест `ctrlMapsAllCommands`, счётчики 1146/69/168 в S-057 AC-6/STATE/истории T-308/T-309 |
| D-8 | закрыт | тавтологичный JVM-тест удалён (`RecenterTest` 12/12); instrumented-край списка `AgendaScreenTest.kt:2567-2590` — три `C-l` на первой строке, строка остаётся в пределах списка, курсор не меняется |
| D-9 | закрыт | BACKLOG (T-308) и история T-308: «AC-6 — dogfood» → «AC-7 — dogfood» (AC-6 = журнал) |

### D-9 (minor, круг 2). Ссылки «AC-6 — dogfood» в BACKLOG и истории T-308 устарели

- **Где:** `docs/BACKLOG.md:24`, `docs/tasks/T-308-agenda-recenter-c-l.md:80`.
- **Что не так:** после исправления D-1 в T-308 появился AC-6 (журнал), а
  dogfood стал AC-7. BACKLOG и первая строка истории T-308 по-прежнему
  указывают «AC-6 — dogfood»; это вводит в заблуждение при приёмке. На
  поведение не влияет — документация.
- **Репро:** открыть BACKLOG (строка T-308) или историю T-308 и сверить с
  AC-списком задачи: AC-6 = журнал, AC-7 = dogfood.
- **Ожидаемое исправление:** заменить на «AC-7 — dogfood» в обоих местах.

### Регрессии (не найдены)

- **Motion-команды при панели:** `screenKeyWhilePanel` включает
  `C-s`/`C-r`/`C-g`; motion-команды по-прежнему требуют фокуса поля редактора;
  `C-g` при `replaceSession != null` обрабатывается отдельной веткой
  (`EditorScreen.kt:2196-2198`) до новой проверки — не сломано.
- **Повестка без курсора:** `LaunchedEffect` по-прежнему выходит на
  `state.cursorKey ?: return` (скролла нет), пустой/ошибочный список
  блокируется `keysBlocked`. Нюанс: `next()` теперь сдвигается до проверки
  курсора; при реалистичном состоянии (курсор ставится `cursorFirstRow` при
  загрузке) видимого эффекта нет — FR «пустая повестка инертна» не нарушен.
- **Одна реализация, чистота:** `Recenter.kt` остаётся единственным циклом/
  геометрией; отладочных логов нет; новых импортов не потребовалось
  (`animateScrollTo` — член `ScrollState`).
- **Тесты:** D-4 получил положительный контроль (без панели список обязан
  сдвинуться); D-2-guard падает при откате обоих гейтов; D-8 проверяет
  видимость строки после трёх нажатий (слабее, чем `scrollValue()==0`, но не
  тавтология). Отдельного теста на эмиссию `ui.agenda.key command=recenter`
  нет — поведение подтверждено чтением кода; инфраструктура для такого теста
  в репозитории есть (`AgendaCursorFocusTest`), не блокирует приёмку.

### Прогоны круга 2

- `. scripts/env.sh && ./gradlew :app:testDebugUnitTest --tests "*Recenter*" --tests "*EmacsKeys*" --tests "*AgendaKeys*"`
  — **BUILD SUCCESSFUL** (main + tests компилируются, `animateScrollTo`
  резолвится): `RecenterTest` 12/12, `EmacsKeysTest` 14/14,
  `AgendaKeysTest` 8/8 (0 skipped, 0 failures, 0 errors).
- Instrumented принято по фактам прогона: 168/168 (`AgendaScreenTest` 85,
  cursor/focus 14, `EditorScreenTest` 69); `check.sh`, `docs-lint` SUCCESS.
