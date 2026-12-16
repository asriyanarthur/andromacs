# HANDOFF — точка возобновления (2026-12-16: T-392 закрыт, очередь — по команде)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **M87 — ЗАКРЫТ 2026-12-16** (dogfood гейта «подтверждаю») —
  [архив](history/milestones/M87.md).
- **[T-392](tasks/T-392-maestro-drawer-file-lookup.md) — ЗАКРЫТА
  2026-12-16** (команда владельца «приступай к разработке т-392»): все 27
  drawer-выборов Maestro (24 флоу) переведены на канонический фильтр-блок
  `drawer-filter → eraseText → inputText → hideKeyboard → wait → tap`.
  Гейт: точечный батч 00+24 — 24/24; полный Maestro на двух AVD ×2 раунда —
  37/37 + 37/37 (восстановленный scroll-state покрыт повтором); `check.sh`
  SUCCESS; R-REVIEW-IND **PASS 0/0/4**
  ([отчёт](reviews/T-392-maestro-drawer-review.md)); minor-1/2/4 закрыты
  (круг 2, перепрогон 5/5), minor-3 — осознанный остаток (3
  предсуществующих блока без hideKeyboard — 70-2, 100×2, зелёные). Слито в
  `main` fast-forward `c976668e`, ветка удалена. Деплой не нужен
  (harness-only, AC-4), dogfood неприменим.
- **Новые факты реестра флака:** п.37/43 — класс drawer-скролла устранён,
  обходы сняты; [п.55](testing-flaky.md) — residual 104 viewport race
  (продуктовый, unrelated к T-392; таргет-рерун PASS; счётчик R-E2E
  открыт — третье событие → задача на полный фикс гонки).
- **Очередь — по команде владельца:** T-400 (Agenda picker/IME restore,
  п.54/R-E2E), T-394 (memory-guard 400k); T-390/T-391 — только по команде.
  Push `main` (9+ коммитов, включая гейт M87 и T-392) — по команде.
  Канал релиза — F-Droid (OQ-059 «путь 3»), release — после подписи.

## Следующие шаги

1. Очередь — по команде владельца: T-400 / T-394 или новый milestone/спека.
2. Push `main` — по команде.

## Машинные заметки

- Дерево чистое на `main`; при расхождении сначала `git status`, ничего не
  откатывать без разбора. Pre-push гоняет полный `check.sh` (ключ — в
  `core.sshCommand` клона; `GIT_SSH_COMMAND` без `-i` не задавать).
- Эмуляторы/adb/демоны — **остановлены** (конец рабочего блока): оба AVD
  (`andromacs_test`, `andromacs_test2`), adb-сервер, Gradle/Kotlin-даемоны.
- `. scripts/env.sh`; при новых instrumented-тестах обновлять
  `EXPECTED_TOTAL` в том же коммите; Maestro — `.maestro/run.sh --shard N/M
  --device <id> --no-build --keep-emulator` (00 первым автоматически).
- Канон drawer-выбора в Maestro-флоу — блок из task-файла T-392 (включая
  обязательный hideKeyboard после inputText — п.26-механизм: IME иначе
  переезжает на KeyHostView редактора).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
