# T-386: Чистая VisibleProjection и projected-edit compiler

- **ID:** T-386
- **Статус:** `in-progress` (реализация и проверки выполнены; ожидает R-REVIEW-IND)
- **Milestone:** M87 (S-066, этап 3)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §5/§8/§11,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `нативно/Kotlin`; существующий Rust parser остаётся
  derived-structure engine. Новых зависимостей нет.
- **Круги:** 1; primary — модель основной сессии (GLM-5.4).

## Цель и текущая база

Реализовать production pure model без Compose/UI: source/visible runs, narrowing +
fold ranges + visible window, identity/editCount/projectionVersion, canonical absolute
selection и projected-diff→`RangeEdit`. Спайк под `app/src/androidTest` — только
behavioral oracle, не класс для копирования целиком.

Примитивы, на которые опирается задача:

- `core/editor/.../EditorBuffer.kt`: `RangeEdit(start,end,replacement)` и
  `replaceRanges(edits)` — единственный write-path скомпилированных правок, работает в
  абсолютных LF-offsets (`editableText`).
- `core/editor/.../EditWindowController.kt`: `WindowDocument`, `visibleRange`,
  `toLocalOffset/toAbsoluteOffset` — второй window model не создаётся: окно задаётся
  диапазоном источника, а без скрытых байтов отображение проекции совпадает с
  отображением контроллера (закреплено тестом).

## Файлы

Новые (production, `core/editor/src/main/java/com/example/andromacs/core/editor/`):

- `VisibleProjection.kt` — отображение source↔visible, affinity, канонический selection.
- `VisibleProjectionEditCompiler.kt` — compiler projected-diff→`RangeEdit`, план правки,
  эффекты, политика reveal, LF-модель `replaceRanges`.
- `ProjectedEditSession.kt` — машина состояний «поле ↔ источник» (токены, цепочки
  same-frame, composition, отложенная видимость). Вынесен из compiler-файла при
  самопроверке diff (R-REVIEW): файл в 1200 строк смешивал две ответственности;
  поведения это не меняло.

Новые (тесты, `core/editor/src/test/java/com/example/andromacs/core/editor/`):

- `VisibleProjectionTest.kt` — AC-1, свойство отображения.
- `VisibleProjectionEditCompilerTest.kt` — AC-2…AC-5, property-тесты против
  настоящего `EditorBuffer`.

Расширение контракта (найдено зондом LF-модели до реализации, см. «Находки»):

- `EditorBuffer.kt` (+ `EditorBufferReplaceRangesTest.kt`) — два дефекта
  `replaceRanges` на границе документа. Правка обязательна: проекция предсказывает
  текст источника после правки, а он зависел от внутреннего представления буфера.

Фикстуры не добавлялись: используется существующий `test-fixtures/org/large-400k.org`.

## Acceptance criteria

- **AC-1 mapping.** Round-trip start/end каждого run, joints, EOF, empty/all-hidden,
  reversed selection, START/END affinity; BOM/CRLF/final newline не нормализуются.
- **AC-2 edits.** Insert использует explicit joint affinity; non-empty diff принадлежит
  одному containing run и сохраняет source/visible diff length. Cross-run/joint/
  clamped-caret ambiguity возвращает `RevealReject` до `RangeEdit`/source mutation.
- **AC-3 versions.** identity/editCount/projectionVersion и same-frame base chains;
  stale/external candidate отклоняется до mutation. View-only reissue не создаёт
  source/dirty/undo операцию.
- **AC-4 composition model.** Ordinary direct prefix отдельно от atomic composing suffix;
  observer-timing варианты дают одинаковые edits; empty cancel=0, committed prefix
  переживает cancel; deferred visibility применяется один раз.
- **AC-5 mutation order.** nextSource/ranges/token/projection и candidate consistency
  проверяются до публикации нового состояния; exceptions не оставляют partial edit.
- **AC-6 tests.** Профильные JVM tests и `:core:editor:test` зелёные; mutation controls
  доказывают hidden-delete/stale/selection guards. UI/production Editor не подключён.

## Реализация

Три чистых компонента, без Compose/Android/IO; источник текста остаётся только в
`EditorBuffer` — сессия его не копирует и читает за один вызов видимый текст и
диапазон правки (закреплено счётчиком чтения: O(window), не O(document)).

