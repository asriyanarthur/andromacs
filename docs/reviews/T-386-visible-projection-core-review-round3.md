# T-386 — независимое ревью, круг 3 (R-REVIEW-IND)

- **Дата:** 2026-12-12
- **Роль:** R-REVIEW-IND (docs/15-agent-workflow.md), ревьюер со свежим контекстом
- **Объект:** дельта `e907254f..c508074e`, один коммит
  `c508074e fix(editor): close the minor findings of the T-386 review round 2`;
  патчи `build/review-t386/r3-01…r3-03`.
- **Правило:** код не правился; в репозитории изменён только этот файл. Прогонов не было
  (shell у ревьюера отсутствует) — «фактически» в репродьюсерах получено трассировкой кода
  итоговых файлов.

## Вердикт: **PASS**

| Blocker | Major | Minor |
|---|---|---|
| 0 | 0 | 2 |

- Четыре находки круга 2 закрыты (m-1, m-3, m-4 — полностью; m-5 — для цепочки прямых команд и
  осознанным отказом для «нормализация + старт composition»), вопросы Q-4, Q-5, Q-6 закрыты;
  решение принять m-2 как есть оценено как допустимый остаток (§3).
- Blocker'ов и major в дельте не найдено. Два minor: **m-6** — в нормализованном кадре теряется
  выделение, выставленное после последней текстовой правки (регрессия дельты для
  selection-only-команды; дефект снятия кода M39); **m-7** — контракт круга 3 ссылается на
  `profile-4.log` как на зелёный прогон, а в файле 171/1 failed (итоговое дерево зелёное по
  другим логам).
- Скрытые байты: путей, при которых скомпилированная правка меняет скрытые байты, пишет по
  устаревшему токену, публикует частичную правку либо теряет/дублирует правку или undo-шаг,
  статически не найдено (§4). Новое отображение кадра в координаты опубликованного текста
  переводит команду IME в ту же правку источника, что и путь с наблюдателем между командами.

### Сводка новых находок

| ID | Класс | Суть | Место |
|---|---|---|---|
| m-6 | minor (регрессия дельты + остаток m-5) | Нормализованный кадр публикует выделение последней **текстовой** правки: selection-only-команда после нормализующей принята (`staleCount` не растёт), но её выделение отброшено; выделение, показанное полем без трансформации, — тоже | `ProjectedEditSession.kt:696-702` (`publish(after, after.publicValue)`, `rewriteFinally`), `:823-826` (ветка `SelectionOnly` без переноса выделения) |
| m-7 | minor (доказательство прогонов) | Контракт круга 3: «171 тест, 0 падений (`build/T-386-round3-profile-4.log`)» — в этом файле `171 tests completed, 1 failed`, `BUILD FAILED` | `round3-contract.md`, «Факты прогонов» |

## 1. Входы и границы ревью

**Прочитано полностью:**

- `build/review-t386/round3-contract.md`, `build/review-t386/contract.md`
- `docs/reviews/T-386-visible-projection-core-review-round2.md` (m-1…m-5, Q-1…Q-11)
- `docs/reviews/T-386-visible-projection-core-review.md` (отчёт круга 1)
- `docs/adr/0027-editor-only-visible-projection.md`
- `docs/specs/S-066-editor-only-org-buffer.md` (целиком; проверялись §5, §8, §11)
- патчи дельты: `r3-01-VisibleProjectionEditCompiler.patch`,
  `r3-02-ProjectedEditSession.patch`, `r3-03-test-VisibleProjectionEditCompilerTest.patch`
- итоговые файлы: `final-02-VisibleProjection.patch`, `final-03-VisibleProjectionEditCompiler.patch`,
  `final-04-ProjectedEditSession.patch` (целиком, 1016 строк файла)
- поведенческий oracle `app/src/androidTest/java/…/spike/StateVisibleProjectionSpikeHarness.kt`
- `build/mutation-t386/mutate.py`, `build/mutation-t386/summary-round3.log`

**Прочитано фрагментарно (статическая сверка):** тестовый двой `Editor` и сценарии
`final-06-test-VisibleProjectionEditCompilerTest.patch` (все ассерты `reissueCount`, тесты
`same-frame commits and a selection are both accepted`, `MIN-1…MIN-4`, `a redundant visibility
request changes nothing`, `a composing command queued before a reissue is stale at once`,
`insert at the end of a document with a final newline…`); `grep` по `final-05` (тест
инвертированного диапазона); логи мутантов M39, M43, M45 (оба имени), M50–M54
(`BUILD|FAILED|tests completed`) и M09, M15, M46–M48 (строка теста `…stale at once`);
`build/T-386-round3-profile-{1,2,3,4}.log`, `build/T-386-round3-core-editor.log`,
`build/T-386-round3-check.log` (`grep` счётчиков).

