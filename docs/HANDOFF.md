# HANDOFF — точка возобновления (2026-12-14)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md), закрытое — одной строкой со ссылкой.

## Статус

- **T-393 — код готов, ревью PASS, деплой заблокирован окружением.** Круг 2 + три
  круга ревью: 1 — FAIL 0/1/4, 2 — FAIL 0/1/3 (проба «C-y» мерила буквы), 3 —
  **PASS 0/0/1**, minor R3-1 закрыт без нового круга. Код — `b7983be5`, дерево
  чистое. Контракт, самопроверки по кругам, «Замеры» и порядок — в
  [задаче](tasks/T-393-large-file-typing-keystroke-path.md), § «Точка возобновления».
- **Деплой не выполнен:** папка тестирования `~/all/projects/2021-01-01 progs/`
  (AGENTS.md) отсутствует на диске — исчезла вечером 2026-12-13, после деплоя
  круга 1; Spotlight её и прежний APK не находит. Сборка на чистом HEAD готова и
  сохранена в `build/deploy/` (вне git), факты — в задаче. Ждёт пути от владельца.
- **Решения владельца по T-393:** m-4 — AC-10 (цена клавиши от размера файла не
  зависит: на эмуляторе home-подобный файл против мелкого — 109 против 117–118
  мс/клавишу, sync 6 против 1 мс; абсолютные ≤ 90 мс не достигнуты ни для одного
  файла — ≈ 100 из ≈ 110 мс даёт поле окна с org-разметкой, вне этой задачи);
  старт T-394; бюджет «набор текста» в docs/11 (AC-12); `C-y` в point-max снимает
  финальную LF, набор — сохраняет ([OPEN-QUESTIONS](OPEN-QUESTIONS.md), OQ-S066-1).
- Фоновых субагентов нет. После финального docs-коммита дерево чистое; при
  расхождении сначала проверить `git status`, ничего не откатывать без разбора.
- M87 не закрыт. Порядок владельца 2026-12-13: сначала T-393, затем
  [T-388](tasks/T-388-editor-folding-sparse-structural-parity.md) и
  [T-389](tasks/T-389-m87-full-gate-dogfood.md).
- [T-387](tasks/T-387-editor-state-projection-integration.md): dogfood из 7 пунктов
  всё ещё ожидает владельца; деплой — в [реестре](history/deployments.md).
- [T-392](tasks/T-392-maestro-drawer-file-lookup.md) — test-harness follow-up.
  T-390/T-391 — только по команде владельца.
- **[T-394](tasks/T-394-memory-guard-400k-pss-noise.md) `todo`:** memory-guard 400k
  красный по paired median PSS вне гейта ([testing-flaky](testing-flaky.md) п.50);
  блокирует AC-11 T-393 и полный гейт T-389.

## Проверки (что зелёное)

- **T-393, код `b7983be5`:** `check.sh` SUCCESS; JVM core editor 666, app 1424;
  проба `EditorTypingPerfProbeTest` 8/8 на одном AVD (фикстатор с настоящей
  org-разметкой; обе серии чисел — в [docs/11](11-performance.md), § «Гейт-базы»).
- **Полный connected 710/710** с холодного старта на `aea99cb7`
  (`build/connected-shard/20261214-044438/`): 0 фаз с падениями, memory-guard в
  гейте PASS, real-IME 41/41 в два шарда. После него production-дельта — одна
  строка ветки в core (R3-1: production-префиксы идут прежним путём). Maestro в
  этой задаче не гонялся (гейт пакета — T-389).
- **Ревью T-393:** [круг 1](reviews/T-393-keystroke-path-review-round1.md) FAIL
  0/1/4 → [круг 2](reviews/T-393-keystroke-path-review-round2.md) FAIL 0/1/3 →
  [круг 3](reviews/T-393-keystroke-path-review-round3.md) PASS 0/0/1; израсходовано
  3 круга из 5.
- **T-387:** `check.sh` SUCCESS; connected дважды 700/700; 34 Maestro флоу PASS;
  независимый круг 2 PASS 0/0/0; Visual State-редактора прочитан.

## Ограничения для продолжения

- Outline и legacy fallback не восстанавливать; второго renderer/write-path нет.
- Не менять bundled direct suffix fail-closed и прочие принятые OQ-S066-1/2/4 без
  решения владельца. OQ-S066-3 остаётся T-391.
- В T-388 использовать существующий canonical projection/reveal/save путь;
  соседние T-390/T-391 не включать в рефакторинг.
- На пути клавиши не добавлять проходов по `lines[i]` и записей через
  `withEditableText` (классы закрыты в T-393, стражи — JVM-счётчики); `replaceRanges`
  и `replaceTextRange` по краям не менять без задачи.
- Папку деплоя по прежнему пути не создавать и новое место не угадывать — путь
  даёт владелец.

## Следующие шаги

1. **T-393 — деплой по пути от владельца:** взять путь папки тестирования,
   обновить его в `~/.config/opencode/AGENTS.md` (машинное), скопировать сборку
   (или собрать заново, если HEAD ушёл), сверить SHA-256, записать строку в
   [реестр](history/deployments.md), отдать чек-лист круга 2 из задачи (7 пунктов).
2. **Решения владельца:** m-4 (варианты в задаче); старт T-394; бюджет docs/11;
   `C-y` в point-max (OQ-S066-1).
3. Dogfood телефона (AC-13): журнал с `perf.editor.keystroke` → § «Замеры» задачи
   и docs/11 (телефон после фикса).
4. Закрытие T-393 — после dogfood и решений; затем T-388 (прочитать контракт, план
   проверок до кода — R-TASK/R-CONTRACT).
5. Для новых дефектов State-поля — fix-forward; обязательные проверки и
   R-REVIEW-IND не пропускать. Полный гейт M87 остаётся на T-389.
6. При повторном drawer `No visible element` использовать п.43 и открытый T-392,
   не увеличивать число бессрочных обходов.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh` (ожидаемое
  710); Maestro — `.maestro/run.sh --shard i/2 --device <id> --no-build --keep-emulator`.
- Деплой: только `:app:assembleDebug` на чистом HEAD, затем фиксированное имя
  `andromacs-app-debug-arm64-v8a.apk`, cp + SHA-256 + реестр (R-DEPLOY).
- Готовая сборка T-393: `build/deploy/andromacs-app-debug-arm64-v8a.apk` (git-ignored).
- Эмуляторы (два AVD) и демоны Gradle остановлены в конце рабочего блока по AGENTS.md.
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
