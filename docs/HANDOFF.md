# HANDOFF — точка возобновления (2026-12-17: T-394 закрыта)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md)).
- **[T-400](tasks/T-400-agenda-picker-ime-restore.md) — закрыта**, ревью PASS;
  dogfood-чек-лист ожидает владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — ЗАКРЫТА и слита в
  `main` 2026-12-17** ([ревью PASS 0/0/0](reviews/T-394-memory-guard-review.md)).
  Test-only, деплой/dogfood не применимы. П.50 testing-flaky содержит действующий
  протокол; heap/leak guards не ослаблены.
- Активной задачи нет. T-390/T-391 — только по команде владельца. Push `main` —
  по команде. Канал релиза — F-Droid (OQ-059 «путь 3»), release после подписи.

## Следующие шаги

1. Дождаться команды владельца: T-390/T-391 или новый milestone/спека.
2. Push `main` — по команде.

## Машинные заметки

- Дерево чистое на `main`; ветка `task/T-394` удалена. Production в T-394 не
  изменялся, новых instrumented-тестов нет (`EXPECTED_TOTAL` = 768).
- Эмуляторы/adb/Gradle/Kotlin-демоны останавливаются в конце блока. Поднять:
  `. scripts/env.sh && scripts/avd.sh start`; полный connected —
  `scripts/connected-shard.sh`.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
