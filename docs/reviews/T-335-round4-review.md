# Ревью T-335 круг 4 (дельта) — фикс кадр-гонки layout/текст (краш с устройства)

- **Роль:** независимый ревьюер (R-REVIEW-IND), свежий контекст.
- **Дата:** 2026-12-08.
- **Объект:** незакоммиченный diff рабочего дерева к HEAD `5e6626d` (5 файлов, +139/−4): `EditorScreen.kt` (+39), `SharedKillRingFlowTest.kt` (+95), `CHANGELOG.md`, `docs/STATE.md`, `docs/tasks/T-335-yank-narrowed-crash.md`.
- **Вход:** только спека/контракт + `git diff`. История реализации не запрашивалась. Круги 1–3 уже закоммичены и прошли ревью.
- **Объём:** только дельта круга 4 — предикат `layoutCoversOffset`, три эффекта с ключом `layout` (truncate-lines / find-reveal / replace-reveal), два обработчика клавиш (C-n/C-p, C-l), один репро-тест.

## Метод

1. Diff снят `git diff`/`git diff --stat` (shell ограничен read-only; прогонов нет).
2. Окружающий код прочитан, не менялся: `EditorContent` (хранение `layout` = `mutableStateOf<TextLayoutResult?>`, `onTextLayout`, блок-курсор с guard `layoutInput.text.length == fieldText.length`, тап-обработчик S-024), `EditorRoute`/`EditorContent` (проводка `truncateLinesEnabled` → горизонтальный скролл + эффект).
3. Предикат сверен с исходником Compose **ui-text 1.10.2** (BOM `2026.01.01`, libs.versions.toml): `MultiParagraph.getHorizontalPosition`/`requireIndexInRangeInclusiveEnd`/`getLineForOffset`/`getLineTop`/`getLineBottom` (androidx-main, CommonMain — актуальная сигнатура inclusive-end). Самоисцеление сверено с `CoreTextField` (foundation, measure-policy: `onTextLayout` вызывается только при `prevResult != result`, т.е. при смене identity `TextLayoutResult` на новой раскладке текста).
4. Числа гейтов приняты как заявленные: unit 1272/0, репро 3/3, EditorScreenTest 89/89.

## 1. Фикс закрывает стек — ДА

`MultiParagraph.getHorizontalPosition` (ui-text 1.10.2) вызывает `requireIndexInRangeInclusiveEnd(offset)`:

```kotlin
fun getHorizontalPosition(offset: Int, usePrimaryDirection: Boolean): Float {
    requireIndexInRangeInclusiveEnd(offset)   // offset in 0..annotatedString.text.length
    ...
}
private fun requireIndexInRangeInclusiveEnd(offset: Int) {
    requirePrecondition(offset in 0..annotatedString.text.length) {
        "offset($offset) is out of bounds [0, ${annotatedString.length}]"
    }
}
```

- Сообщение **`offset(N) is out of bounds [0, M]`** — ровно подпись краша владельца (`offset(4051) is out of bounds [0, 4014]`, три падения в `getHorizontalPosition` эффекта S-048 FR-4). Inclusive-end: `offset == length` **допустим**.
- Предикат `layoutCoversOffset = offset <= textLayout.layoutInput.text.text.length` — точное отрицание условия `requireIndexInRangeInclusiveEnd`. `layoutInput.text` — `AnnotatedString`, `.text` — плоская строка, `.length` == `annotatedString.length`. Для identity-трансформации поля (faces S-030 / find/replace-overlay — «identity offsets», длина не меняется) `layoutInput.text.length == fieldValue.text.length` на согласованных кадрах, поэтому предикат сравнивает офсет НОВОГО текста с длиной СТАРОГО layout'а — ровно нужная проверка.
- Все три эффекта клампят/проверяют офсет **до** вызова: truncate-lines — `offset.coerceIn(0, fieldValue.text.length)` → guard; find/replace — `local < 0 || local > fieldValue.text.length` → guard → `getLineForOffset`/`getLineTop`. `getLineForOffset` в принципе не бросает (клампит сам), а вот `getHorizontalPosition`/`getLineTop`/`getLineBottom` бросают — и все они прикрыты.

**Вывод: корневой стек закрыт.** Предикат корректен против `MultiParagraph` inclusive-end.

## 2. Skip-frame самоисцеляет — ДА