**Не читалось (по правилу):** `docs/HANDOFF.md`, `docs/STATE.md`, `docs/BACKLOG.md`, файл задачи
`docs/tasks/T-386-*`, другие файлы `docs/reviews/`, история коммитов, исходники в дереве
`core/editor/src/...`, отчёты автора.

**Оговорки:**

- Тесты не запускались. «Ожидание» в репродьюсерах — по ADR/спеке/контракту/KDoc и поведению
  соседнего (ненормализованного) пути, «фактически» — по трассировке. Первому исполнителю нужно
  запустить репродьюсеры m-6.
- Ссылки на строки: для `final-02/03/04/06` — строка файла (строка патча минус 6).
- Тело `EditorBuffer.replaceRanges` вне хунков не видно (Q-11 круга 2 сохраняется).
- Поведение Compose (что попадает в `InputTransformation`, заканчивает ли перезапись поля
  composition) не проверялось — Q-1, Q-2 круга 2 перенесены в T-387.
- Определение мутанта M53 в текущем `mutate.py` отсутствует (удалён); о том, что он мутировал,
  — предположение (§7).

## 2. Закрытие находок круга 2

| Круг 2 | Статус | Место в патче | Тест-страж (падает без исправления) |
|---|---|---|---|
| m-1 — `requestVisibility` терял маркер позиции caret «ничего не видно»; избыточный запрос создавал поколение | **закрыта** | `requestVisibility` (`ProjectedEditSession.kt:441-452`): диапазоны один раз прогоняются через `VisibleProjection.of` — валидация, канонизация, сохранение маркера пустым run'ом; отложенный запрос хранится как `requested.visibleRanges()` (`:444`); сравнение каноническое — `requested.runs == current.projection.runs` (`:447`); `reveal` больше не прогоняет через `union` (`:465-466`) | `R2-m1 a projection that shows nothing survives a visibility request` (тест: 2128); M43 (3 red), M18 |
| m-2 — на конце открытой сессии коммитится текст, которого не создала ни одна команда | **принята как остаток** (решение владельца/исполнителя; оценка — §3) | код не менялся: `:364` (условие «text nobody projected» отключено при открытой сессии), `:643-667` (ветка `base != null`) | — (сознательно без стража) |
| m-3 — «MAJ-1 … with a selection change»: выделение не менялось | **закрыта** | `MAJ-1 the end of a composition with a selection change and no text command` (тест: 1679): caret ставится перед `가` (`point(8)`), ассерты `point(15)` и `point(8)` в поле | M27 (4 red, имя теста в списке) |
| m-4 — KDoc обещали больше, чем код; `reissueCount`; `INSERTION_AWAY_FROM_SELECTION` не asserted | **закрыта** | `VisibleProjectionEditCompiler.kt:34-37` (`REVEAL_REJECT` — «what the [ProjectionRevealPolicy] names is revealed»), `:394-399` (политика — обязательный аргумент, «there is no default»); KDoc `requestVisibility` `:424-431` («With no composition in the way…», «compared in canonical form»); `publish` считает инструкции `RewriteField` (`:331-335`), `applyVisibility` больше не добавляет `+1` сам; ассерт причины в `each guard names its reason` (тест: 371-383) | `R2-m4 a visibility request after a recovery is one reissue` (тест: 2170); M54 (3 red), M35 (`each guard names its reason`), M26, M30 |
| m-5 — нормализующая команда рвала цепочку кадра; «нормализация + старт composition» теряли composition | **закрыта** для цепочки прямых команд; для composition — **закрыта решением «отказ fail-closed»** (не ожиданием «те же edits» из репродьюсера круга 2; остаток — §9, Q-E) | `chained` (`:720-730`): цепочка по кандидатам IME (`pending[index-1].candidate`), первая команда — по опубликованному значению и токену; `inPublishedCoordinates` (`:743-754`): отображение только для дописанного хвоста, иначе `null` → stale; конец кадра `:696-706`: одна инструкция `rewriteFinally`; `prepareCompositionBase` `:610-617`: нормализующая прямая команда + composition → `refusePending`, прямые правки остаются | `R2-m5 two direct commands of one frame at the virtual end keep both` (тест: 2226) — M50, M52; `R2-m5b a composition that starts right after a normalizing command of one frame is refused - the direct edit stays` (тест: 2264) — M51, M13, M16, M24; `R2-m5c a command of one frame inside text normalized just before is stale` (тест: 2300) — пин без мутанта (§7) |

**Вопросы Q-4…Q-6:**

