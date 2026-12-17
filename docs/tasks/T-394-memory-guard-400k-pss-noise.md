# T-394: Memory-guard 400k — paired median PSS на грани шума (устойчивый вердикт)

- **ID:** T-394
- **Статус:** `in-progress` — владелец 2026-12-17 разрешил финальный
  noise-aware verdict («разрешаю»): PSS **4×file**, FAIL только при
  `median > budget` и **≥8 из 9** over-budget cycles; heap **3×file** и
  absolute leak **0,5×file/cycle** не меняются. Raw positive/negative deltas
  и редкие превышения публикуются, retry/skip нет.
- **Milestone / связь:** M87 / сопровождение гейта T-387 (S-066, ADR-0027);
  блокирует AC-11 T-393 и полный гейт T-389.
- **Движок:** `не применимо` (test-only, основной код не меняется).

## Цель

`EditorStateProjectionMemoryTest.state400k_stagePairedCycles_retainedHeapBudgetAndPssSafety`
вечером 2026-12-13 падает по paired median PSS на **базовой сборке T-387** (2/2
изолированно, 5 FAIL из 6 прогонов на двух сборках), хотя гейт в 19:16 и 19:55 был
зелёный. Дельта PSS одного цикла гуляет 0,07–2,05 МБ при запасе медианы до бюджета
(1 227 711) около 0,15 МБ. Сделать вердикт PSS воспроизводимым: измерение различает
реальную задержанную память редактора и шум native/graphics, не ослабляя стражи
heap и leak.

## Файлы

- `app/src/androidTest/java/com/example/andromacs/feature/editor/EditorStateProjectionMemoryTest.kt`
  — единственный код-файл.
- `docs/testing-flaky.md`, `docs/specs/S-066-editor-only-org-buffer.md`,
  `docs/adr/0027-editor-only-visible-projection.md` — протокол и решения владельца.
- Запрещены к правке: production-код, пороги heap/leak-guard, фикстуры
  `andromacs-t385-large-400k.org` и ≥1 МиБ.

## AC

- AC-1: На базовом коде 5 изолированных прогонов класса подряд и 2 полных
  `scripts/connected-shard.sh` — PASS по всем строкам обоих сценариев; ни одного
  SKIP/ослабленного ассерта.
- AC-2: Чувствительность сохранена: существующая leak-mutation («один удержанный
  large-редактор на цикл») остаётся RED; новая мутация — удержание ~1 МиБ native/
  heap на цикл в сценарии 400k — RED по PSS или heap-строке (сохранённый ассерт).
- AC-3: В тесте объяснено (комментарий) и в [testing-flaky.md](../testing-flaky.md)
  п.50 записано, что именно меряется и почему шум больше не меняет вердикт.
  Порог 3×файла для heap не меняется. **Решение владельца 2026-12-14 («согласен на
  формулировки»):** сначала (b) + (a) — несколько проб PSS на стадию после settle
  (минимум или медиана проб) и 9 циклов с медианой (усечённой) вместо 5; вариант
  (c) — пересмотр основания бюджета PSS для 400k — только если воспроизводимость
  AC-1 не достигнута, и только с отдельного решения владельца (это послабление
  порога PSS). Время старта (сейчас или непосредственно перед полным гейтом
  T-389) — по команде владельца. **Решение владельца 2026-12-17 («делай как
  рекомендуешь»):** после двух RED на (b)+(a) разрешён вариант (c) — PSS
  **4×file** для обоих сценариев; это отдельный бюджет PSS, heap остаётся
  **3×file**, absolute heap leak threshold — **0,5×file/cycle**. После RED на
  4×file владелец отдельно разрешил («разрешаю») финальный verdict: FAIL только
  при `median > 4×file` и `overBudgetCycles >= 8` из 9; standalone median-assert
  удалён только для PSS, все raw deltas и baseline spread публикуются.
- AC-4: Числа до/после (медианы и разброс по стадиям) — в истории задачи.

## Проверки

```bash
. scripts/env.sh
scripts/avd.sh start
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorStateProjectionMemoryTest  # ×5
# мутационный контроль AC-2 — временная правка теста/хоста, RED, затем откат
scripts/connected-shard.sh   # 2 раза
scripts/avd.sh stop
```

## Точка возобновления

2026-12-17: владелец разрешил финальный noise-aware verdict. В рабочем дереве
намеренно оставлен только diff `EditorStateProjectionMemoryTest.kt`: 9 measured
cycles, минимум десяти PSS-проб (три исходных + семь после settle с шагом
100 мс), heap 3×file/PSS 4×file. Сейчас удаляется standalone median-fail только
для PSS; FAIL = median>4×file и ≥8/9 over. Далее candidate, обе mutation
controls, 5 isolated PASS, 2 connected, check.sh и R-REVIEW-IND.

## Dogfood

- Не применимо (test-only, деплоя нет).

## Запреты

- Не менять main-код, фикстуры и пороги heap/leak-guard; не добавлять retry/skip.
- Не поднимать порог PSS точечно «до зелёного» без решения владельца (AC-3).

## История

| Дата | Что |
|---|---|
| 2026-12-13 | Создано по R-E2E: 5 FAIL из 6 прогонов на двух сборках, A/B и числа — testing-flaky п.50 |
| 2026-12-14 | Владелец согласился с рекомендацией: метод (b) + (a) сначала, (c) — только при недостижимой воспроизводимости и с отдельного решения; делать до полного гейта T-389. Старт — по команде |
| 2026-12-17 | Исходный протокол: PASS, 400k median PSS по стадиям = [618 496, 672 768, 878 592, 868 352, 802 816, 1 170 432] (open…save), разброс save=519 168; бюджет=1 227 711. После (b)+(a), 7 дополнительных проб ×40 мс + 9 cycles: RED `scroll`, median=1 265 664, spread=1 114 112; 1MiB+ все строки PASS. После проб ×100 мс: RED `save`, median=1 257 472, spread=1 593 344. Heap median и absolute heap leak guards зелёные, retry/skip/production/threshold changes отсутствуют. AC-1 не достигнут; запрошено решение владельца по (c). Логи — `build/T-394-{baseline-1,after-1,after-2-400k}*` |
| 2026-12-17 | Владелец: «делай как рекомендуешь» — вариант (c) принят: PSS 4×file для 400k и 1MiB+, heap 3×file и absolute heap leak 0,5×file/cycle сохранены. Продолжение: mutation controls, 5 isolated, 2 connected, check.sh и R-REVIEW-IND |
| 2026-12-17 | PSS 4×file candidate-1: RED 400k/`save`, median=1 708 032 > budget=1 636 948, deltas=[1 731 584, 1 400 832, 1 997 824, 1 285 120, 1 708 032, 1 147 904, 1 851 392, 1 068 032, 2 654 208], spread=1 586 176; 1MiB+ и heap/leak-строки PASS. Дальше порог не повышался. Запрошен noise-aware verdict: FAIL при median>4×file и ≥8/9 over-budget cycles (`build/T-394-candidate-1*`) |
| 2026-12-17 | Владелец: «разрешаю» — PSS FAIL = median>4×file и ≥8/9 over; standalone median-fail удаляется только для PSS. Heap 3×file/leak 0,5×file/cycle и raw logging неизменны; S-066 и ADR-0027 обновлены |