- `layout` хранится как `mutableStateOf<TextLayoutResult?>` (`EditorScreen.kt:1203`); `onTextLayout` (`:2880`) пишет новый результат. В `CoreTextField` (measure-policy) `onTextLayout(result)` вызывается только при `prevResult != result` — т.е. новый объект `TextLayoutResult` при каждой реальной смене раскладки (в т.ч. смене текста). Значит ключ `layout` в `LaunchedEffect(…, layout, …)` меняет identity → эффект перезапускается с готовым проходом. Пропущенный кадр доводится следующим запуском. Подтверждено по исходнику, не по памяти.
- **truncate-lines** (`:2160`): ключи `(truncateLinesEnabled, fieldValue.selection, fieldValue.text, layout, hScrollState.maxValue)`. Пропуск по `!layoutCoversOffset` → `layout` обновится → перезапуск. Идемпотентность сохранена.
- **find-reveal** (`:1574`): ключи `(fieldValue.text, layout, pendingFindScroll, fieldValueStartOffset, scrollState.maxValue)`. `pendingFindScroll` **не теряется**: снимается только при пустом тексте (`:1589`) или при достижении цели (`abs(scrollState.value − targetPx) <= 1`, `:1599`); guard `layoutCoversOffset` стоит до снятия — пропуск оставляет pending висеть, перезапуск по ключу `layout` доводит. Вечной зависшей «за рамками» нет: цель в пределах `fieldValue.text.length`, на следующем проходе `layoutInput.text.length == fieldValue.text.length ≥ local` → guard проходит. (Единственный теоретический «вечный» кейс — `local < 0 || local > fieldValue.text.length` с неподвижными ключами — **досуществующий**, не введён кругом 4.)
- **replace-reveal** (`:1714`): ключи `(fieldValue.text, layout, pendingReplaceScroll, fieldValueStartOffset)`; guard стоит до `pendingReplaceScroll = null` (`:1732`). Пропуск → pending сохраняется → перезапуск по `layout`. Не подвиснет: layout обновляется всегда, когда поле на экране; если поле убрано из композиции — эффект отменён, pending не актуален.

## 3. Кламп в обработчиках — корректен на согласованных кадрах

`layoutProbe = probe.coerceIn(0, maxOf(0, layoutTextLen − 1))` — на согласованном кадре (`layoutTextLen == fieldValue.text.length`, identity-трансформация) тождественен прежнему `probe`:

- Ветка 1 (пустая строка-`\n` в начале): `probe = local`, `local ≤ text.length − 1` (guard `local < text.length`) → в `[0, layoutTextLen − 1]`, coerceIn — no-op.
- Ветка 2 (`\n` непустой строки): `probe = local − 1 ≥ 0` → no-op.
- Ветка 3 (else): `probe = local.coerceAtMost(text.length − 1) ≤ layoutTextLen − 1` → no-op.

Тождественность подтверждена по всем трём веткам. Кламп меняет поведение только на РАССОГЛАСОВАННОМ кадре (что и задумано): офсет прижимается к геометрии старого прохода, `getLineForOffset` возвращает валидную строку, следующий кадр согласован. `getLineForOffset` сам не бросает (в отличие от `getHorizontalPosition`), поэтому клампа достаточно для него.

## 4. Аудит остальных потребителей layout-офсетов

- **Тап-обработчик S-024** (`:2831–2838`): `offset = textLayout.getOffsetForPosition(up.position).coerceIn(0, current.length)` — офсет приходит **из layout'а** (обратное направление), затем `current.substring(lineStart, lineEnd)` с `lineStart/lineEnd` из layout-координат, но `current` — НОВЫЙ текст. При «layout длиннее текста» (текст ужался, тап на позицию за новым текстом) `substring` бросит `StringIndexOutOfBoundsException`. **Практически недостижимо** (тап — медленный человеческий жест, отделён от правки десятками кадров; layout успевает согласоваться) и **не введено кругом 4** — фиксирую как наблюдение, не дефект.
- **Блок-курсор** (`:2778–2779`): уже guard `textLayout.layoutInput.text.length == fieldText.length` (строгое равенство) — совместим, не тронут.
- **`cellAdvance`** (`:3130`) — только из guard'нутого блока-курсора.
- Прочие `getLineForOffset`/`getHorizontalPosition`/`getLineTop` — все перечислены в diff/grep и либо под guard `layoutCoversOffset`, либо под клампом (см. пп. 1–3). Незащищённого «офсет нового текста → старый layout» больше нет.

## 5. Тест-дискриминатор — настоящий

