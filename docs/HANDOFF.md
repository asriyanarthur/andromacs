# HANDOFF — точка возобновления (2026-12-17: T-394 blocked, решение владельца)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md)).
- **[T-400](tasks/T-400-agenda-picker-ime-restore.md) — закрыта**, ревью PASS;
  dogfood-чек-лист ожидает владельца. Отчёт ревью сохранён коммитом `5475f4ce`.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — BLOCKED**, ветка
  `task/T-394`: нужно отдельное решение владельца по AC-3, вариант (c).
  Исходный протокол дал PASS, но 400k/`save` median=1 170 432 при бюджете
  1 227 711. Два варианта (b)+(a) с 9 циклами и дополнительными PSS-пробами
  (280/700 мс) дали RED: `scroll` 1 265 664 и `save` 1 257 472 соответственно;
  heap/leak-стражи зелёные. Production и пороги не изменены.
- T-390/T-391 — только по команде. Push `main` — по команде. Канал релиза —
  F-Droid (OQ-059 «путь 3»), release — после подписи.

## Следующие шаги

1. Дождаться решения владельца по T-394 (c). Рекомендация primary: сохранить
   heap 3×file и leak guards, пересмотреть только PSS-критерий; точную форму
   согласовать до правки. Затем mutation controls → 5 изолированных прогонов →
   2 `connected-shard.sh` → `check.sh` → R-REVIEW-IND.
2. Если (c) отклонён — откатить экспериментальный test-diff и обсудить новый
   метод; не повышать PSS-порог самостоятельно.
3. Push `main` — по команде.

## Машинные заметки

- Ветка `task/T-394`; незакоммичен намеренно только экспериментальный
  `EditorStateProjectionMemoryTest.kt` (9 cycles + min PSS probes, окно 700 мс).
  Он НЕ green и не готов к коммиту; handoff-docs фиксируются отдельно.
  Ничего не откатывать без учёта этого состояния.
- Логи: `build/T-394-baseline-1-logcat.txt`, `build/T-394-after-1.log` +
  `-logcat.txt`, `build/T-394-after-2-400k.log` + `-logcat.txt`.
- Эмулятор/adb/Gradle/Kotlin-демоны останавливаются в конце этого блока.
  Полный connected — `scripts/connected-shard.sh` (`EXPECTED_TOTAL` = 768).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
