# T-346: Git-слой — честные perf-outcome reset/history/content + восстановление ref-lock'ов (follow-up ревью P-007)

- **ID:** T-346
- **Статус:** `todo`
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
