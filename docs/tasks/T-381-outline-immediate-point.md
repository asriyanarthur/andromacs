# T-381: Outline — point на tap-up без ожидания двойного тапа

> **ОТМЕНЕНО 2026-12-11.** Владелец выбрал полный отказ от Outline в
> [P-012](../proposals/P-012-unified-file-buffer.md). Ниже — исходный контракт
> только для истории; реализовывать его не нужно.

- **ID:** T-381
- **Статус:** `cancelled`
- **Milestone:** отменено вместе с P-011; реализация не начиналась
- **Связь со спецификацией:** [P-011](../proposals/P-011-outline-immediate-point.md)
  (`cancelled`), [P-012](../proposals/P-012-unified-file-buffer.md) (editor-only).
- **Обоснование выбора движка:** не применимо — задача отменена до реализации.
- **Старт:** запрещён; исходные требования и команды ниже не действуют.

## Контекст

Обычный `OutlineRow` сейчас (`OutlineScreen.kt:2411–2458`, код сборки `892fbca`
и текущий HEAD) захватывает позицию down в Initial-pass, а point устанавливает
через `combinedClickable`:

```kotlin
.pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(
            requireUnconsumed = false,
            pass = PointerEventPass.Initial,
        )
        tapPos = down.position
    }
}
.combinedClickable(
    onClick = {
        if (onPendingTap != null) onPendingTap.invoke(entry)
        else {
            val displayOffset = tapColumn(
                tapPos, shellOrigin, textBounds, textLayout, display.length,
            )
            val sliceOffset = if (hasEllipsis && displayOffset > ellipsisOffset) {
                displayOffset - 1
            } else displayOffset
            onTapPoint(sliceOffset.coerceIn(0, sliceLength))
        }
    },
    onDoubleClick = { if (onPendingTap == null) onOpenMenu() },
    onLongClick = { /* прежний narrowing */ },
)
```

Наличие `onDoubleClick` откладывает первый `onClick` на
`ViewConfiguration.doubleTapTimeoutMillis` (обычно ~300 мс). Новые события
`ui.agenda.row.open`, `outline.load/parse/flatten` к этой паузе отношения не
имеют. Требуется устранить именно ожидание внутри уже открытого outline.

## Цель и инварианты

Первый обычный короткий тап обновляет point на tap-up и показывает его в
ближайшем кадре, не дожидаясь окна двойного тапа. Второй тап внутри системного
окна по-прежнему открывает меню tapped-строки.

Не меняются: точный `tapColumn`/ellipsis mapping, `ListBuffer`, hoisted
`point/mark/menuRowLine`, long-press→narrowing, folding/Tab, поиск/isearch,
C-v/M-v, pending-row команды, внешний вид и все callbacks. Другие экраны не
трогаем.

## Описание работы (контракт)

### 1. Сначала спека и красный страж

1. В S-061 добавить **NFR-3**: обычный одиночный tap-up устанавливает point без
   ожидания double-tap timeout; long-press/drag не добавляют tap→point.
   Существующий clamp point/снятие mark после пересборки буфера (§8) сохраняется.
2. Добавить **TC-7**: real-touch управляемый тест до timeout + стражи double,
   long/drag/pending/accessibility. Обновить шапку спеки ссылкой на P-011/T-381;
   исторические T-352/T-378 не переписывать.
3. В `OutlineScreenRobolectricTest` написать latency-страж и прогнать его на
   старом main-коде. Он обязан упасть именно потому, что после tap-up и одного
   кадра point остаётся прежним до double-tap timeout. Красный результат и
   причина фиксируются в истории задачи; только затем менять main-код.

Для timing-теста использовать `performTouchInput` (`down`/`up` или `click`) и
`mainClock.autoAdvance=false`. Semantics `performClick` не доказывает устранение
gesture-timeout. После up шагать только кадр (`advanceTimeByFrame`), не
`advanceTimeBy(300)`/`waitUntil(5_000)`, иначе тест снова пропустит старую паузу.

### 2. Обычный режим: немедленный `onClick`

В `OutlineRow` сохранить существующий Initial-pass захват и дополнительно
запоминать `down.uptimeMillis`. Вынести текущий блок
`tapColumn → обратный ellipsis-сдвиг → coerceIn → onTapPoint` в локальную функцию
без изменения арифметики.

Для `onPendingTap == null`:

- `combinedClickable` получает `onDoubleClick=null`, поэтому штатный `onClick`
  выполняется на tap-up без задержки.
- Каждый такой `onClick` сначала немедленно устанавливает point; затем по
  timestamps текущего и предыдущего успешного тапа определяет double-click.
- Границы — `LocalViewConfiguration.doubleTapMinTimeMillis` и
  `doubleTapTimeoutMillis`; не хардкодить 300 и не использовать wall-clock для
  классификации.
- Double-click открывает `onOpenMenu()` той же строки и сбрасывает накопленную
  пару. Тапы вне окна остаются независимыми single-click.