- **`VisibleProjection`** — неизменяемое значение в канонической форме (проверяется в
  конструкторе): runs отсортированы, разделены ≥1 скрытым байтом, непустые, кроме
  единственного пустого run пустого/полностью скрытого документа (единственная позиция
  курсора). Форма даёт взаимно однозначное отображение: каждая видимая позиция
  принадлежит ровно одному run на каждый affinity. Поиск — двоичный (тысячи folds).
  Region хранит направление: первый endpoint → START, последний → END, поэтому регион
  никогда не вырастает на скрытые байты; канонический текст региона — весь source-диапазон,
  включая скрытый (copy).
- **`VisibleProjectionEditCompiler`** — чистый, без состояния. Diff (общий префикс/суффикс)
  → не более один `RangeEdit`. Все стражи до чего-либо, что может быть применено:
  clamped caret; selection поверх скрытых байтов; diff вне одного run; caret на joint
  (Backspace/Delete); заменённый selection, начинающийся/заканчивающийся на joint.
  Непустая правка считает оба source-offset арифметикой содержащего run — никогда через
  affinity (иначе Backspace с END-affinity на старте следующего run удалял бы скрытое).
  План (`ProjectedEditPlan`) проверяет цепочку: тот же буфер, следующее поколение, длина
  источника = старая + длина правки, объём скрытых байтов неизменен — непротиворечивый
  план нельзя даже построить. Проекция после правки сверяется с источником, который
  правка породит (`EditedSource` — представление без копирования).
- **`ProjectedEditSession`** — состояние — неизменяемый объект, заменяется целиком после
  полного перехода; эффекты (`ApplySourceEdit`, `RewriteField`, `MoveSelection`) только
  возвращаются владельцу. Протокол повторяет public `TextFieldState`: `requestLive` из
  `InputTransformation` (цепочка по значению предыдущей live-команды, не по токену из
  composition), `observe` из наблюдателя с реальным источником, `select`/
  `requestVisibility`/`reveal`/`cancelComposition`/`rebase` для всего остального.
  Composition — tentative: обычный direct prefix компилируется отдельно, вся сессия — ≤1
  правка; отложенная видимость применяется один раз на terminal-переходе.

## Доказательства AC

| AC | Где и как проверено |
|---|---|
| AC-1 | `VisibleProjectionTest`: round-trip границ каждого run, joint (две source-позиции, одна видимая), скрытые/вне диапазона → `null`, EOF; пустой и полностью скрытый документ — один пустой run; нормализация ranges; регион держит направление и не растёт на скрытое; BOM/CRLF/без финального `\n` — байт-в-байт через настоящий `replaceRanges` (`BOM CRLF and a missing final newline…`); без скрытых байтов отображение = `EditWindowController` (`without hidden bytes the mapping…`); property: 3000 случайных источников/видимостей. |
| AC-2 | `VisibleProjectionEditCompilerTest`: replace/Backspace/Delete через joint и на joint, replacement начинающийся/заканчивающийся на joint, cut, SetText, delete-in-code-points → `REVEAL_REJECT`, source неизменен, всё раскрыто; insert на joint START/END; каждый страж имеет имя причины (`each guard names its reason`); exhaustive property (весь алфавит {a,b,LF} до длины 4 × каждый скрытый диапазон × каждая замена внутри run) и random property (6000 предложений с BOM/CRLF/Unicode): ≤1 правка, буфер = оракул, скрытые байты те же, байты документа сохраняют BOM/стиль. |
| AC-3 | Внешний кандидат всегда stale (даже с текущим токеном); команда предыдущего поколения отклоняется до mutation (очередь + reissue, очередь + текст команды в поле); view-only fold/unfold/reveal не дают правки и не двигают editCount; `rebase` подхватывает внешнюю правку и сбрасывает очередь. |
| AC-4 | Composition откладывает source и видимость до commit; cancel восстанавливает base и применяет отложенную видимость без правки; late candidate после cancel — stale; no-net finish = смена поколения без правки; same-frame commit — одна правка + отложенная видимость; direct prefix + commit = две логические правки; direct prefix переживает cancel; empty commit = cancel без правки; **observer timing не влияет на правки** (`observer timing does not change the edits`). |
| AC-5 | `an exception leaves the state exactly as it was` (недопустимые диапазоны/selection/rebase → исключение, состояние побайтно прежнее, сессия продолжает работать); `a plan cannot be built inconsistently`; source другой длины/с другим текстом → fail-closed восстановление без правки; `a keystroke reads the window and the edit - never the whole document`. |
| AC-6 | `:core:editor:test` 591/591, профильный запуск зелёный; мутационный контроль ниже. Editor UI не подключён (нет ссылок из `app/`). |

