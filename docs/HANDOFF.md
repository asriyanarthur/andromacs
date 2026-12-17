# HANDOFF — точка возобновления (2026-12-17: T-394, вариант c разрешён)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — закрыт 2026-12-16** ([архив](history/milestones/M87.md)).
- **[T-400](tasks/T-400-agenda-picker-ime-restore.md) — закрыта**, ревью PASS;
  dogfood-чек-лист ожидает владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) — IN-PROGRESS**, ветка
  `task/T-394`. Владелец разрешил вариант (c): PSS **4×file** для 400k/1MiB+;
  heap **3×file** и leak guards неизменны. Метод: 9 measured cycles + минимум
  PSS-проб после settle. Production не меняется.
- До решения: исходный протокол PASS с малым запасом; два варианта (b)+(a) при
  PSS 3× были RED (`scroll` 1 265 664; `save` 1 257 472 при бюджете 1 227 711).
- T-390/T-391 — только по команде. Push `main` — по команде.

## Следующие шаги

1. Разделить heap/PSS budgets в test-only diff; прогнать класс.
2. Mutation controls: один retained large editor/cycle и +1 MiB heap/cycle —
   обе обязаны быть RED; затем 5 изолированных PASS и 2 `connected-shard.sh`.
3. `check.sh` → R-REVIEW-IND → merge в `main`; деплой не требуется (test-only).

## Машинные заметки

- Незакоммичен намеренно только экспериментальный
  `EditorStateProjectionMemoryTest.kt`; docs о решении фиксируются отдельно.
- Логи: `build/T-394-baseline-1-logcat.txt`, `build/T-394-after-1*` и
  `build/T-394-after-2-400k*`.
- Эмулятор/adb/Gradle/Kotlin-демоны остановлены; поднять через `scripts/avd.sh start`.
  Полный connected — `scripts/connected-shard.sh` (`EXPECTED_TOTAL` = 768).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