| Вопрос | Статус | Место | Страж |
|---|---|---|---|
| Q-4 — после применённой отложенной видимости `session.composing` оставался `true` | **закрыт** | `observe` публикует состояние после `observeInto` (`:284`, `publish(…)`), `publish` повторяет `published()` уже с учётом перезаписи от `applyPendingVisibility` (`:316`, `:331-335`); то же на входе `cancelComposition` | `a deferred visibility applied by a refused observation ends the composition the session reports` (тест: 2207); M24, M25, M29 |
| Q-5 — инвертированный диапазон отложенного запроса бросал исключение внутри `observe` | **закрыт конструктивно** | `requestVisibility` строит `requested` через `VisibleProjection.of` до ветки отложения (`:441-444`) — `require(endExclusive >= start)` срабатывает в точке запроса, состояние не присвоено; в очереди всегда канонические диапазоны, `remapRanges` порядок не переворачивает | теста уровня сессии нет (только `VisibleProjectionTest > an inverted range is a programming error`) — рекомендуется пин, §9 Q-G |
| Q-6 — ветка «избыточный запрос заменяет отложенный» не покрыта | **закрыт** | `:447-449` | `a redundant visibility request replaces an older deferred one without a rewrite` (тест: 2187); M43 |

**Удалённые мутанты M39 и M53** — §7. Кратко: M39 — код `.copy(publicValue = candidate)` убран
обоснованно (с ним нормализованная ветвь публиковала бы текст без хвоста), но вывод «код не
нужен» верен лишь для цепочки: его вторая роль — перенос выделения в конечную публикацию кадра —
потеряна (m-6). M53 — убран допустимо: единственное наблюдаемое различие — безобидное лишнее
повышение поколения в `cancelComposition` после отказа, переписавшего поле.

## 3. Оценка решения «m-2 принять как есть»

**Ситуация.** Открыта сессия composition, поле перестало быть composing без live-команды
(`finishComposingText`). Наблюдаемое значение компилируется как `base.value → observed` одной
правкой без сверки `observed.text == queuedValue.text`.

**Оценка по ADR §3/§4 — допустимо оставить как остаток до T-387.**

1. ADR §4 требует, чтобы результат не зависел от scheduling observer и чтобы commit не терялся.
   Строгая сверка на конце сессии вернула бы MAJ-1 для обычного случая IME: `commitText` может
   отличаться от последнего tentative (автозамена) и прийти мимо `InputTransformation`.
   Доверие полю на терминальном наблюдении — необходимое следствие §4, а не отступление от него.
2. Требование ADR §3 «непроецированный public text отклоняется до любых source/dirty/undo
   mutations» выполнено везде, кроме единственного терминального наблюдения открытой сессии — и
   там текст проходит те же проверки до первой мутации: токен поколения
   (`requireCurrentToken = true`, `:810`), равенство базового текста проекции (`:810`), все
   guard'ы компилятора (один run, стыки, скрытые байты → reveal+reject).
3. Достижимость остатка требует записи в поле мимо live-трансформации либо неотменённой
   отклонённой команды — defense in depth, как и у исходного MIN-4; oracle ведёт себя так же
   (`observeWithoutComposition`, `:246-267`).

