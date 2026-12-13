# T-387 — независимое ревью, круг 2

**Verdict: PASS — 0 blocker / 0 major / 0 minor.**

Дата: 2026-12-13. Проверка выполнена статически и только по четырём разрешённым входам: S-066, ADR-0027, `round2-contract.md` и полному `round2.diff` (`c7870c6e` → рабочее дерево, включая intent-to-add `DeferredCommandTest`). Код, Gradle и adb не запускались; production/test не изменялись.

## Проверка форм классов и gate-инварианта

Ниже «проверено» означает проверку производственной дельты и её repro/oracle по предложенному diff, а не самостоятельный динамический прогон.

### M-1 — same-frame consumed commands

- **consumed RET → ordinary commit — проверено.** FIFO сначала исполняет выход из MC, затем повторно классифицирует candidate; instrumented repro подаёт оба `commitText` в одном UI-task и проверяет отсутствие MC, вставку только в бывший master и один undo (`EditorStateProjectionImeTest.kt`, добавленные строки 206–225 diff).
- **RET → RET — проверено.** Второй candidate классифицируется уже против live MC/keymap, поэтому вставляет один newline и не включает MC обратно; source и один undo проверены (строки 227–244 diff).
- **ordinary → consumed RET — проверено.** Ordinary fan-out предшествует выходу из MC; exact source обоих бывших курсоров и один undo проверены (строки 246–263 diff).
- **consumed prefix → consumed prefix-command — проверено.** Второй candidate откладывается до исполнения первого prefix; repro проверяет `mc:2` и неизменный source (строки 265–302 diff).
- **Два consumed действия / FIFO / повторная классификация — проверено.** `DeferredCommand` хранит очередь `Action|Candidate`, не перезаписывает предыдущую запись и сбрасывает `processing` через `finally`; drain повторно допускает каждый candidate после предыдущего действия (`EditorScreen.kt`, строки 511–541 и 807–827 diff; `DeferredCommandTest.kt`, строки 903–950 diff).
- **Live MC/keymap — проверено.** Классификатор читает `mcActiveNow()` и устанавливает keymap на каждый candidate; диспетчер motion/quit/delete/newline/mark/copy/yank также переведён на live state (строки 549, 681–799 diff).
- **Форма доставки — проверено.** Instrumented pairs находятся в одном `runOnUiThread`, без `beginBatchEdit`; текстовых эвристик для разделения batch не добавлено.

Потерянных same-frame команд в предложенной схеме не обнаружено: candidate, пришедший при непустой очереди, сохраняется; candidate, пришедший во время drain, классифицируется в processing-ветке; ordinary candidate применяется только после `admitCommand`.

### M-2 — deferred visibility + explicit selection

- **Collapsed selection и следующий live edit — проверено.** `finishComposition()` выполняется до mapping, поэтому terminal commit применяет deferred visibility; selection вычисляется через новую projection. Repro проверяет canonical point и последующие точные вставки `Q`/`X` (`StateVisibleProjectionAdapter.kt`, строки 867–884 diff; `EditorStateProjectionTest.kt`, строки 409–430 diff).
- **Reversed selection — проверено.** Оба canonical endpoint и направление сохраняются после terminal/deferred reissue (строки 432–447 diff).
- **Скрытый endpoint — проверено.** При `null` mapping вызывается существующая `rangesToReveal`/`requestVisibility`, затем mapping повторяется уже на новой projection. Старый visible offset в новую projection не переносится.

### M-3 — canonical copy/cut

- **M-x и hardware M-w, forward/reversed — проверено.** Оба production-перехода используют `absoluteSelection.min/max`, а не `origin + visible offset` (`EditorScreen.kt`, строки 662–675 и 732–745 diff). Три repro покрывают M-x forward, hardware forward и hardware reversed; M-x reversed использует тот же проверенный canonical расчёт. Проверяются exact range `6..16`, clipboard с hidden bytes и без decoration, неизменные source/folds, а следующий ввод фиксирует point (`EditorMarkKillRingTest.kt`, строки 37–79 и 89–113 diff).
- **Production CutText через fold joint — проверено.** Первый cut даёт reveal+reject без `RangeEdit`/dirty, retry удаляет canonical `6..19`, PasteText восстанавливает исходный source одной точной вставкой; clipboard и point после cut/paste проверены (`EditorStateProjectionTest.kt`, строки 451–495 diff).

### M-4 — absolute leak mutation oracle

- **Абсолютный large-side slope — проверено.** Theil–Sen/median pairwise slope считается по settled `largeHeap`; baseline публикуется, но из slope не вычитается. Порог — `sourceBytes / 2` на measured cycle; PSS slope остаётся диагностическим, прежние paired heap/PSS assertions не ослаблены (`EditorStateProjectionMemoryTest.kt`, строки 315–325 и 351–378 diff).
- **Линейная mutation — проверено по oracle.** Для серии `H[k] = H0 + kL` все pairwise slopes равны `L`, поэтому median равен `L`; удержание одного large editor на цикл с `L > file/2` обязано завершиться именно `absolute retained heap growth` assertion. Постоянный paired delta этот guard не обнуляет.
- **Публикация серий — проверено.** Добавленный probe выводит signed `heapGrowth`/`pssGrowth`, absolute `largeHeap` и `baselineHeap`; существующие paired raw heap/PSS probes и monotonic/PSS правила сохранены.

### m-1 — pinned Unexpected Keyboard

- **Проверено.** Даже установленный package проходит `pm path` → `adb pull` base APK → SHA-256 сравнение с официальным 2.2.1. При отсутствии/несовпадении проверяется локальный APK и выполняется `install -r -d`; отсутствие проверенного APK, hash mismatch и ошибка pull/install остаются fail-closed (`connected-shard.sh`, строки 956–979 diff). Существующий путь включения/публикации IME не удалён и применяется к обоим AVD.

### Main-publication подсветки

- **Проверено.** Внешний `withContext(Dispatchers.Main.immediate)` охватывает State-dependent проверку `field.text`, обе публикации `readyHighlight` и early-clear; только scanner/effective-keyword computation уходит на `Dispatchers.Default`. После inner `withContext` continuation возвращается в outer Main context, поэтому `performMeasureAndLayout`/SnapshotStateObserver больше не должны наблюдать worker publication (`EditorScreen.kt`, строки 583–641 diff). Retry/process isolation не используются как замена инварианту.

## Прочие ограничения

Внешний `verticalScroll`, private Compose API, Outline/legacy fallback, второй write-path/renderer, autosave, parser-per-keystroke, ослабление assertions и SKIP/NOT-RUN в fix-diff не добавлены. Ожидаемый connected total увеличен ровно на 10 новых instrumented tests (690 → 700); два JVM-теста `DeferredCommandTest` в это число не включены.

**Итог: blocker 0, major 0, minor 0.**
