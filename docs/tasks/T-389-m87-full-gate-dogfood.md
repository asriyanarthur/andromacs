# T-389: Полный гейт и Dogfood M87

- **ID:** T-389
- **Статус:** `in-progress` (старт 2026-12-16 по команде владельца «продолжи
  разработки», после push `main` и подтверждённого dogfood T-398)
- **Milestone:** M87 (S-066, этап 5)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §9/§10,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `не применимо` (гейт существующего нативного/Rust/Emacs пути).
- **Зависимости:** от T-386…T-388; закрывает M87 после владельческого «принимаю».

## Цель

Доказать продуктовые AC S-066 на editor-only дереве: единый редактируемый Org-буфер,
folding/sparse/narrowing/structural parity, безопасные IME/selection/bytes, большие
файлы, полный регресс и владельческий dogfood `home.org`.

## Обязательные проверки

- `scripts/check.sh`; полный JVM без обязательных SKIP.
- `scripts/connected-shard.sh` (EXPECTED_TOTAL обновить по raw @Test при добавленных
  тестах) и полный Maestro `.maestro/run.sh` шардингом ×2, включая 00/90 и новые flows.
- `.maestro/check-90.sh`; crash/ANR/binder checks.
- Все 122+ spike/profile guards, editor guards, real Gboard/UK/TalkBack/handwriting;
  обязательные T387/T388 named suites включая composing+MC→fold/narrow/sparse,
  canonical copy/kill и hidden subtree delete/move — без SKIP/NOT-RUN.
- 400 КиБ/≥1 МиБ latency + stage-paired heap/PSS protocol ADR-0027; полный source не в
  semantics/autofill; visual light/dark/narrow/IME и accessibility.
- `git diff`/production review, R-REVIEW-IND пакета; blocker/major закрыты до done.
- Debug build после коммита, cp в папку тестирования, sha256 и строка в deployments.md.

## Acceptance criteria

- **AC-1.** Все команды имеют фактические зелёные XML/log; environmental reruns
  оформлены по testing-flaky, обязательные NOT-RUN/SKIP отсутствуют.
- **AC-2.** S-066 AC-1…AC-6 подтверждены воспроизводимыми тестами/артефактами; нет
  Outline route/UI/keymap/pending-row/✎ и file-backed fallback поверх dirty buffer.
- **AC-3.** Реестр таймингов не ведётся; факты гейта живут только в этом task, деплой —
  только в реестре deployments. STATE/BACKLOG/HANDOFF обновлены.
- **AC-4.** Владелец выполняет Dogfood ниже на `home.org` и подтверждает пункты;
  только после этого M87 закрыт и BACKLOG очищен от done-строк.

## Dogfood-чек-лист (S-066 AC-7)

1. Открыть `home.org` → сразу Editor, чтение/навигация без Outline.
2. Tab/Shift+Tab и targeted reveal → folding работает, bytes/dirty/undo не меняются.
3. Перейти из Agenda/occur/ссылки к скрытой цели → reveal нужного места, единый point.
4. Внести обычную и structural правку → dirty + один undo; отмена восстанавливает текст.
5. Явно сохранить → содержимое/концы строк корректны; до save внешний файл не менялся.
6. Большой файл/прокрутка/IME → нет скрытого ввода, потери selection, краша или ANR.

## Запреты

Не ослаблять тесты/бюджеты ради зелёного гейта, не восстанавливать Outline/B/C, не
выпускать release APK, не закрывать M87 без независимого ревью и владельческого AC-7.

## Точка возобновления

Старт после T-388 done. Если гейт находит production defect — отдельный fix-круг с
точечными reruns и повторным R-REVIEW-IND; handoff после каждого круга.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