**Условия, при которых решение остаётся допустимым:** (а) проверить на устройстве в T-387, каким
путём приходит commit и может ли наблюдаемый текст отличаться от tentative (Q-1/O-1 кругов 1–2);
(б) задокументировать исключение в KDoc `observe` — сейчас «a public text nobody projected …
refused» обещано безоговорочно (`:263-277`), исключение описано только комментарием внутри
`refusal` (`:361-363`); (в) адаптер обязан звать `rebase` после каждой внешней правки (Q-3 круга
2: у этого пути нет пред-guard'а «видимый текст источника равен `projectedText`»).

## 4. Acceptance criteria и безопасность данных

| AC | Статус | Доказательство |
|---|---|---|
| AC-1 mapping | выполнен | `VisibleProjection.kt` дельтой не тронут |
| AC-2 edits | выполнен | компилятор менялся только KDoc; M01–M06, M34–M36; новый ассерт `INSERTION_AWAY_FROM_SELECTION` |
| AC-3 versions | выполнен | избыточный запрос не двигает поколение (M43, `a redundant visibility request changes nothing`); цепочка кадра — по значению (M45), первая команда — по токену (M07, M08); external всегда stale (M10) |
| AC-4 composition | выполнен; остатки minor | R2-m5/R2-m5b/R2-m5c, M13, M24, M50–M52; отложенная видимость один раз (M25, M26). Остатки: отказ composition после нормализующей команды (Q-E), потеря выделения в нормализованном кадре (m-6) |
| AC-5 mutation order | выполнен | состояние присваивается последним в каждом входе (`publish` после `observeInto`); `requestVisibility` валидирует диапазоны до присваивания — исключение оставляет состояние прежним; `rewriteFinally` удаляет только `RewriteField`, число `ApplySourceEdit` не меняется |
| AC-6 tests | выполнен; замечание к доказательству | `core-editor.log`: 631 PASSED, `BUILD SUCCESSFUL`; `check.log`: 4× `BUILD SUCCESSFUL`, cargo `ok`; мутации 46/51 (§7). Ссылка на профильный лог в контракте неверна — m-7 |

**Цепочка кадра (проверено трассировкой).**

- **Та же правка, что сделал IME.** Общий префикс/суффикс diff'а для пары `(raw + tail,
  candidate + tail)` совпадает с diff'ом пары `(raw, candidate)`: первое расхождение лежит до
  хвоста, поэтому `prefix` тот же, а `suffix` больше ровно на `tail.length` и ограничен тем же
  `maxSuffix + tail.length`. Позиция и содержание замены не меняются; хвост остаётся после
  отредактированного диапазона. `R2-m5`: `[X, Y]` в одном кадре → `RangeEdit(2,2,"X")`,
  `RangeEdit(3,3,"Y")` — те же правки, что при наблюдателе между командами.
- **Хвост — всегда `"\n"` в самом конце видимого текста.** `keepsFinalNewline` требует
  `start == end == source.length`, значит вставка лежит в конце последнего run'а и
  `oldText.substring(oldEnd)` пусто; `published = raw + "\n"`. Иной нормализации с ростом текста
  нет: CRLF/CR → LF только укорачивает, `published.startsWith(raw)` ложно → `null` → stale
  (`R2-m5c`). Даже без этой ветки `applyLive` отклонил бы команду по `baseValue.text !=
  projectedText` (`:810`) — две независимые проверки.
- **Не переносится и не дублируется.** Смещения до хвоста в сырых и опубликованных координатах
  совпадают, выделение кандидата переносится без изменений; каждая принятая команда даёт ровно
  один `ApplySourceEdit`; `rewriteFinally` их не трогает. «Набрать X и стереть» в одном кадре на
  виртуальном конце даёт тот же источник `"a\n\n"`, что и путь с наблюдателем между командами
  (сохранённый финальный перенос — семантика OQ-S066-1, в обоих таймингах одинаково).
- **Команда, которая должна была быть stale, не компилируется.** Токен сверяется у первой
  команды кадра (`:726`), каждая следующая — ровно с кандидатом предыдущей (`:727-728`), а
  `requestLive` допускает команду только при `original == queuedValue`. Видимая в середине кадра
  смена видимости или `select()` рвёт цепь по первой команде (существующие тесты, M07, M45).
  Отображение координат не обходит ни одну из этих проверок: оно применяется после них.
- **`staleCount`/`reissueCount`.** `staleCount`: отказ всего остатка кадра — `+1` (R2-m5b, R2-m5c
  — по 1; R2-m5 — 0). `reissueCount` теперь равен числу инструкций `RewriteField` в вызове
  (`:331-335`), включая перезапись нормализации и отказа; после `recover` внутри
  `requestVisibility` — 1 вместо 2 (R2-m4). Смысл счётчика изменён — Q-I.
- **Одна инструкция переписать поле.** В полностью принятом нормализованном кадре — ровно одна,
  с итоговым текстом и хвостом (M52). В кадре, который после нормализующей и принятой правки
  кончается отказом или reveal, в списке остаются две `RewriteField` — конечное состояние поля
  верное (Q-B).

**Скрытые байты.** Отображённая команда проходит тот же `compile`: диапазон правки обязан лежать
в одном run'е (`containingRun`), вставка на стыке — по affinity/стороне выделения либо
`Reveal`, `ProjectedEditPlan` требует неизменного `hiddenLength`, проекция после правки сверяется
с текстом источника. Хвост не сдвигает стыки. Выделение поверх скрытых байтов и Backspace/Delete
на стыке в отображённых координатах дают тот же `Reveal`, что и в сырых.

**Устаревший токен.** Поздний кандидат после нормализованного кадра stale: правки сдвинули
`editCount`/`projectionVersion`. Перезапись поля, не применённая владельцем, даёт `original !=
queuedValue` на следующей команде — fail-closed.

**Частичная правка, потеря и дублирование.** Исключение в любом входе выбрасывается до
`state = …`; эффекты не возвращаются, источник не тронут. Отказ после принятых правок кадра
оставляет их в списке (владелец применяет по порядку) и возвращает поле на текущую проекцию.

## 5. Новые дефекты

Репродьюсеры — методы класса `VisibleProjectionEditCompilerTest` (двой `Editor`, хелперы
`point`, `accept`, `stale`). Не запускались.

### m-6 (minor, регрессия дельты) — нормализованный кадр теряет выделение, выставленное после последней текстовой правки

**Место.** `ProjectedEditSession.kt:696-702` (конец цикла pending: `publish(after,
after.publicValue)` и `work.rewriteFinally(after.publicValue.text, after.publicValue.selection)`);
`:823-826` (ветка `SelectionOnly` шага `applyLive` больше не переносит выделение кандидата).

**Что не так.** В нормализованном кадре публикация берёт `after.publicValue` — значение
последнего шага `Edited`. Если после нормализующей команды кадр продолжается, выделение
публикуется не то, которое выбрал IME/пользователь:

1. **Selection-only-команда после нормализующей** (новое в дельте). До дельты такая команда была
   stale (`item.base != after.publicValue`: тексты различаются хвостом) — явный отказ,
   `staleCount + 1`. Теперь `chained` допускает её, `applyLive` возвращает `ACCEPT`
   (`SelectionOnly`, `followSelection` обновляет только `absoluteSelection`), а `publicValue`
   остаётся значением правки. Конечная `publish` перезаписывает и `absoluteSelection`
   выделением правки, `rewriteFinally` ставит caret поля туда же. Команда принята, счётчики
   чистые (`staleCount == 0`), эффект отброшен.
2. **Выделение, показанное полем без трансформации** (тап; код круга 2). В ненормализованном
   кадре `publish(after, observed)` такое выделение сохраняет — закреплено тестом `same-frame
   commits and a selection are both accepted`. В нормализованном — теряется.

Oracle в обоих случаях публикует выделение последнего значения (`publicValue = item.candidate`,
затем `observed.selection`), расхождение с ним ничем не оправдано. Причина — в том, как снят код
мутанта M39: оставить `publicValue = candidate` было нельзя (ветвь опубликовала бы сырой текст без
хвоста), но переносить нужно было только выделение, а не всё значение.

```kotlin
@Test
fun `R3-m6 - a selection-only command after a normalizing one keeps the caret it chose`() {
    // The observer runs between the commands: the caret stays where the IME put it.
    val split = Editor("a\n", listOf(SourceRange(0, 2)))
    split.select(point(2))
    assertEquals(accept, split.queue("a\nX", point(3)))
    split.sync()
    assertEquals(accept, split.queue("a\nX\n", point(1)))              // setSelection
    split.sync()
    assertEquals(ProjectedValue("a\nX\n", point(1)), split.field)       // проходит

    // The same two commands in one frame.
    val oneFrame = Editor("a\n", listOf(SourceRange(0, 2)))
    oneFrame.select(point(2))
    assertEquals(accept, oneFrame.queue("a\nX", point(3)))
    assertEquals(accept, oneFrame.queue("a\nX", point(1)))
    oneFrame.sync()
    assertEquals("a\nX\n", oneFrame.source)
    assertEquals(0, oneFrame.session.staleCount)
    assertEquals(ProjectedValue("a\nX\n", point(1)), oneFrame.field)                 // фактическое: point(3)
    assertEquals(ProjectionSelection.point(1), oneFrame.session.absoluteSelection)   // фактическое: point(3)

    // Control — the same frame without normalization keeps the selection.
    val control = Editor("ab\n", listOf(SourceRange(0, 3)))
    control.select(point(1))
    assertEquals(accept, control.queue("aXb\n", point(2)))
    assertEquals(accept, control.queue("aXb\n", point(1)))
    control.sync()
    assertEquals(ProjectedValue("aXb\n", point(1)), control.field)     // проходит

    // A selection the field shows without a transformation.
    val tapped = Editor("a\n", listOf(SourceRange(0, 2)))
    tapped.select(point(2))
    assertEquals(accept, tapped.queue("a\nX", point(3)))
    tapped.field = ProjectedValue(tapped.field.text, point(1))
    tapped.sync()
    assertEquals(ProjectedValue("a\nX\n", point(1)), tapped.field)     // фактическое: point(3)
}
```

**Почему minor.** Скрытые байты не затронуты, правки те же, состояние сессии внутренне согласовано
(`assertConsistent()` проходит: поле равно `fieldValue`), следующая команда IME по фактическому
полю принимается. Потеряно движение caret, не текст. Калибр — как у MIN-1 круга 1 и m-5 круга 2
(потеря ввода в пакете одного кадра, fail-closed). Отличие от них: здесь команда не отклонена, а
молча принята без эффекта. Если владелец считает «принятая команда с отброшенным эффектом на
достижимом пути» major — вердикт меняется на FAIL по одному этому пункту (Q-J).

**Направление.** Переносить через шаги кадра только выделение (для `SelectionOnly` — выделение
кандидата в опубликованных координатах) и публиковать в конце нормализованного кадра текст
последней правки с этим выделением; для дописанного хвоста допустимо и `observed.selection`.

### m-7 (minor, доказательство) — контракт круга 3 ссылается на красный лог как на зелёный

**Место.** `build/review-t386/round3-contract.md`, «Факты прогонов».

**Что не так.** Утверждение: «Профильный запуск … 171 тест, 0 падений
(`build/T-386-round3-profile-4.log`…)». Статическая сверка файла:

```
> Task :core:editor:test FAILED
VisibleProjectionEditCompilerTest > a composing command queued before a reissue is stale at once FAILED
    org.junit.ComparisonFailure: expected:<* Head⏎> but was:<* Head⏎body⏎* Tail⏎>
        at …VisibleProjectionEditCompilerTest.kt:1474
