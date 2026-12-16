# R-REVIEW-IND — T-398, круг 4

- **Вердикт: PASS.**
- **Blocker: 0; major: 0; minor: 0.**
- Основание: оба major'а круга 3 закрыты с честными RED → GREEN
  (`build/T-398-review3-red.log` — 4/4 на дереве круга 3;
  `build/T-398-review3-green.log` — SUCCESS после фиксов); новых дефектов
  в дельте не найдено; round-2-формы не регрессировали (клип к сужению,
  joints, collapsed-точки и non-empty через fold/sparse gap, reveal перед
  reject — всё сохранено).
- Скоуп — узкий, по заключению круга 3 («Повторный разбор всего diff не
  требуется»): закрытие M-1/M-2 круга 3 и регресс-контроль уже проверенных
  классов. Проверены только разрешённые входы: контракт T-398, FR-4/FR-10/
  FR-12/FR-13/FR-14 спеки S-066, §1/§4/§5/§6 ADR-0027, отчёт круга 3,
  код дельты (`EditorViewModel.kt` — оба сайта и все вызовы guard'а) и
  новые тесты трёх классов. HANDOFF, STATE, lessons, отчёты кругов 1–2 и
  history не открывались. Production/tests не изменялись.
- Прогоны ревьюера **не выполнялись**: `shell`/`gradlew` снова отклонены
  окружением (permission denied, одиночные команды — как в круге 3).
  Заключение статическое: чтение текущего кода против зафиксированного
  отчётом круга 3 состояния тех же сайтов + RED/GREEN-логи как
  доказательства. Полные гейты (app JVM 1597/1597, core зелёные, device
  34/34, `check.sh` SUCCESS, connected 765/765) приняты как заявленные
  факты для ЭТОГО дерева (AC-4); счётчики согласованы: 1593+4=1597,
  device/connected без новых тестов — 34/34 и 765/765 unchanged.

## Закрытие M-1 круга 3 (ordinary guard принимал край edit-окна за скрытые байты) — ЗАКРЫТ

`rejectHiddenReplace` (`EditorViewModel.kt:1861-1873`) теперь проверяет
диапазон по НЕ-клипнутым к окну runs всего сужения:
`projectionVisibleRanges(loaded.buffer, editWindow = null)` — база
`[B, EGV)` сужения минус fold/sparse, окно не участвует. Проверка
принадлежности одному run не изменилась (`start >= it.start &&
endExclusive <= it.endExclusive`); reveal перед reject сохранён
(`projectionReveal(visible, ProjectionSelection(start, endExclusive))`,
return true — `1868-1872`).

Ключевой регресс-вопрос «не ослабил ли новый базис защиту» — проверен по
построению runs (`EditorFolding.visibleRuns`, `EditorFolding.kt:219-240`):
fold-диапазоны сортированы и слиты (`merge`, `262-277`), sparse-диапазоны
строятся последовательно и дизъюнктны (`hiddenRanges`, `600-622`),
конкатенация `hidden + sparseHidden` пересортируется внутри `visibleRuns`
(`sortedBy { it.start }`) с корректной обработкой пересечений
(`range.endExclusive <= start` — skip; `start = maxOf(start,
range.endExclusive)`). Видимый run НИКОГДА не переходит через скрытый
диапазон, два соседних runs не сливаются — членство в одном run не может
пропустить диапазон, пересекающий fold/sparse-gap, ни в каком базисе.
Единственное изменение допустимости: диапазоны вне edit-окна, но внутри
одного run сужения — приняты (это и есть фикс M-1, паритет с
`mcOrgVisibility`, `3896-3914`, «the window is not an MC barrier»).

Формы класса M-1 («окно ≠ скрытое»), по факту проверки:

- `!` (replaceAll), матч за окном — **проверено** (тест
  `replaceAllReplacesAMatchOutsideTheCurrentWindow`,
  `EditorViewModelWindowScrollTest.kt:440-463`, RED→GREEN; оба матча
  заменены, сессия завершена — пары утверждений достаточно: незаменённый
  матч дал бы `rejected=true` → `break` без `finishReplaceSession`
  (`2732-2749`));
- `C-y` регион mark↔point через край окна — **проверено** (тест
  `yankOverARegionCrossingTheCurrentWindowEdgeReplacesIt`, `466-487`,
  RED→GREEN; mark переживает скролл — `setMark` ставит,
  `publishPoint:3524-3537` не снимает, `onWindowScrolledToLine:4813-4821`
  view-only; region [10, 6000) линий — один unclipped run);
- `y` (confirmReplace) с матчем, уехавшим за окно (транзиент) —
  **проверено кодом**: тот же guard в `applyReplacement:2864` с тем же
  unclipped базисом → матч вне окна принят; hidden (fold/sparse) матч
  по-прежнему reject без продвижения traversal (`confirmReplace:2703`
  return, `replaceAll:2738-2741` break);
- `M-y` (yankPop) с `lastYank` за краем окна — **проверено кодом**:
  guard `3677` на unclipped runs → видимая вставка вне окна принята;
  кольцо не расходуется до guard (`3678`);
- collapsed-точка вне окна — **проверено кодом**: точка внутри одного
  unclipped run → принята (раньше вечный reject+recenter).

## Закрытие M-2 круга 3 (`mxInsertText` без guard) — ЗАКРЫТ

`mxInsertText` (`EditorViewModel.kt:2382-2422`): после клампа к `[B,E]`
(2386-2393) и ДО `replaceTextRange` (2399)/`applyMxEdit` (2406) стоит
`if (rejectHiddenReplace(offset, offset)) return false` (2398) —
reveal+reject ДО любых source/history/dirty мутаций. Reveal — view-only
(`folding.reveal` + `sparse.revealLines` + окно; `projectionReveal:
2007-2041` не пишет буфер), retry проходит как ordinary write. Полнота:
все прямые ordinary write-path'ы VM проходят guard —
`onProjectionEdit` (guard `1898` → `replaceRanges` `1899`),
`applyReplacement` (`2864` → `2865`), `yank` (`3655`), `yankPop`
(`3677`), `replaceRange` (`3705` → `3706`), `mxInsertText` (`2398`);
`grep replaceTextRange(` даёт ровно эти три вызова плюс определение.
Structural Org cut/move — по-прежнему законное исключение (контракт:
«разрешённое structural исключение, не запрещать»).

Формы класса M-2 (collapsed hidden insert на пути палитры), по факту
проверки:

- sparse, строго внутри gap — **проверено** (тест
  `paletteInsertStrictlyInsideSparseGapIsRejectedBeforeMutation`,
  `EditorViewModelSparseTest.kt:448-466`, RED→GREEN; offset 10 строго
  внутри скрытой «body one»; source/dirty/undo нетронуты; retry
  «R» применяется);
- fold, строго внутри — **проверено** (тест
  `paletteInsertStrictlyInsideFoldIsRejectedBeforeMutation`,
  `EditorViewModelStructuralTest.kt:193-209`, RED→GREEN; offset 8 строго
  внутри «hidden»; retry применяется);
- insert на joint (граница скрытого диапазона) — **проверено кодом**:
  `start >= it.start && endExclusive <= it.endExclusive` допускает
  граничную точку; паритет с round-2-семантикой joints
  (`collapsedProjectionEditAtBothFoldJointSidesRemainsAllowed` остался
  зелёным в полном JVM);
- insert вне edit-окна (видимые байты) — **проверено кодом**: unclipped
  runs принимают; production-карет (`absoluteCursorOffset()`) видима/joint
  в любом случае.

## Регресс-контроль уже проверенных классов (round-1/2/3-формы)

- collapsed strictly-inside fold/sparse (yank/projectionEdit) — **не
  регрессировали, проверено**: тесты на месте
  (`collapsedYankStrictlyInsideFold…`, `collapsedProjectionEditStrictlyInsideFold…`,
  `collapsedYankInsideSparseGapRevealsAndRejects`,
  `collapsedProjectionEditInsideSparseGapRevealsAndRejects`); вычитание
  fold/sparse в `projectionVisibleRanges` не менялось, сменился только
  edit-параметр базового диапазона.
- non-empty через fold/sparse gap — **не регрессировали**: guard
  по-прежнему требует один containing-run; тесты
  `ordinaryYankAcrossAFoldRevealsAndRejectsBeforeMutation`,
  `ordinaryYankAcrossSparseGapRevealsAndRejectsBeforeMutation`,
  `queryReplaceMatchHiddenBeforeConfirmRevealsAndRejectsWithoutAdvancing`
  на месте; reveal перед reject сохранён.
- joints допускаются — **проверено** (код + тест
  `collapsedProjectionEditAtBothFoldJointSidesRemainsAllowed`).
- EGV/narrowing-кламп — **не сломан, проверено**: `clampOrdinaryRange`
  (1847-1859) без изменений; `mxInsertText`/`applyReplacement` сохраняют
  ручной кламп к `[B, partialEnd]`; unclipped runs сами оканчиваются на
  `narrowing.endOffset` (1977-1978), т.е. за-EGV-диапазон остаётся
  reject'ом, сужение reveal'ом не расширяется. `onProjectionEdit`
  валидирует длину (1897) и не клампится к сужению — как и в круге 3
  (поле не компилирует такие правки); вне-EGV вход остаётся reject'ом.
- поведение при отсутствии Loaded — **проверено**: guard `?: return false`
  (1868); все шесть вызывающих проверяют Loaded ДО guard'а без
  suspension между — путь недостижим, изменения против круга 3 нет.
- MC (C-2) и windowed scroll (C-3) дельтой не тронуты: `mcOrgVisibility`,
  marking/motion/fan-out guard'ы, `onWindowScrollExhausted:4828+` (его
  собственный `editWindow = null` — прежний, функционально обязательный
  для поиска следующей видимой строки за окном) — вне этой дельты, круги
  1–3 закрыли их; новых вызовов не появилось.