Property «`replaceRanges` — это LF-модель компилятора» (20 000 случайных документов
с BOM/CRLF, по две последовательные правки) — доказательство того, что предсказание
сессии совпадает с реальным буфером, в том числе на границе документа.

## Мутационный контроль

`build/mutation-t386/mutate.py` (22 мутанта, восстановление в `finally`, сверка sha256
до/после; логи `build/mutation-t386/*.log`, сводка `summary.log`). Каждый мутант ломает
один страж production-кода; профильные классы обязаны краснеть.

- **Убито 20/22** — hidden-delete (diff вне run, affinity для непустой правки, регион
  растёт на скрытое), joint (caret/selection), clamped caret, stale (токен первого
  команды батча, токен перед composition, внешний кандидат), composition (начало
  сессии = одна правка), remap runs, флаг clamp, явный selection, направление reversed
  региона (anchor и caret), виртуальный EOF, рассинхронизация источника.
- **Ожиданно выживает 2 — defense in depth, честно:**
  - `M09-terminal-token` — токен в конце composing-сессии: через публичный API ветка
    недостижима (смена поколения во время открытой сессии всегда её закрывает);
    инвариант закреплён тестом `the generation does not move while a composing session is open`.
  - `M15-candidate-consistency-check` — сверка проекции с текстом кандидата: при
    корректном remap ничего не отличается; мутант `M22 = M15 + M14` (снятая сверка +
    ошибка remap) убит — сверка избыточна со свойствами, а не заменяет их.

Два неожиданных выживших первого прогона разобраны: M20 (caret-сторона reversed региона)
— закрыт тестом на канонический регион, восстановленный из history (`a canonical region
restored across a fold joint is clamped to its point`); M09 — обоснован выше.

## Отклонения от oracle спайка

Спайк — поведенческий oracle; отличия перечислены явно, каждое обосновано.

1. **Сессия не владеет текстом источника.** В спайке `source` — вторая копия всего
   текста в контроллере. Здесь источник только в `EditorBuffer` (ADR-0027 §1), сессия
   получает его параметром и читает O(window).
2. **Нет пустого run между непустыми.** Спайк оставлял пустой run на месте удалённого
   целиком run; тогда на одной видимой позиции оказываются три source-позиции при двух
   affinity и отображение перестаёт быть взаимно однозначным (поймано property-тестом
   до первого прогона property). Пустой run — только единственный run пустой проекции.
   Последующая вставка после удаления всего run идёт к началу/концу соседнего run по
   affinity — скрытые байты не затрагиваются так же.
3. **Кламп caret — по point (`end`), не по anchor.** В спайке — по `start`; угол не
   покрыт тестами oracle. Канон проекта (T-371): point = `end`.
4. **Явный selection снимает clamp.** В спайке флаг снимали только `selectVisible` и
   no-op candidate; здесь также принятая правка и изменение selection, наблюдённое без
   transformation (тап). Иначе после тапа первый символ терялся на reveal.
5. **Stale восстанавливает поле сразу.** Спайк делал это на следующем sync и считал
   второй stale; здесь — в том же вызове, один отказ. Наблюдаемый результат (текст поля,
   source, правки) тот же; адаптеру не нужно помнить о повторном sync.
6. **`ProjectionRevealPolicy`.** Спайк раскрывал всё; для оконного редактора нужна
   политика, сохраняющая лимит байт ADR-0020. Если политика оставила бы selection
   скрытым — переопределяется полным раскрытием, иначе повтор был бы невозможен.
7. **Нормализация и виртуальный EOF.** Замена с `\r` нормализуется как в `replaceRanges`,
   поле перезаписывается эффектом; вставка в виртуальном конце сохраняет финальный
   перенос. В спайке не моделировалось (там источник — обычная строка).