171 tests completed, 1 failed
BUILD FAILED
```

В итоговом файле теста строка 1474 — `assertEquals(shown, composing.field.text)`; ожидание
`"* Head\n"` в ней нет — лог оставлен более ранней версией второго блока этого теста. То есть
`profile-4.log` — промежуточный red-прогон, а не итоговый зелёный.

**Что подтверждается.** `T-386-round3-profile-3.log` — 171 PASSED, `BUILD SUCCESSFUL`, все тесты
круга 3 на месте, но он старше итоговой правки теста `…stale at once`. Итоговое дерево зелёное по:
`T-386-round3-core-editor.log` (631 PASSED, `BUILD SUCCESSFUL`, `…stale at once PASSED`),
`T-386-round3-check.log` (4× `BUILD SUCCESSFUL`), логам пяти выживших мутантов финального прогона
(171 PASSED каждый).

**Репродьюсер (статический).** `grep -E 'tests completed|BUILD' build/T-386-round3-profile-4.log`
→ `171 tests completed, 1 failed`, `BUILD FAILED`. Ожидание — файл, на который ссылается контракт,
содержит `BUILD SUCCESSFUL` и 171 PASSED.

**Почему minor.** AC-6 подтверждён другими логами; дефект — в ссылке, а не в коде. Но «факты
прогонов» — единственное доказательство ревьюера без shell: нужно перезапустить профильную команду
из контракта, сохранить лог и поправить ссылку (в контракте и в handoff).

## 6. Проверено — замечаний нет

- **m-1.** Непосредственный запрос с маркером `point(3)` на полностью скрытом документе: та же
  версия, `absoluteSelection == point(3)`, без клампа и перезаписи; следующий ввод — `RangeEdit(3,
  3, "X")`. Запрос маркера в другую позицию — реальная смена (версия `+1`, кламп), `select` снимает
  кламп, ввод идёт в новую позицию. Пустой документ: избыточный запрос не делает команду в очереди
  stale, `reissueCount == 0`. Отложенный запрос хранит маркер и применяет его без переноса на `0`.
- **m-4.** KDoc компилятора и сессии соответствуют коду; `reissueCount` считает то, что выполняет
  владелец; после `recover` в `requestVisibility` одна инструкция и `+1`; причина
  `INSERTION_AWAY_FROM_SELECTION` asserted на проекции из трёх run'ов (мутант M35 падает).
- **Q-4.** Отказ по выделению вне текста (`MoveSelection`) + отложенная видимость: одна
  перезапись, `composing == false`, сессия не «залипшая».
- **Q-5.** Инвертированный диапазон не может быть отложен; `rebase` и `reveal` идут через `of`.
- **Q-6.** Избыточный запрос снимает старый отложенный без нового поколения и перезаписи.
- **Цепочка кадра.** Три команды в одном кадре на виртуальном конце; Enter после вставки
  (`"a\nX"` → `"a\nXY\n"` сливается с сохранённым финальным переносом); Backspace и повтор
  Backspace в одном кадре; paste с CRLF в первой команде — вторая stale; нормализация внутри
  composition на commit — выделение переносится `remapSelection`, противоречий нет.
- **Composition после нормализующей команды.** Отказ: прямая правка остаётся, ровно одна
  перезапись (инструкция нормализации заменена инструкцией отказа), `staleCount == 1`, сессия
  закрыта, `composing == false`, `queuedValue` равен переписанному полю — следующая команда IME
  принимается и даёт те же две правки, что путь с наблюдателем между командами (R2-m5b). Тот же
  кадр при наблюдателе, которому поле уже не composing, даёт обе правки как прямые.
- **`rewriteFinally`.** Удаляет только `RewriteField`, где бы они ни стояли; `MoveSelection` в
  хвосте снимается; отложенная видимость в конце заменяет итоговую перезапись одной своей.
- **`publish`.** Вызывается ровно один раз на каждом выходе каждого входа (`observe`,
  `cancelComposition` — оба выхода, `requestVisibility` — все три, `rebase`); счётчик монотонный и
  не может задвоиться внутри вызова. `select()` перезаписей не возвращает.
- **`requestVisibility`.** `compositionOpen` не откладывает после `recover`; запрос заменяет старый
  отложенный; диапазоны обрезаются по источнику; исключение после `recover` не меняет состояние.
- **Тесты дельты.** Каждый заявленный страж содержателен и убивает хотя бы одного мутанта, кроме
  пина R2-m5c (§7): изменённый тест m-3 выполняет сценарий в имени; добавленный блок в
  `a composing command queued before a reissue is stale at once` закрепляет отказ до якоря (M08).
  Вакуумных ассертов и property-тестов, которые не могут упасть, в дельте нет.

## 7. Мутационный контроль круга 3

Статическая сверка: `summary-round3.log` — 51 мутант (M01–M21, M22-комбинированный, M23–M48,
M50–M52, M54), 46 KILLED, 5 SURVIVED; `unchanged … : True` для всех четырёх файлов. Счётчики
`171 tests completed, N failed` и имена упавших в логах M43 (3), M45 (2), M50 (1), M51 (1),
M52 (1), M54 (3) совпадают с summary.

| Мутант | Guard дельты | Убит |
|---|---|---|
| M43 | каноническое сравнение видимости | `a redundant visibility request changes nothing`, R2-m1, `…replaces an older deferred one…` |
| M45 | цепочка кадра по значению (база = предыдущий кандидат / опубликованное значение) | `a programmatic selection between a live command and the observer…`, `…inside a composition batch…` |
| M50 | отображение в координаты опубликованного текста | R2-m5 |
| M51 | composition после нормализующей команды — stale | R2-m5b |
| M52 | одна инструкция поля в конце нормализованного кадра | R2-m5 (`rewrites.size == 1`) |
| M54 | `reissueCount` считает инструкции | 3 теста, в том числе R2-m4 |

**Выжившие M09, M15, M46, M47, M48** — обоснованно (те же аргументы, что в круге 2; дельта их не
меняла: `applyLive` вызывается лишь при `compositionBase == null` либо с `requireCurrentToken`,
`requestLive` строит соседние элементы очереди равными по построению). Все пять объявлены в
`EXPECTED_TO_SURVIVE`; незаявленных выживших нет.

**Удалённый M39** (`M39-selection-only-command-cuts-the-chain.log`: `BUILD SUCCESSFUL`, 171 тест —
выживший промежуточного прогона). Мутировал `publicValue = candidate` в ветке `SelectionOnly`.
Убран из набора вместе с кодом. Вывод: **для цепочки код не нужен — верно** (`chained` держит её по
кандидатам, MIN-1 проходит); **«код не нужен» в целом — неверно**: в нормализованной ветви конечной
публикации `after.publicValue` обязан нести выделение последней команды. Выживание M39 было
сигналом не о неиспользуемости, а о смене поведения — m-6.

**Удалённый M53** (`M53-published-last.log`: `BUILD SUCCESSFUL` — выживший). Определения в
`mutate.py` нет; по имени и формулировке контракта («вход публикует состояние после
`observeInto`») предположительно мутировал внутренний `published()` в `observeInto` (`:312`) —
строка в итоговом коде осталась. Убран допустимо, но «ненаблюдаем» — неточно: результат
`observeInto` читается до повторной публикации в `cancelComposition` (`val base =
current.compositionBase`, `:499-500`). После отказа, переписавшего поле под якорной сессией
(например MIN-4: `cancelComposition` с непроецированным текстом при `composing == true`), текущий
код закрывает сессию и не трогает поколение; без внутренней проверки `cancelComposition` идёт в
ветку отмены — то же поле, но `projectionVersion + 1`. Различие безвредно (oracle в своей
`cancelComposition` ведёт себя как мутант), теста на «cancel после отказавшей перезаписи» нет.
Варианты: считывать `base` после `published(...)` в `cancelComposition` или добавить пин.

**R2-m5c** не убивает ни одного мутанта: ветка `!published.startsWith(raw) → null` даёт тот же
stale, что и проверка `baseValue.text != projectedText` в `applyLive`; мутанта на неё нет. Это
необъявленная defense in depth, не дефект теста.

## 8. Решения круга, расходящиеся с oracle

| Решение круга 3 | Oracle | Оценка |
|---|---|---|
| Команда после нормализующей компилируется в координатах опубликованного текста | Нормализации нет (`source.replaceRange`, `check(candidate.text == nextProjection.visibleText)`) | **Принимаю.** Правки совпадают с путём «наблюдатель между командами»; выводит ту же правку, что сделал IME |
| Composition, начатая после нормализующей команды кадра, — stale | При несовпадении базы — `rejectPendingAsStale` + `reissueCurrentProjection` | **Принимаю как остаток** (в духе oracle — fail-closed). Буква ADR §4 / AC-4 («результат не зависит от scheduling observer») для этого тайминга не выполнена: при наблюдателе между командами tentative-текст сохраняется. Решение за владельцем — Q-E |
| Выделение после нормализующей команды кадра теряется | `publicValue = item.candidate`, затем `observed.selection` | **Не принимаю** — m-6 |
| Избыточный запрос видимости ничего не меняет | Любой запрос поднимает поколение и переписывает поле | **Принимаю** (как в круге 2: FR-14, O-5). Теперь и для проекции «ничего не видно» |
| Отложенный запрос валидируется в точке запроса | `pendingVisibility = ranges` без проверки, `require` — при применении | **Принимаю** (отказ раньше, вне наблюдения) |
| `reissueCount` — число перезаписей поля | `contentReissueCount` считает принятые правки | Расхождение существовало; дельта уточнила смысл счётчика (Q-I) |
| Конец сессии доверяет полю (m-2) | Так же | Паритет; §3 |

## 9. Вопросы и предположения

- **Q-A (предположение).** О содержании M53 — вывод по имени лога и формулировке контракта; сам
  мутант из `mutate.py` удалён. Если он мутировал другое, абзац §7 о M53 не применяется.
- **Q-B (без класса).** Кадр «нормализующая → принятая → отказ/reveal» выдаёт две `RewriteField`:
  промежуточная инструкция нормализации остаётся, если за ней стоит `ApplySourceEdit` (пример:
  `"a\nHID\nb\n"`, видимо `a\nb\n`; `X` на конце, `Y`, затем caret на стык и Backspace/Delete —
  `Reveal`).
  Владелец применяет их по порядку, итоговое состояние верно, `reissueCount +2`. KDoc
  `rewriteFinally` («…superseded, wherever it is in the list») верен только для полностью
  принятого кадра.
- **Q-C.** Избыточный запрос, отложенный из-за composition, применяется в её конце как настоящий
  reissue: новое поколение и перезапись. KDoc это оговаривает («With no composition in the way»).
  Если адаптер будет запрашивать видимость на каждое изменение fold-state, во время composition
  это даст лишний reissue; можно применять каноническое короткое замыкание и в
  `applyPendingVisibility`.
- **Q-D (T-387).** Остаток m-2: проверить на устройстве путь commit'а и возможное расхождение
  commit-текста с tentative; записать исключение в KDoc `observe`.
- **Q-E (решение владельца).** Отказ composition после нормализующей команды того же кадра:
  tentative-текст (`가` в R2-m5b) исчезает. Для человека почти недостижимо (первый символ на
  виртуальном конце документа с финальным переносом — обычная правка, и в том же кадре — старт
  composition). Альтернатива — якорить сессию на нормализованном значении и переписывать поле
  tentative-текстом с хвостом — удовлетворяет AC-4, но требует дополнительного состояния «поле
  показывало сырой текст» до конца сессии. Пересмотреть вместе с OQ-S066-1.
- **Q-F (вне дельты).** `select()` между первой composing-командой и наблюдателем не отбрасывает
  её: `prepareCompositionBase` при `sessionStart == 0` сравнивает базу с самой собой и якорит
  сессию на значении до `select()`. Текст компилируется верно, но cancel возвращает caret на
  позицию до `select()`, тогда как в пути без composition тот же порядок отбрасывает команду.
  Адаптеру не следует звать `select()`, пока поле composing, даже если `hasCompositionBase ==
  false`.
- **Q-G.** Q-5 закрыт без теста уровня сессии. Пин:
  `assertFailsWith<IllegalArgumentException> { session.requestVisibility(listOf(SourceRange(7, 0)), source) }`
  + `assertNull(session.pendingVisibility)` + состояние прежнее.
- **Q-I.** Смысл `reissueCount` изменился: теперь это все `RewriteField`, включая перезаписи
  нормализации и отказа. Существующие ассерты (`0`, `2`, `3`) от этого не зависят. Интегратору,
  который читал его как «число reissue видимости», нужно новое определение — KDoc уже говорит
  «view-only rewrites of the field».
- **Q-J (оценки).** m-6 — minor по калибру MIN-1/m-5; при строгом чтении «неверное поведение на
  достижимом пути» — major, и тогда вердикт FAIL. m-7 — minor: доказательство есть в других файлах.
- Переносятся из круга 2 без изменений: Q-1, Q-2, Q-3 (адаптер), Q-7, Q-8 (политика ALL),
  Q-9 (`select()` во время сессии), Q-11 (`replaceRanges`).

## 10. Итог

Дельта закрывает m-1, m-3, m-4 полностью, m-5 — для прямых команд и осознанным отказом для
composition; Q-4…Q-6 закрыты. Решение оставить m-2 как остаток соответствует ADR §3/§4 при
условиях §3. Регрессии безопасности данных не найдено: отображение кадра в координаты
опубликованного текста переводит команду IME в ту же правку источника, что и путь с наблюдателем
между командами, и не обходит ни одну проверку поколения, цепочки или скрытых байтов. Найдены два
minor: m-6 (потеря выделения в нормализованном кадре — вернуть перенос выделения, снятый вместе с
кодом M39) и m-7 (контракт ссылается на красный профильный лог). Оба дёшевы; m-6 стоит закрыть до
начала T-387, пока адаптер не начал опираться на цепочку кадра.
