# HANDOFF — точка возобновления (2026-12-16: M87 закрыт, очередь — по команде)

> Новая сессия: прочитать этот файл, затем [STATE.md](STATE.md) и
> [BACKLOG.md](BACKLOG.md). Здесь только точка возобновления (R-HANDOFF);
> уроки — [lessons.md](lessons.md) (разделы T-398/T-388 и «Общие приёмы»),
> закрытое — одной строкой со ссылкой.

## Статус

- **M87 (S-066 editor-only Org-буфер) — ЗАКРЫТ 2026-12-16** (dogfood гейта
  «подтверждаю»): полный путь T-383…T-389 + T-393/T-395/T-398/T-399 —
  [архив](history/milestones/M87.md). Гейт T-389: `check.sh` ×2, connected
  **768/768** (п.54 environmental → таргет 108/108; третье событие →
  [T-400](tasks/T-400-agenda-picker-ime-restore.md) по R-E2E), Maestro ×2
  **37/37** (production-дефект `104_project_replace` → фикс `c28ecceb`,
  RED×2 → GREEN), check-90/visual зелёные, R-REVIEW-IND гейт-пакета
  **PASS 0/0/4** ([отчёт](reviews/T-389-gate-review.md)); финальный APK —
  [реестр](history/deployments.md) (верхняя строка). Всё в `main`;
  гейтовые коммиты НЕ запушены — push по команде.
- **Очередь — по команде владельца:** T-400 (Agenda picker/IME restore,
  п.54/R-E2E), T-394 (memory-guard 400k), T-392 (drawer follow-up);
  T-390/T-391 — только по команде. Канал релиза — F-Droid (OQ-059
  «путь 3»), release — после настройки подписи.
- Фоновых субагентов нет. Дерево чистое на `main`; при расхождении сначала
  `git status`, ничего не откатывать без разбора. Pre-push гоняет полный
  `check.sh` (ключ — в `core.sshCommand` клона; `GIT_SSH_COMMAND` без `-i`
  не задавать).

## Проверки (что зелёное)

- **Гейт M87 (финал):** `check.sh` SUCCESS ×2 (app JVM 1598); connected
  **768/768** (2 AVD + real-IME); Maestro 36 флоу + 00 в каждом шарде;
  check-90 все PASS (байт-в-байт, без крашей/ANR/binder, PSS 113768);
  visual light/dark (`build/visual-sanity/20261216-124631/`).
- Прежние базы — task-файлы и [архив M87](history/milestones/M87.md).

## Ограничения для продолжения

- Спека S-030 — в редакции 2026-12-14; S-066/ADR-0027 — канон проекции.
- Остатки поля окна, «круга 4 T-388» и observation-minor M-2/M-3/M-4 ревью
  гейт-пакета — осознанные; не начинать без заведённой задачи и решения
  владельца.
- Деплой — только в `~/all/small-proj/`, имя фиксировано, сборка после
  коммита; `EXPECTED_TOTAL` — в том же коммите с новыми instrumented-тестами
  (двойной урок T-399/T-389 — в lessons.md).

## Следующие шаги

1. Очередь — по команде владельца: T-400 / T-394 / T-392 или новый
   milestone/спека.
2. Push `main` — по команде.

## Машинные заметки

- `. scripts/env.sh`; полный connected — `scripts/connected-shard.sh`
  (`EXPECTED_TOTAL` = 768; при новых instrumented-тестах обновлять в том же
  коммите — страж полноты ловит); Maestro — `.maestro/run.sh --shard N/M
  --device <id> --no-build --keep-emulator` (00 идёт первым автоматически).
- **AVD `andromacs_test`:** `hw.keyboard=no`, Gboard — English (US) активная,
  языки English + 한국어; раскладку/языки не менять
  ([testing-flaky](testing-flaky.md) п.51; п.54 — третий повтор → T-400).
- Instrumented-база editor: `EditorRouteImeTestBase`; при таймауте сначала
  читать сообщение падения, потом логи.
- Эмуляторы/adb/демоны: на момент handoff **остановлены** (конец рабочего
  блока); подъём — `scripts/avd.sh start` (второй AVD —
  `AVD=andromacs_test2 scripts/avd.sh start`).
- ntfy-пуш — строго последний tool-call хода (`~/.config/opencode/ntfy-attn.sh`).