- Новый down после scroll/long-press/отменённого жеста разрывает предыдущую
  последовательность: double-click строится только из двух подряд успешных
  тапов. Не добавлять побочных изменений point/mark на down.
- Semantics/accessibility activate без нового pointer timestamp выполняет
  одиночное действие, но не классифицируется как double по stale timestamp.
- При смене pending-режима не переиспользовать старую tap-последовательность.

Индикация нажатия, `semantics { selected = ... }`, теги `outline-row-*`,
`outline-body-*`, DropdownMenu и long-click остаются штатными.

### 3. Pending-row режим не ускорять

Для `onPendingTap != null` сохранить прежнюю семантику `combinedClickable` с
непустым `onDoubleClick`: одиночный тап вызывает только `onPendingTap(entry)`,
point не устанавливается; двойной тап не выполняет ожидающую команду дважды;
long-press остаётся narrowing. Не делать общий modifier для повестки/occur/search.

### 4. Тесты точного point и отменённых жестов

В Robolectric-классе добавить/обновить компактный набор:

- `singleTap_realTouch_movesPointBeforeDoubleTapTimeout`: point стартует на
  первой строке; тап по второй строке; после tap-up и одного кадра вторая строка
  `Selected`, меню закрыто, старый point снят.
- В том же или отдельном страже проверить **односимвольный background-span**
  point в `SemanticsProperties.Text` на ожидаемой позиции (минимум — offset 0
  второй строки при тапе в левую область текста). Одного `Selected` недостаточно
  для проверки символьного point.
- `doubleTap_realTouch_movesPointAndOpensMenu`: оба tap-up обновляют point,
  второй в окне открывает меню этой строки; третий тап не создаёт ложный double.
- `singleTaps_outsideDoubleTapTimeout_doNotOpenMenu`.
- `longPress_doesNotAddTapPoint_andKeepsNarrowing`: прежний narrowing callback
  работает, нового tap→point до штатной пересборки буфера нет. Если narrowing
  меняет buffer, последующий clamp point/снятие mark проверяются по S-061 §8,
  а не ошибочно запрещаются.
- `verticalDrag_doesNotMovePointOrClearMark`: скролл работает, point/mark
  сохраняются; следующий тап не наследует stale double-пару.
- `horizontalDrag_truncateLines_doesNotMovePoint`: существующий per-row scroll
  не ломается.
- `pendingTap_keepsCommandOnlySemantics_andDoubleDoesNotRunTwice`.
- `accessibilityActivate_withoutFreshPointerTimestamp_staysSingle`.
- Существующие `singleTap_movesPoint…RetOpensIt`, reload, hardware Tab, folding,
  mark/copy и ellipsis-тесты сохранить; комментарии об обязательном ожидании
  timeout убрать. Обязательные паузы в Maestro не добавлять — tap→ENTER теперь
  должен работать без них.

Цвет point-спана получать из актуальной темы или однозначно выделять единственный
background-span в тестовой строке без find/region. Не ослаблять assert до
«какой-либо span существует».

### 5. Проверка отсутствия лишней работы

По коду и существующим событиям подтвердить, что тап вызывает только
`setPointAt` и рекомпозицию затронутых строк: новых `viewModel.load`,
`OutlineTree.flatten`, parser/Emacs/repository вызовов и постоянного AppLog на
каждый тап нет. Не оптимизировать соседний render «заодно».

## Acceptance criteria

- **AC-1 (latency).** Real-touch Robolectric-страж зелёный до истечения
  `doubleTapTimeoutMillis`; на старом main-коде он красный. Первый tap-up ставит
  point, меню остаётся закрытым.
- **AC-2 (точность).** Правильная строка получает `Selected` и односимвольный
  point-span в ожидаемой позиции; прежняя point-подсветка исчезает, mark
  снимается тапом. Ellipsis/slice mapping не изменён.
- **AC-3 (жесты).** Double/single вне окна/long-press/vertical и horizontal
  drag/accessibility ведут себя по P-011 §5. Scroll не двигает point и не снимает
  mark; long-press не добавляет tap→point, а существующий narrowing и последующий
  buffer clamp/mark reset сохраняются.
- **AC-4 (pending/команды).** Pending tap выполняет только прежнюю команду один
  раз; tap→RET без обязательной паузы открывает меню tapped-строки; Tab/folding/
  narrowing/поиск не сломаны.
- **AC-5 (регресс).** Все проверки ниже зелёные; затронутые Maestro-флоу пройдены
  с `00`; visual sanity light/dark прочитан. Новых зависимостей, parse/flatten и
  debug-логов на тап нет.
- **AC-6 (деплой).** После зелёного коммита debug-APK скопирован владельцу,
  sha256 совпадает, запись внесена в deployments.md; Dogfood-чек-лист выдан.
  Подтверждение и закрытие — в T-382 после независимого ревью.

## Definition of done

- AC-1…AC-6 выполнены; красный→зелёный результат latency-стража записан.
- Обновлены: S-061, STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строки),
  HANDOFF.md. Деплой — по R-DEPLOY.
