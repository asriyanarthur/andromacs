# HANDOFF — точка возобновления (2026-12-17: T-394, финальный критерий разрешён)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-400](tasks/T-400-agenda-picker-ime-restore.md) закрыта, dogfood ждёт владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — IN-PROGRESS**, ветка
  `task/T-394`. Владелец разрешил финальный PSS verdict: **4×file**, FAIL при
  `median>budget` и **≥8/9** over-budget cycles. Heap 3×file, absolute leak
  0,5×file/cycle и raw logging неизменны; retry/skip нет. S-066/ADR-0027 обновлены.
- Предыдущие 3× и standalone median при 4× были RED; редкие PSS-превышения теперь
  публикуются как шум. Production не меняется.
- T-390/T-391 — только по команде. Push `main` — по команде.

## Следующие шаги

1. Применить verdict в test-only файле, прогнать candidate.
2. Mutation controls: retained large editor/cycle и +1 MiB heap/cycle — обе RED;
   затем 5 изолированных PASS, 2 `connected-shard.sh`, `check.sh`, R-REVIEW-IND.
3. Merge в `main` после PASS; деплой не требуется (test-only).

## Машинные заметки

- Незакоммичен намеренно только экспериментальный
  `EditorStateProjectionMemoryTest.kt`; docs решения фиксируются отдельно.
- Логи: `build/T-394-baseline-1*`, `after-1*`, `after-2-400k*`, `candidate-1*`.
- Эмулятор/adb/Gradle/Kotlin-демоны остановлены; поднять через `scripts/avd.sh start`.
  Полный connected — `scripts/connected-shard.sh` (`EXPECTED_TOTAL` = 768).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