## Честность тестов дельты (пункт 4 задания)

- Четыре новых теста аддитивны; прежние формы не удалялись и не
  ослаблялись — имена round-2/3-тестов все на месте (см. списки выше).
- Единственная правка существующего тестового кода — параметры
  `killRing` у хелперов `viewModel`/`loadedWindowed`
  (`EditorViewModelWindowScrollTest.kt:72-97`) со значением по умолчанию:
  существующие call-site'ы не изменились, сетапы не ослаблены.
- RED-лог (`build/T-398-review3-red.log:127-139`) — 4/4 падают на дереве
  круга 3, номера строк совпадают с текущими файлами (440/466/193/448) —
  тесты действительно фиксируют дефекты круга 3, а не гипотетику.
- GREEN-лог (`build/T-398-review3-green.log:75-87`) — `:app:compileDebugKotlin`
  выполнен (production-фикс скомпилирован), `:app:testDebugUnitTest`
  SUCCESS.

## Замечания без статуса находки

- `%p` status-line (composition-захват buffer, счётчиковый guard) — по
  инструкции круга 4 не поднимается: дельта `EditorScreen.kt` не трогала,
  детерминированного пути не появилось.
- Nano-наблюдение (не дефект, в счётчики не входит): тест формы B
  пининирует факт замены региона (`inserted != null`, «* line 5000»
  исчез), но не содержимое вставки — строже было бы проверить «Y» в начале
  региона; для фиксировавшегося дефекта (вечный reject) текущих утверждений
  достаточно, RED это доказал.