- T-381 не переводить в `done` до отчёта T-382: пакет проходит независимое
  ревью R-REVIEW-IND, blocker/major закрыты, владелец подтвердил dogfood.
- В истории: круги и модель каждого круга; при N>1 — причина по R-MODEL.
- Коммиты Conventional Commits; сборка для деплоя — на чистом HEAD.

## Dogfood-чек-лист

1. Одиночный тап по разным строкам/`home.org` → point появляется сразу, без
   прежней паузы; меню не открывается. (AC-1/2)
2. Тап по другой строке и сразу аппаратный `RET` → меню именно этой строки.
   (AC-2/4)
3. Двойной тап → меню; два медленных тапа → только перемещение point. (AC-3)
4. Долгий тап → прежнее narrowing; вертикальный скролл → point не прыгает.
   (AC-3)
5. `C-SPC` → скролл сохраняет регион, одиночный тап сразу снимает его. (AC-2/3)
6. Truncate-lines + горизонтальный свайп и pending `org-id-get-create` →
   прежнее поведение, без лишнего point/повторной команды. (AC-3/4)

## Необходимые тесты и команды

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest \
  --tests 'com.example.andromacs.feature.outline.OutlineScreenRobolectricTest'
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest
./scripts/check.sh
.maestro/run.sh --only 00,35,39,39a,98,fold_persist,30c,50,108
```

- Эмулятор поднять через `scripts/avd.sh start`; для прогонов ровно один
  эмулятор либо явный `ANDROID_SERIAL`.
- `OutlineScreenTest` прогнать до коммита по R-INSTR, даже если новые
  instrumented-стражи будут добавлены отдельно в T-382.
- `scripts/visual-sanity.sh`: light/dark, обычный outline + свёрнутая строка;
  визуально point не обрезан, theme/отступы не изменились.
- Мутационный контроль: вернуть старую отложенную double-click ветку (или
  эквивалентный `delay(doubleTapTimeoutMillis)` перед `onTapPoint`) → новый
  latency-тест падает; вернуть фикс → зелёный. Мутант обязан компилироваться.
- Не запускать `:app:assembleRelease`; полный connected/полный Maestro — только
  по отдельной команде владельца «регресс».

## Риски

- **Ручной double-click отличается от Compose по краям серии/отмены.** Митигация:
  event timestamps, min/max окна, сброс после не-tap жеста и отдельные тесты
  серии/accessibility.
- **Semantics `performClick` обходит gesture-timeout и даёт ложный зелёный.**
  Митигация: обязательный real-touch + autoAdvance=false + red на старом коде.
- **Conditional `onDoubleClick` теряет pending-поведение.** Митигация: pending
  остаётся на прежнем пути, отдельный тест двойного pending tap.
- **Строка пересоздаётся после folding/reload.** Митигация: не переносить hoisted
  point/menu; прогнать существующие reload/folding/ellipsis стражи.

## Зависимости

- От: принятие P-011, S-061, существующий T-352 buffer-list контракт.
- На: T-382 (real-render гейт, независимое ревью, подтверждение владельца).

## Оценка сложности

M — один основной файл, но высокий риск незаметных gesture-регрессий и
обязательный red→green/точечный E2E контур.

## Затронутые файлы

Разрешены:

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`
- `docs/specs/S-061-buffer-lists.md`
- `docs/tasks/T-381-outline-immediate-point.md`
- стандартные живые docs/CHANGELOG/deployments для закрытия итерации.

Без нового дефекта, подтверждённого тестом, не менять:
`BufferRowVisuals.kt`, `OutlineViewModel.kt`, `OutlineDocumentRepository.kt`,
`OutlineFaceText.kt`, другие feature-экраны, `.maestro/*`, Rust/Emacs и ресурсы.

## Запреты

- Не ставить point на down; не удалять double/long-click; не менять pending
  команду на point; не добавлять настройку таймаута.
- Не переписывать общий gesture/render слой и не распространять diff на другие
  списки без нового proposal.
- Не использовать `Thread.sleep` для доказательства latency и не маскировать
  старую паузу `waitUntil`/300-ms advance.
- Не добавлять постоянный `AppLog`/`Log.i` на каждый тап; временный debug снять
  до коммита.
- Не менять открытие outline/parse/flatten, навигацию, release-сборку и фикстуры.

## Точка возобновления

- **2026-12-11 — отменено:** P-012 выбран в направлении editor-only с полным
  удалением Outline. Кода, изменений S-061, тестов, ревью и деплоя не было.
  Возобновление возможно только по новому явному решению владельца, если Outline
  будет сохранён; автоматически не возобновлять.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по запросу владельца «сделай пропозал и распиши задачи чтобы ускорить тап». Root-cause подтверждён: `combinedClickable.onDoubleClick` задерживает `onTapPoint`; реализация не начата |
| 2026-12-11 | Отменено владельцем вместе с P-011 из-за полного отказа от Outline в P-012; работа и проверки не начинались |
