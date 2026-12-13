# HANDOFF — точка возобновления (2026-12-13)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **T-387 done.** Production State VisibleProjection, findings ревью 1 исправлены,
  [независимый круг 2 PASS 0/0/0](reviews/T-387-state-projection-review-round2.md).
  Код — `d637fea2`; debug deploy — `a54ce500`, APK/SHA/проверки — в
  [реестре](history/deployments.md). **Dogfood из 7 пунктов ожидает владельца.**
- Фоновых субагентов нет. После финального docs-коммита дерево должно быть чистым;
  при расхождении сначала проверить `git status`, ничего не откатывать без разбора.
- M87 не закрыт. Следующая реализация —
  [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md), затем
  [T-389](tasks/T-389-m87-full-gate-dogfood.md).
- [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — test-harness follow-up для
  повторяющегося drawer scroll/overscroll. T-390/T-391 — только по команде владельца.
- **[T-393](tasks/T-393-large-file-typing-keystroke-path.md) `todo` — дефект dogfood
  T-387 (2026-12-13, телефон):** «очень тормозит печатание в большом файле».
  На сборке `a54ce500` клавиша стоит O(строк файла): packed-хранилище
  `EditorBuffer` (порог ≥ 1024 строк) аллоцирует строку на каждый `lines[i]`,
  а путь клавиши делает ≥ 5 полных проходов по документу. Замеры —
  [docs/11](11-performance.md), урок — [lessons](lessons.md) § T-387.
  Кода не менялось, дерево чистое.

## Проверки T-387 (что было зелёным)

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

1. **T-393 — ждать команду владельца на старт.** Круг 1 — диагностика на
   телефоне (R-EVIDENCE: записи `perf.editor.keystroke`/`compose`/`frames` →
   деплой → журнал телефона); круг 2 — путь клавиши без проходов по документу,
   по подтверждённому механизму. Порядок относительно T-388 («сначала T-393» —
   рекомендация) решает владелец.
2. Прочитать контракт T-388 и создать план проверок до кода (R-TASK/R-CONTRACT);
   в T-388 не добавлять проходов по `lines[i]` на пути клавиши.
3. Для новых дефектов State-поля — fix-forward; обязательные проверки и
   R-REVIEW-IND не пропускать. Полный гейт M87 остаётся на T-389.
4. При повторном drawer `No visible element` использовать п.43 и открытый T-392,
   не увеличивать число бессрочных обходов.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`; Maestro —
  `.maestro/run.sh --shard i/2 --device <id> --no-build --keep-emulator`.
- Деплой: только `:app:assembleDebug` на чистом HEAD, затем фиксированное имя
  `andromacs-app-debug-arm64-v8a.apk`, cp + SHA-256 + реестр (R-DEPLOY).
- Эмуляторы/демоны на конце рабочего блока останавливаются по AGENTS.md;
  RAM в конце гейта была >50% free.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
