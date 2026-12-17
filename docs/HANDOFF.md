# HANDOFF — точка возобновления (2026-12-17: T-394, PSS 4× тоже RED)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-400](tasks/T-400-agenda-picker-ime-restore.md) закрыта, dogfood ждёт владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — BLOCKED**, ветка
  `task/T-394`. Владелец разрешил PSS 4×file, но candidate-1 RED:
  400k/`save` median=1 708 032 > budget=1 636 948; 1MiB+ и heap/leak PASS.
  Production не меняется; heap 3×file и leak 0,5×file/cycle неизменны.
- Нужно решение владельца. Рекомендация primary: при PSS 4×file считать FAIL
  только воспроизводимое превышение — median>budget и **≥8 из 9** циклов over;
  редкие превышения публиковать как raw noise, не как отдельный FAIL.
- T-390/T-391 — только по команде. Push `main` — по команде.

## Следующие шаги

1. После решения применить/откатить предложенный PSS verdict; не повышать порог
   или ослаблять median-assert самостоятельно.
2. Mutation controls: retained large editor/cycle и +1 MiB heap/cycle — обе RED;
   затем 5 изолированных PASS, 2 `connected-shard.sh`, `check.sh`, R-REVIEW-IND.
3. Merge в `main` после PASS; деплой не требуется (test-only).

## Машинные заметки

- Незакоммичен намеренно только экспериментальный
  `EditorStateProjectionMemoryTest.kt` (9 cycles, min PSS probes 700 мс,
  heap 3×/PSS 4×); он НЕ green и не готов к коммиту. Docs фиксируются отдельно.
- Логи: `build/T-394-baseline-1*`, `after-1*`, `after-2-400k*`, `candidate-1*`.
- Эмулятор/adb/Gradle/Kotlin-демоны останавливаются в конце блока.
  Полный connected — `scripts/connected-shard.sh` (`EXPECTED_TOTAL` = 768).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
