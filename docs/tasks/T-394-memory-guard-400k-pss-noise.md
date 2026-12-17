# T-394: Memory-guard 400k — paired median PSS на грани шума (устойчивый вердикт)

- **ID:** T-394
- **Статус:** `done` 2026-12-17 — AC-1…AC-4 выполнены; R-REVIEW-IND
  **PASS 0/0/0** ([отчёт](../reviews/T-394-memory-guard-review.md)).
  PSS **4×file**, FAIL только при `median > budget` и **≥8 из 9** over-budget
  cycles; heap **3×file** и absolute leak **0,5×file/cycle** не изменены.
  Raw positive/negative deltas публикуются, retry/skip нет.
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

## Результаты

- Candidate-2: **PASS 2/2** (`build/T-394-candidate-2*`).
- AC-2, mutation 1 (один retained large editor на measured cycle): **RED**,
  `400k/open absolute retained heap growth 929 792 > 204 618/cycle`
  (`build/T-394-mutation-large-editor*`). Мутация откачена.
- AC-2, mutation 2 (`ByteArray(1 MiB)` на measured cycle): **RED**,
  `400k/open absolute retained heap growth 1 066 325 > 204 618/cycle`
  (`build/T-394-mutation-1mib*`). Мутация откачена; маркеров мутаций в diff нет.
- AC-1, isolated: **5/5 прогонов EXIT=0**, каждый **2/2**, 0 skipped/0 failed;
  `build/T-394-final.status`, `build/T-394-final-{1..5}.log` и `-logcat.txt`.
- AC-1, полные connected: RUN1/RUN2 — **768/768**, фаз с падениями 0, оба EXIT=0;
  `build/T-394-connected-{1,2}.log`, артефакты
  `build/connected-shard/20261217-{223231,224746}/`.
- `scripts/check.sh`: **SUCCESS** (docs-lint, Rust/JVM tests, lint, assembleDebug),
  `build/T-394-check.log`.
- Контрольный прогон на закоммиченном `39564c0a`: **2/2 PASS**, 0 skipped,
  `build/T-394-postcommit*`.
- R-REVIEW-IND: **PASS 0/0/0**, [отчёт](../reviews/T-394-memory-guard-review.md).

### AC-4: числа до/после (байты)

До — исходные 5 measured cycles (`T-394-baseline-1-logcat.txt`); после — каждый
из пяти финальных прогонов, 9 measured cycles. В скобках/последней колонке —
`max(rawDelta)-min(rawDelta)` по стадии; отрицательные native/graphics outliers
не удаляются из публикации.

| Сценарий | Stage | До: median PSS (spread) | После: median PSS run1…5 | После: spread run1…5 |
|---|---|---:|---:|---:|
| 400k | open | 618 496 (762 880) | 1 003 520, 507 904, 823 296, 897 024, 892 928 | 1 478 656, 2 064 384, 1 758 208, 2 035 712, 3 309 568 |
| 400k | typing | 672 768 (723 968) | 1 118 208, 524 288, 828 416, 901 120, 954 368 | 1 454 080, 2 138 112, 1 556 480, 2 146 304, 3 153 920 |
| 400k | selection | 878 592 (998 400) | 782 336, 831 488, 1 208 320, 921 600, 880 640 | 60 862 464, 20 953 088, 22 969 344, 23 661 568, 64 214 016 |
| 400k | fold-unfold | 868 352 (988 160) | 937 984, 929 792, 966 656, 839 680, 860 160 | 732 160, 808 960, 790 528, 811 008, 1 205 248 |
| 400k | scroll | 802 816 (524 288) | 966 656, 962 560, 1 015 808, 819 200, 950 272 | 1 305 600, 956 416, 1 543 168, 1 467 392, 1 879 040 |
| 400k | save | 1 170 432 (519 168) | 1 216 512, 1 191 936, 1 273 856, 1 122 304, 1 232 896 | 1 297 408, 1 103 872, 1 616 896, 1 344 512, 1 895 424 |
| 1MiB+ | open | 3 067 904 (1 516 544) | 2 509 824, 1 773 568, 2 265 088, 2 347 008, 3 145 728 | 2 977 792, 1 880 064, 1 630 208, 2 617 344, 3 362 816 |
| 1MiB+ | typing | 3 088 384 (1 716 224) | 2 457 600, 1 897 472, 2 408 448, 2 691 072, 2 404 352 | 2 359 296, 2 347 008, 2 322 432, 2 072 576, 3 399 680 |
| 1MiB+ | selection | 2 473 984 (601 088) | 2 260 992, 2 220 032, 2 174 976, 2 269 184, 2 371 584 | 69 454 848, 71 598 080, 1 099 776, 76 112 896, 164 751 360 |
| 1MiB+ | fold-unfold | 2 379 776 (647 168) | 2 383 872, 2 338 816, 2 494 464, 2 428 928, 2 285 568 | 577 536, 925 696, 888 832, 902 144, 1 019 904 |
| 1MiB+ | scroll | 2 343 936 (1 560 576) | 2 318 336, 2 277 376, 2 430 976, 2 375 680, 2 342 912 | 1 495 040, 1 085 440, 1 085 440, 1 139 712, 1 126 400 |
| 1MiB+ | save | 2 352 128 (1 556 480) | 2 330 624, 2 269 184, 2 430 976, 2 420 736, 2 342 912 | 1 499 136, 1 146 880, 1 089 536, 1 359 872, 1 163 264 |

Heap median после: 400k — 770 048…774 144 во всех стадиях; 1MiB+ —
2 302 128…2 465 760. Ни одной строки `non-reproducible median excess` в пяти
финальных прогонах; все PSS median ниже 4×file. Heap/PSS/leak asserts активны,
SKIP и retry отсутствуют.

## Точка возобновления

2026-12-17: задача закрыта. AC-1…AC-4 подтверждены; независимое ревью PASS
0/0/0. Контрольный прогон на закоммиченном коде — 2/2 PASS. Следующий шаг —
fast-forward merge `task/T-394` в `main`; деплой и dogfood не применимы
(test-only). Откат не требуется, mutation-код в финальном дереве отсутствует.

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
| 2026-12-17 | Реализация: 9 measured cycles, 10 PSS probes/stage (min), PSS 4×file + 8/9 verdict; heap 3×file/leak guards сохранены. Candidate PASS 2/2; мутации large-editor/cycle и +1 MiB/cycle RED по absolute heap slope (929 792 и 1 066 325 > 204 618), откачены; 5 isolated ×2/2 PASS, 2 connected 768/768, `check.sh` SUCCESS; post-commit 2/2 PASS |
| 2026-12-17 | R-REVIEW-IND круг 1 (модель основной сессии): **PASS 0/0/0**, [отчёт](../reviews/T-394-memory-guard-review.md). Кругов: 1; причина дополнительных кругов — нет. Задача done |