- `truncateLinesEnabled = true` реально доходит до эффекта: `EditorRoute(truncateLinesEnabled)` → `EditorContent(truncateLinesEnabled)` → guard `if (!truncateLinesEnabled) return` (`:2167`) + `Modifier.horizontalScroll(hScrollState)` (`:2752`). Эффект исполняется в тестовой конфигурации.
- Сценарий — сужение (focus 6000..6114) + большой файл (windowed-путь) + yank-цикл: каждый `C-y` растит `fieldValue.text`, офсет (после `M->` — конец сужения) выходит за старый layout → guard-путь реально проходится. ДО фикса это же место валилось `offset(4051) is out of bounds [0, 4014]` (заявлено и согласуется с механикой).
- Ассерт `afterText.contains("Row A") && afterText.contains("Row C")` проверяет, что вставка видима в срезе (правки кругов 1–3), а не сам guard; но дискриминатором является именно отсутствие краша (эффект кидает `IllegalArgumentException` в корутине → падение процесса) на pre-fix коде. Тест не зелёный «мимо» фикса.

## Дефекты

**0 blocker / 0 major / 1 minor.**

### N4-1 (minor) — C-l без guard `lineCount > 0` (асимметрия с C-n/C-p)

`EditorScreen.kt:2342` guard `C-l`:

```kotlin
if (textLayout == null || fieldValue.text.isEmpty() || scrollState.viewportSize <= 0) return false
```

не проверяет `textLayout.lineCount > 0`, тогда как соседний визуальный шаг C-n/C-p (`:2249`) этот guard имеет. При **stale-пустом layout** (`lineCount == 0`, проход ещё от пустого поля) и уже непустом `fieldValue.text`:
- `layoutProbe = probe.coerceIn(0, maxOf(0, 0 − 1)) = 0`;
- `getLineForOffset(0)` вернёт строку (не бросает);
- `getLineTop(line)` / `getLineBottom(line)` → `requireLineIndexInRange` → `lineIndex(0) is out of bounds [0, 0)` — **краш** (другая подпись, тот же класс кадр-гонки).

**Репродьюсер (код-уровневый):** пустое поле (layout `lineCount == 0`) → ввод первого символа в том же кадре (`fieldValue.text` непуст, `layout` ещё пустой) → `C-l`. Ожидаемо — `IllegalArgumentException: lineIndex(0) is out of bounds [0, 0)` в `getLineTop`; фактически (текущий код) — краш. Достижимость через сериализованные аппаратные клавиши узкая (окно одного кадра до следующего measure), поэтому minor, а не major; но фикс в том же классе дефектов, что и основной, и стоит закрыть дешёвым паритетом: добавить `textLayout.lineCount > 0` в guard `:2342` (симметрично `:2249`).

## Вердикт

**Фикс круга 4 корректен и закрывает стек с устройства.** Предикат `layoutCoversOffset` совпадает с `requireIndexInRangeInclusiveEnd` (inclusive-end, сверено по ui-text 1.10.2); три эффекта с ключом `layout` самоисцеляются (перезапуск подтверждён по measure-policy `CoreTextField`), `pendingFindScroll`/`pendingReplaceScroll` не теряются и не зависают; кламп обработчиков на согласованных кадрах тождественен прежнему probe; репро-тест — настоящий дискриминатор (эффект реально исполняется при truncate-lines ON). Рекомендуется закрыть N4-1 (minor) паритетом guard `lineCount > 0` в `C-l` — не блокирует, но закрывает остаточный краш того же класса.

## Выжимка

- **Стек закрыт:** ДА — `offset <= layoutInput.text.text.length` == отрицание `requireIndexInRangeInclusiveEnd` (ui-text 1.10.2, inclusive-end `[0, length]`); сообщение `offset(N) is out of bounds [0, M]` совпадает с логом владельца.
- **Самоисцеление эффектов:** ДА — `layout` в ключе `LaunchedEffect`, identity `TextLayoutResult` меняется на каждой раскладке (`CoreTextField` measure-policy), перезапуск доводит; `pendingFindScroll`/`pendingReplaceScroll` не теряются/не зависают.
- **Кламп обработчиков:** корректен — на согласованных кадрах no-op по всем трём веткам probe (пустая строка / `\n` непустой / else).
- **Аудит потребителей:** новых незащищённых мест нет; тап S-024 (`substring` от layout-координат) — досуществующее, практически недостижимо (наблюдение).
- **Тест-дискриминатор:** настоящий — truncate-lines ON доходит до эффекта, guard-путь проходится yank-циклом в сужении.
- **Новые дефекты:** 0 blocker / 0 major / **1 minor** (N4-1: `C-l` без `lineCount > 0` → остаточный `lineIndex(0) is out of bounds [0, 0)` на stale-пустом layout; паритет с `:2249`).
- **Вердикт:** фикс корректен, стек закрыт; закрыть N4-1 (minor) — не блокирует.
