# T-345: JGit — осиротевший index.lock после смерти процесса + честный perf-outcome коммита

- **ID:** T-345
- **Статус:** `done`
- **Milestone / связь:** сопровождение / дефект найден в [T-339](T-339-maestro-drift-flows.md) (полный Maestro 2026-12-08 23:37, флоу 95); [S-035](../specs/S-035-git-version-history.md) FR-B/FR-C, [ADR-0022](../adr/0022-jgit-history-layer.md)
- **Движок:** `не применимо` (git-слой, JGit)

## Контекст (проверенные факты)

Полный Maestro-прогон `out/20261208-233740`: флоу 95 упал — в истории версий
ровно ОДИН коммит "sync" (исходный снимок 23:38) вместо двух. Диагностика:

- `diagnostics.logcat`: два `git.error operation=commit
  reason=JGitInternalException: Exception caught during execution of add
  command` (00:13:54 — синк флоу 95; 00:14:14 — стартовый синк следующего
  флоу, другой pid);
- на устройстве: `files/git/primary_Documents_org-e2e-…/index.lock` —
  **осиротевший пустой lock-файл**, mtime 00:06:53 (момент старта флоу 95:
  `launchApp` убил процесс во время коммита предыдущего флоу — дебаунс/flush);
- JGit `AddCommand` не может захватить DirCache → каждый последующий коммит
  падает **навсегда** (до reset истории);
- сопутствующий дефект: `perf.git.commit outcome=success` при фактическом
  отказе — `measureSuspend` считает успехом любой нормальный возврат, а
  `commitAll` возвращает `CommitResult.Failed` без исключения (FR-H).

В гейте T-337 (холодный эмулятор) git.error не было — дефект латентный,
воспроизводится при смерти процесса во время коммита.

## Файлы

- `core/git/src/main/java/com/example/andromacs/core/git/JGitHistory.kt` —
  восстановление осиротевшего `index.lock` в начале `commitAll`;
- `core/logging/src/main/java/com/example/andromacs/core/logging/EventLog.kt`
  + `app/src/main/java/com/example/andromacs/core/logging/AppLog.kt` —
  опциональный маппер `outcomeOf: (T) -> TimingOutcome` в `measureSuspend`
  (дефолт SUCCESS — обратная совместимость);
- `app/src/main/java/com/example/andromacs/core/git/GitVersioning.kt` —
  `runCommit`: Failed/Corrupt → `TimingOutcome.FAILURE`;
- тесты: `core/git/src/test/.../JGitHistoryTest.kt` (новый тест),
  `app/src/test/.../GitVersioningTest.kt` (outcome), тест EventLog (маппер);
- запрещено: протокол записи S-016 §11, поведение reset/истории, другие
  операции JGit, продукт вне списка.

## Контракт фикса

1. **Stale lock:** вызовы JGitHistory сериализованы вызывающим (док класса,
   gitMutex в GitVersioning) — на старте `commitAll` живого lock в этом
   процессе быть не может; любой `index.lock` на диске — осиротевший
   (смерть процесса mid-commit) и удаляется перед `add`. Одна строка
   `Files.deleteIfExists(gitDir/index.lock)` + комментарий с обоснованием.
2. **Perf-outcome:** `measureSuspend` получает опциональный `outcomeOf`
   (дефолт `{ SUCCESS }`); `runCommit` маппит Failed/Corrupt → FAILURE.
   Cancellation → COALESCED как раньше. `git.error`-журнал не меняется.

## AC

- AC-1: JVM-тест core:git: коммит → искусственный `index.lock` (имитация
  смерти процесса) → второй коммит **успешен** (Committed), lock удалён,
  история содержит оба коммита. Красный на старом коде (мутационный контроль).
- AC-2: тест GitVersioning: fake history возвращает Failed →
  `perf.git.commit` пишется с outcome=failure (и git.error как раньше);
  Committed/NothingToCommit → success. Тест EventLog: маппер вызывается,
  дефолт совместим.
- AC-3: Maestro `--only 00,95` зелёный на headless; полный сьют — в T-339.
- AC-4: `check.sh` SUCCESS; затронутые unit-модули зелёные; продукт вне
  списка не изменён.

## Проверки

```bash
. scripts/env.sh
./gradlew :core:git:test :core:logging:test :app:testDebugUnitTest
./scripts/check.sh
.maestro/run.sh --only 00,95 --keep-emulator
```

## Dogfood

Чек-лист владельца (сборка `a21705f`, история версий S-035):

1. Настройки → включить историю версий (если выключена); открыть любой
   `.org`, поправить, сохранить → экран «Файлы» → «Обновить» → M-x →
   «История версий»: **новый коммит "sync" в списке** (сверху).
2. Просмотр старой версии → «Восстановить эту версию» → подтверждение:
   текст файла вернулся (как раньше).
3. **Восстановление после смерти процесса:** поправить файл → сохранить →
   сразу смахнуть приложение из недавних (или «Остановить» в настройках
   Android) → открыть снова → «Файлы» → «Обновить» → история версий:
   коммит проходит, новых ошибок нет (раньше история «замирала» навсегда).
4. Диагностика → журнал: `perf.git.commit` после успешного коммита —
   `outcome=success`; при отказе (если случится) — `outcome=failure` +
   строка `git.error` (раньше отказ выглядел как success).
5. Обычная работа не изменилась: повестка, редактор, клавиши — как в
   предыдущей сборке (фикс трогает только git-слой).

Подтверждение — по пунктам; при любом расхождении — «Скопировать» в
диагностике и прислать текст.

## Запреты

- Не менять семантику commitAll/reset/history (только восстановление lock);
  не трогать wire-контракты; не ослаблять FR-H (исключения наверх не бросать).

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по итогам полного Maestro в T-339: root-cause подтверждён (index.lock на устройстве + git.error в logcat). Круги: 0. |
| 2026-12-09 | **Реализовано.** JGitHistory.commitAll: `recoverStaleIndexLock` (удаление осиротевшего index.lock перед add; обоснование — сериализация вызывающим, док класса). EventLog.measureSuspend + фасад AppLog: опциональный `outcomeOf: (T) -> TimingOutcome` (дефолт SUCCESS, обратная совместимость — все существующие вызовы с trailing lambda не меняются). GitVersioning.runCommit: Failed/Corrupt → FAILURE. Тесты: JGitHistoryTest +1 (13/0), EventLogTest +1 (16/0), GitVersioningTest +1 (10/0, плюс SUCCESS-ассерт в debounce-тесте). **Мутационный контроль**: без recoverStaleIndexLock новый тест падает (JGitHistoryTest.kt:278), с фиксом — зелёный. check.sh SUCCESS. Maestro `--only 00,95` — в прогоне. Круги: 1; qwen4-max. |
| 2026-12-09 | **Закрыто.** `--only 00,95` — 2/2 (95: 55 с, коммит после правки в истории); полный Maestro **43/43** (T-339, `out/20261209-002517`). Коммит fd8f0b3. Деплой с dogfood — после коммита T-339 (чистое дерево). Круги: 1; qwen4-max. |
| 2026-12-09 | **Dogfood подтверждён владельцем** («T-345 подтверждаю», 2026-12-09): фикс index.lock и честный perf-outcome приняты по чек-листу; деплой `82a2a65` в папке тестирования — актуальная сборка. Задача закрыта, долг подтверждения погашен. |