## Проверки и AC

Прогоны ревьюера — только статические: чтение `EditorViewModel.kt`
(оба сайта дельты, все 6 вызовов guard'а, `clampOrdinaryRange`,
`projectionReveal`, `projectionVisibleRanges`, `publishPoint`/`setMark`/
`onWindowScrolledToLine`), `EditorFolding.kt` (`hiddenRanges`,
`visibleRuns`, `merge`), три тестовых класса, RED/GREEN-логи. Счётчики
гейтов сверены арифметически с кругом 3 (1593+4=1597; device/connected
без изменений). `git diff c8fa0f33` исполнить нельзя (shell denied) —
состояние сайтов круга 3 сверенo по точным цитатам отчёта круга 3
(`rejectHiddenReplace:1858-1863` с `projectionVisibleRanges()`;
`mxInsertText` «после клампа сразу replaceTextRange»), текущее дерево
соответствует заявленной дельте и не содержит других расхождений с
описанием дельты в проверенных участках.

| Пункт | Результат независимой проверки |
|---|---|
| Круг-3 M-1 / AC-1 | **закрыт**: базис guard'а — unclipped runs сужения, паритет mcOrgVisibility; формы A и B — RED→GREEN; транзиент `y`, `M-y`, collapsed вне окна — кодом; fold/sparse-crossing по-прежнему reject (visibleRuns не сливает runs) |
| Круг-3 M-2 / AC-1 | **закрыт**: guard в `mxInsertText` до source/history/dirty, retry применяется; fold+sparse тесты RED→GREEN; все ordinary write-path'ы VM прошли guard, structural-исключение сохранено |
| Регресс round-2/3 форм | **нет**: collapsed/joints/non-empty через gap/кламп к сужению/reveal перед reject — кодом и наличием тестов; MC/scroll — вне дельты |
| AC-1 | **закрыт** |
| AC-2 | закрыт (круги 1–3; дельта C-2 не трогала) |
| AC-3 | закрыт (круги 1–3; дельта C-3 не трогала) |
| AC-4 | принят по заявленным фактам гейтов на этом дереве (1597/1597 JVM, core зелёные, device 34/34, `check.sh` SUCCESS, connected 765/765; счётчики согласованы); собственные перепроверки не выполнены — окружение отклонило shell/gradlew |
| AC-5 | **PASS настоящего R-REVIEW-IND** — четвёртый круг из максимум пяти не потребовался для дефектов; финальный debug-деплой и реестр — за primary |

Для завершения задачи остаётся владельческий шаг AC-5 (финальный
debug-деплой + реестр + закрытие T-388/T-398 слиянием в `main`).
