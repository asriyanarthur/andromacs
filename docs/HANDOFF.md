# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **T-387 done.** Production State VisibleProjection, findings ревью 1 исправлены,
  [независимый круг 2 PASS 0/0/0](reviews/T-387-state-projection-review-round2.md).
  Код — `d637fea2`; debug deploy — `a54ce500`, APK/SHA/проверки — в
  [реестре](history/deployments.md). **Dogfood из 7 пунктов ожидает владельца.**
- Фоновых субагентов нет (ревьюер круга 1 завершился отчётом). После финального
  docs-коммита дерево должно быть чистым;
  при расхождении сначала проверить `git status`, ничего не откатывать без разбора.
- M87 не закрыт. Порядок владельца 2026-12-13: сначала T-393, затем
  [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md) и
  [T-389](tasks/T-389-m87-full-gate-dogfood.md).
- [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — test-harness follow-up для
  повторяющегося drawer scroll/overscroll. T-390/T-391 — только по команде владельца.
- **[T-393](tasks/T-393-large-file-typing-keystroke-path.md) `in-progress` — дефект
  dogfood T-387 (2026-12-13, телефон):** «очень тормозит печатание в большом файле».
  Клавиша стоит O(строк файла): packed-хранилище `EditorBuffer` (порог ≥ 1024 строк)
  аллоцирует строку на каждый `lines[i]`, а путь клавиши делает ≥ 5 полных проходов
  по документу. **Круг 1 закрыт:** журнал телефона получен — sync 174–753 мс на
  клавишу, из них буфер 82–94 % (вариант (a) подтверждён, R-EVIDENCE).
  **Круг 2 реализован** (`1cc762fc`): путь клавиши без проходов по документу;
  эмулятор — home-подобный файл 216–254 → 94–101 мс/клавишу, буфер 34 → 4 мс.
  Полный connected 708/708. **Ревью круга 2, круг 1 — FAIL 0/1/4**
  ([отчёт](reviews/T-393-keystroke-path-review-round1.md)); **работа остановлена
  по команде владельца 2026-12-14** — исправление находок с его команды. Деплоя
  круга 2 нет. Точка возобновления с порядком шагов — § «Точка возобновления»
  [задачи](tasks/T-393-large-file-typing-keystroke-path.md).
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) `todo`:** memory-guard 400k
  (`EditorStateProjectionMemoryTest`) красный по paired median PSS **на базовой
  сборке T-387** (A/B 2/2) — [testing-flaky](testing-flaky.md) п.50. Закрыть до
  гейта круга 2 T-393 и до T-389.

## Проверки (что зелёное)

- **T-393 круг 2** (`1cc762fc`): `check.sh` SUCCESS; JVM core editor 662, app 1414;
  полный connected **708/708**, 0 фаз с падениями, memory-guard в гейте PASS —
  `build/connected-shard/20261213-235022/`; real-IME 41/41 в гейт-конфигурации
  (2 шарда); зонд `EditorTypingPerfProbeTest`. Maestro не гонялся (гейт пакета — T-389).
- **T-393 круг 1** (`da8f6ad7`): `check.sh` SUCCESS; JVM 1406 (+10); на одном AVD —
  editor instrumented 15 классов 151/151. Memory-guard 400k вне гейта красный
  (один AVD, изолированно и на baseline), п.50 → T-394.
- **T-387:**
- `check.sh` SUCCESS; app JVM 1396 + core editor 652; повтор `--rerun-tasks` PASS.
- Полный connected **дважды 700/700** на main + отдельном real-IME процессе,
  без SKIP/NOT-RUN: `build/connected-shard/20261213-191603/` и
  `build/connected-shard/20261213-195553/`.
- Все **34 уникальных Maestro флоу** имеют PASS на production Main-fix;
  `00,30a` R-RERUN — 2/2, `check-90` FAIL=0. Логи — история T-387.
- Visual State-редактора light/dark прочитан:
  `build/visual-sanity/T-387-review2-main-fix-editor/`.
- Memory normal 400 КиБ/≥1 МиБ PASS; постоянная leak-mutation RED на absolute heap
  guard. Off-main highlight race доказан Looper negative control и исправлен через
  `Main.immediate`; урок — раздел T-387 в lessons.

## Ограничения для продолжения

- Outline и legacy fallback не восстанавливать; второго renderer/write-path нет.
- Не менять bundled direct suffix fail-closed и прочие принятые OQ-S066-1/2/4 без
  решения владельца. OQ-S066-3 остаётся T-391.
- В T-388 использовать существующий canonical projection/reveal/save путь;
  соседние T-390/T-391 не включать в рефакторинг.

## Следующие шаги

1. **T-393 — только по команде владельца:** закрыть находки ревью круга 1 —
   M-1 (yank/yank-pop/query-replace пишут через `withEditableText`, страж AC-5 их
   не выполняет), m-1…m-4; порядок шагов и предупреждения — в task-файле. Сначала
   прогнать репродьюсеры из отчёта (ревьюер их не запускал). Затем red→green,
   полный connected (ожидается 708), ревью круга 2 (израсходован 1 из 5), деплой,
   dogfood телефона (AC-13).
2. **Решения владельца:** m-4 — AC-10 по букве (≤ 90 мс на эмуляторе) не выполнен,
   94–101 при ×1,13 к мелкому файлу — перебазировать или требовать дальше;
   старт T-394 (memory-guard 400k красный вне гейта); бюджет «набор текста»
   в docs/11 (AC-12, проект).
3. **T-394** — по команде владельца: memory-guard 400k красный вне гейта
   (один AVD, изолированно), в гейте на двух AVD проходит; порог точечно не
   ослаблять (testing-flaky п.50).
4. T-388 — после T-393 (решение владельца 2026-12-13): прочитать контракт, план
   проверок до кода (R-TASK/R-CONTRACT); не добавлять проходов по `lines[i]` на
   пути клавиши.
5. Для новых дефектов State-поля — fix-forward; обязательные проверки и
   R-REVIEW-IND не пропускать. Полный гейт M87 остаётся на T-389.
6. При повторном drawer `No visible element` использовать п.43 и открытый T-392,
   не увеличивать число бессрочных обходов.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`; Maestro —
  `.maestro/run.sh --shard i/2 --device <id> --no-build --keep-emulator`.
- Деплой: только `:app:assembleDebug` на чистом HEAD, затем фиксированное имя
  `andromacs-app-debug-arm64-v8a.apk`, cp + SHA-256 + реестр (R-DEPLOY).
- Эмуляторы/демоны на конце рабочего блока останавливаются по AGENTS.md;
  RAM в конце гейта была >50% free.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
