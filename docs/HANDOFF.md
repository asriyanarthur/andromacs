# HANDOFF — точка возобновления (2026-12-17: T-394, гейты зелёные, ревью)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md));
  [T-400](tasks/T-400-agenda-picker-ime-restore.md) закрыта, dogfood ждёт владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — IN-PROGRESS, гейты
  зелёные**, ветка `task/T-394`, код `39564c0a`. PSS 4×file + FAIL при
  median>budget и ≥8/9 over; heap 3×file/leak 0,5×file/cycle неизменны.
  Candidate 2/2; обе мутации RED и откачены; 5 isolated ×2/2 PASS, 0 skipped;
  2 connected 768/768; `check.sh` SUCCESS. Следующий шаг — R-REVIEW-IND.
- T-390/T-391 — только по команде. Push `main` — по команде.

## Следующие шаги

1. R-REVIEW-IND по S-066 + ADR-0027 + T-394 + diff `main..HEAD`.
2. При PASS — статус done/документы и fast-forward merge в `main`; при находках —
   fix-forward и повтор затронутых проверок. Деплой не требуется (test-only).

## Машинные заметки

- Дерево чистое на `task/T-394`; production не изменён. Логи перечислены в T-394.
- Оба эмулятора и Gradle/Kotlin-демоны — тёплые до конца ревью; остановить в конце
  рабочего блока. Полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768, не менялся).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
