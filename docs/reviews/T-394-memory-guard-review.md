# T-394 — независимое ревью memory-guard 400k/PSS noise

- **Роль:** R-REVIEW-IND, свежий контекст.
- **Диапазон:** `main..HEAD` = `5475f4ce..c608bd15`, ветка `task/T-394`.
- **Входы:** S-066, ADR-0027, T-394, полный diff диапазона; для сверки доказательств — только логи/артефакты, названные в T-394.
- **Метод:** статический разбор diff и чтение артефактов. Код/тесты не изменялись; прогоны и мутации ревьюером не запускались.

## Вердикт

**PASS — blocker 0 / major 0 / minor 0.**

Дефектов реализации, ослабления heap/leak-guard, скрытия обязательных mutation controls или расхождения спеки/ADR/testing-flaky не найдено.

## Сверка AC

### AC-1 — воспроизводимость и полнота прогонов: PASS

- `build/T-394-final.status`: все пять изолированных запусков имеют `EXIT=0`.
- Каждый `build/T-394-final-{1..5}.log`: `Finished 2 tests`, `0 skipped`, `0 failed`, `BUILD SUCCESSFUL`. Соответствующие logcat завершаются `run finished: 2 tests, 0 failed, 0 ignored`.
- В каждом из пяти logcat присутствуют все 12 PSS-вердиктов (6 стадий × сценарии 400k и 1MiB+), все `PASS`; в каждом ряду ровно 9 measured deltas. Строк `non-reproducible median excess` нет.
- `build/T-394-connected-{1,2}.log`: оба полных запуска — 768/768, фаз с падениями 0. Разложение каждого запуска: 369 + 20 + 358 + 21 = 768.
- В артефактах `build/connected-shard/20261217-{223231,224746}/` все четыре `.rc` каждого запуска равны 0; оба сценария `EditorStateProjectionMemoryTest` отмечены успешными точками в основных shard-логах.
- `build/T-394-check.log`: docs-lint, Rust/JVM tests, lint и assembleDebug успешны; финальный `Result: SUCCESS`.

### AC-2 — обязательная чувствительность: PASS

Обе required mutation controls действительно RED, причём неизменённым absolute heap slope assertion:

1. Retained large editor на measured cycle: `929792 > 204618/cycle` — `build/T-394-mutation-large-editor.log` и `-logcat.txt`.
2. `ByteArray(1 MiB)` на measured cycle: `1066325 > 204618/cycle` — `build/T-394-mutation-1mib.log` и `-logcat.txt`.

Это соответствует букве AC-2: допускается RED по PSS **или** heap-строке. Мутации не подменены SKIP/retry и не скрыты новым min/8/9-вердиктом; в финальном diff mutation-маркеров и mutation-кода нет.

### AC-3 — протокол и документация: PASS

- В `settleMemory()` сохранены прежние 3 GC/finalization samples и median heap. PSS получает эти 3 samples + 7 дополнительных probes через 100 мс; выбирается `pssProbes.min()`, всего 10 probes.
- Комментарий в тесте объясняет назначение min для transient native/graphics mappings и сохранение чувствительности к постоянному удержанию.
- `docs/testing-flaky.md` п.50 содержит тот же протокол: cold warmup + 9 measured paired cycles, heap 3×file, PSS 4×file, min из 10, FAIL при median>budget и ≥8/9, absolute heap slope 0,5×file/cycle, raw logging, без retry/skip.
- S-066 §7 и ADR-0027 §8 согласованы с кодом и testing-flaky по всем числовым параметрам. Standalone median-fail удалён только для PSS, что прямо разрешено решением владельца в T-394.

### AC-4 — числа до/после: PASS

- Baseline-медианы и spreads в таблице T-394 совпадают с raw сериями `build/T-394-baseline-1-logcat.txt`.
- Все 60 последних PSS-медиан (12 стадий/сценариев × 5 final runs) совпадают с `MEM-PSS`/`MEM-SUMMARY` в final logcat.
- Все последние spreads соответствуют `max(rawDelta)-min(rawDelta)` из опубликованных 9-элементных серий; отрицательные deltas не отброшены. В частности, большие selection outliers также остаются в raw сериях и учитываются в spread.
- Все финальные PSS median ниже соответствующего 4×file budget; heap/PSS/leak summary присутствуют для каждой стадии.

## Статический аудит guards и границ

- `repeat(10)` с записью в `runs` только при `cycle > 0` даёт ровно **1 cold warmup + 9 measured cycles**. Цикл 0 публикуется как diagnostic delta, но не входит в verdict.
- Baseline→large pairing и шесть одинаковых стадий сохранены. Индексация paired stages не изменена.
- Heap budget вычисляется отдельно: `3L * sourceBytes`; assertion остаётся `median(heapDeltas) in 0..heapBudget`.
- PSS budget отдельно: `4L * sourceBytes`; в логах 400k это `heapBudget=1227711`, `pssBudget=1636948`, в 1MiB+ — `3468114` и `4624152` соответственно.
- `assertPssSafety`: `reproducibleFailure = medianDelta > budget && over >= deltas.size - 1`; при фактическом `deltas.size == 9` это ровно ≥8/9.
- Границы вердикта проверены по коду: median==budget — PASS; median>budget при 5–7 over — PASS с публикацией raw noise; median>budget при 8 или 9 over — FAIL. Условие `>` (не `>=`) соответствует контракту.
- Raw positive/negative deltas, `pssDeltaSpread`, `baselinePssSpread`, выбранный `selectedPss`, все 10 `settledPss` и continuous before/peak/after/settled samples публикуются. Фильтрации отрицательных или редких превышений нет.
- `assertAbsoluteLeakSafety` не изменён: `medianSlope(largeHeap)`, budget `sourceBytes / 2L`, обязательный `heapGrowth <= budget`. PSS slope остаётся diagnostic, как и раньше.
- Monotonic paired heap/PSS guards и запрет отдельного transient peak limit не изменены.

## Область diff и запреты

Diff содержит только один разрешённый test-code файл и документацию (`T-394`, S-066, ADR-0027, testing-flaky, а также статусные BACKLOG/HANDOFF/STATE). Production-код и fixtures не затронуты. Новых retry, test SKIP/`@Ignore`, ослабления heap/leak assertions или mutation-маркеров нет.

## Находки

Нет.