8. **Рассинхронизация источника — fail-closed.** Нового в oracle нет: если буфер
   изменился без уведомления сессии, она пересобирает проекцию из источника и ничего
   не применяет, вместо того чтобы компилировать по чужому тексту.
9. **`select` запрещён при открытой composing-сессии** (текст tentative, source-координат
   нет) — сначала finish/cancel, как для остальных команд ADR-0027 §4.
10. **Terminal-stale восстанавливает поле**, а не принимает observed (в спайке —
    принимает). Ветка недостижима (M09); выбран симметричный правилу «stale ⇒ поле
    возвращено на проекцию» вариант.

## Находки

1. **Дефекты `EditorBuffer.replaceRanges` на границе документа** (предсуществующие,
   найдены зондом до реализации; исправлены отдельным коммитом, байты неизменны):
   - пустой документ глотал хвостовой `\n` замены — Enter на новом (0-байтном) файле
     через `C-j`/MC ничего не делал (оконный путь поля не затронут);
   - после правки до конца документа буфер оставлял фантомную пустую строку без
     окончания: байты те же, но `endsWithNewline=false` при байтах, заканчивающихся на
     `\n`, и следующая вставка в конце вела себя иначе, чем после загрузки того же
     файла с диска.
   Затрагивает MC, occur-edit apply и M-x правки в этих углах; JVM-тесты `:app` зелёные
   (`check.sh`).
2. **Виртуальный конец документа — два пути записи расходятся** ([OQ-S066-1]:
   `replaceRanges` сохраняет финальный перенос — `a\nX\n`; прежний оконный путь поля
     даёт `a\nX`). Дефолт — семантика `replaceRanges` (решение — T-387/dogfood).

[OQ-S066-1]: ../OPEN-QUESTIONS.md

## Вход для T-387

- Адаптер применяет эффекты по порядку: `ApplySourceEdit` → `buffer.replaceRanges`,
  `RewriteField`/`MoveSelection` → `state.edit`. Один эффект-правка = один undo-шаг.
- `source` — `buffer.editableText()` (или lazy `CharSequence` над строками буфера);
  сессия читает видимый текст и диапазон правки, не весь документ.
- После каждой правки вне поля (Emacs-команда, undo/redo, M-x, reload) — `rebase` с
  `editCount` буфера; без этого сессия восстановится сама, но команду поля потеряет.
- `ProjectionRevealPolicy` для оконного режима обязан сохранять лимит байт; selection
  после reveal обязан быть видимым.
- Copy — `projection.canonicalText(source, absoluteSelection)` (включая скрытые байты,
  ADR-0027 §5); обычный kill/cut через compiler даёт reveal+reject.
- До `select`, fold/narrow/sparse — finish/cancel composition (ADR-0027 §4).
- Тап на joint: адаптер передаёт affinity (`START`/`END`) по позиции касания.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:editor:test
./gradlew :core:editor:test --tests 'com.example.andromacs.core.editor.VisibleProjection*'
./scripts/check.sh
```

Результаты и артефакты — в «Истории изменений» и ниже.

## Запреты

Соблюдены: нет Compose/Android dependencies в core, нового save-path, parser rewrite,
Outline/B/C, production feature-toggle; Android test harness в app main не копировался.

## Dogfood

Не применимо до интеграции T-387; APK не деплоится на pure-этапе.

## Точка возобновления

Круг 1 завершён: код и тесты закоммичены (`13eb4b82`, `ea3ccd38`), все проверки зелёные.
Ожидает независимого ревью (R-REVIEW-IND) — отчёт
`docs/reviews/T-386-visible-projection-core-review.md`; пакет ревьюера —
`build/review-t386/`. После вердикта: закрыть blocker/major и находку самопроверки
(`cancelComposition` до первого observe должен сначала закрепить сессию, как в oracle),
повторить мутационный контроль и `check.sh`, перевести статус в `done`.

Production Editor не подключён. Следующая задача T-387 использует эти примитивы и не
реализует собственный compiler в UI.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-12 | Круг 1 (primary, модель основной сессии GLM-5.4): реализация AC-1…AC-6; контракт расширен — исправлены два дефекта `EditorBuffer.replaceRanges` на границе документа, найденные зондом LF-модели; сессия вынесена в `ProjectedEditSession.kt`; mutation control 20/22 (2 defense in depth); OQ-S066-1 |
