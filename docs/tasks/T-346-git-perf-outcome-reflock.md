# T-346: Git-слой — честные perf-outcome reset/history/content + восстановление ref-lock'ов (follow-up ревью P-007)

- **ID:** T-346
- **Статус:** `done` (реализация и проверки — 2026-12-09; деплой и dogfood —
  вместе с T-347, следующей чистой точкой сборки)
- **Milestone / связь:** сопровождение / follow-up [ревью P-007](../reviews/P-007-test-speedup-review.md) (m-5, m-7, наблюдение 3); [T-345](T-345-jgit-stale-index-lock.md)
- **Движок:** `не применимо`

## Цель

Остатки класса дефектов T-345, вынесенные ревью за скоуп пакета:
1. **m-5/набл.3:** `resetHistory` (`perf.git.commit trigger=reset`), `history`
   (`perf.git.history`), `content` (`perf.git.content`) пишут outcome=success
   при `Failed`/`Corrupt`-значениях (FR-H: отказ значением, не исключением);
   `runCommit` при `null` (history unavailable) — тоже SUCCESS.
2. **m-7:** смерть процесса между `add` и завершением `git.commit()` оставляет
   осиротевший `refs/heads/<branch>.lock` — последующие коммиты падают
   `LockFailedException` навсегда (тот же симптом «история замерла»).

## Файлы

- `app/src/main/java/com/example/andromacs/core/git/GitVersioning.kt` —
  outcomeOf-мапперы для reset/history/content (механизм T-345 уже есть);
- `core/git/src/main/java/com/example/andromacs/core/git/JGitHistory.kt` —
  обобщение recoverStaleIndexLock на ref-lock'и (или явная документация
  границы — решение по контракту);
- тесты: GitVersioningTest (reset/history/content outcome), JGitHistoryTest
  (ref-lock repro: пустой `refs/heads/master.lock` → commitAll Committed);
- запрещено: семантика commitAll/reset/history, FR-H, протокол S-016 §11.

## Контракт (решения по AC-2 и m-7)

- **Исход — из значения.** `perf.git.commit` (все триггеры, включая `reset`),
  `perf.git.history`, `perf.git.content`: `Failed`/`Corrupt` → `outcome=failure`;
  `Committed`/`NothingToCommit`/`Success`/`Missing` → `outcome=success`
  (`Missing` — ответ «пути не было», не ошибка). Область измерения не менялась.
- **Коммит без истории (AC-2).** Публичный результат прежний (`null`), а исход
  записи зависит от причины:
  - история выключена, нет папки или зеркала — пропуск по замыслу:
    `outcome=success`, без `git.error` (это не отказ);
  - настройки не читаются или репозиторий не открывается — `outcome=failure`,
    рядом остаётся строка `git.error` (`operation=settings|open`).
  Вариант «success с атрибутом» отклонён: `measureSuspend` принимает атрибуты
  до запуска блока, а `EventLog` вне списка файлов задачи. Вызов
  `commitNowSync` при нечитаемых настройках до попытки не доходит — записи нет.
- **Замки (m-7).** Правило вместо списка: все операции JGit над одним gitdir
  сериализованы вызывающим, других процессов у каталога приложения нет — значит,
  в начале операции живого замка быть не может и любой `*.lock` в gitdir и под
  `refs/` осиротевший. Удаляется в начале `commitAll` (перед `add`) и в `open`
  (иначе осиротевший `config.lock` рождает экземпляр «corrupt» до ручного
  сброса). Недописанные объекты под `objects/` — не замки, не трогаются.

## AC

- AC-1: тесты-репродьюсеры ревью красные до фикса, зелёные после (m-5: fake
  reset→Failed, outcome=FAILURE; m-7: ref-lock → Committed).
- AC-2: все git perf-записи отражают результат значения; null/unavailable —
  явное решение (SUCCESS с атрибутом или отдельный outcome) задокументировано.
- AC-3: `check.sh` SUCCESS; Maestro `--only 00,95` зелёный; мутационный контроль.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:git:test :app:testDebugUnitTest
./scripts/check.sh
.maestro/run.sh --only 00,95 --keep-emulator --device emulator-5554
```

## Dogfood

- при деплое: сценарий T-345 п.3 (убить процесс mid-save) + «Сбросить историю»
  в настройках при отказе — журнал диагностики показывает failure честно.

## Запреты

- Не менять поведение git-операций (только наблюдаемость + восстановление
  lock'ов); не трогать продукт вне списка.

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по ревью P-007 (m-5/m-7/набл.3 — follow-up, не блокер пакета). Круги: 0. |
| 2026-12-09 | **Реализовано** (primary, glm-5.4). Сначала тесты-репродьюсеры: на старом коде красные 3 в `JGitHistoryTest` (замок ссылки → `Failed`; `config.lock` + `HEAD.lock` в gitdir → `Corrupt`; `HEAD.lock` при смерти в `create()` — HEAD не создан) и 6 в `GitVersioningTest` (reset, history, content, реальный путь, ошибка открытия, нечитаемые настройки). Фикс: мапперы `perfOutcome` для reset/history/content; `runCommit` различает пропуск по замыслу и отказ настроек/открытия (внутренние `CommitAttempt`/`HistoryLookup`, публичные результаты не менялись); `recoverStaleLocks` — любой `*.lock` в gitdir и под `refs/`, в `commitAll` и `open`. После фикса: `JGitHistoryTest` 16/0, `GitVersioningTest` 18/0. Круги: 1. |
| 2026-12-09 | **Проверки.** AC-1 — мутационный контроль выше (красные до, зелёные после). AC-2 — решение в разделе «Контракт», тесты `a commit skipped because the history is off is not a failure`, `a repository that cannot be opened records perf outcome failure`, `unreadable settings record perf outcome failure for the commit`. AC-3 — `check.sh` SUCCESS; Maestro `--only 00,95` — 2/2 PASS (`out/20261209-140151`). Прогон шёл с `--no-build` на APK, собранном в 13:36 из исходников задачи: в дереве уже шла правка T-347. Первый прогон завис — эмулятор умер сразу после старта, `run.sh` повис на `adb logcat -c` (снят; повторён на эмуляторе из `scripts/avd.sh start`; реестр — testing-flaky п.32). Круги: 1. |
| 2026-12-09 | **Независимое ревью** ([отчёт](../reviews/T-346-review.md)): 0 blocker / 0 major / 2 minor. F-2 закрыт тестом `unavailable history reports failure for lookups and reset` (GitVersioningTest 19/0). F-1 (смерть в `create()` с оставшимся `objects/` + `HEAD.lock` → экземпляр «corrupt» до сброса): решение — не менять; окно одноразовое, восстановление через «Сбросить историю» есть, поведение при повреждённом репозитории не трогаем (запрет задачи). Круги: 1. |
