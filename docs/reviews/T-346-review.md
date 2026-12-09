# Независимое ревью T-346 «честный исход perf-записей git-слоя и восстановление осиротевших замков» (R-REVIEW-IND)

- **Дата:** 2026-12-09
- **Ревьюер:** независимая сессия (свежий контекст; история реализации не запрашивалась)
- **Объект:** коммит `e0403bd` целиком (4 продуктовых/тестовых файла + 3 процессных docs).
- **Вход:** контракт [T-346](../tasks/T-346-git-perf-outcome-reflock.md); основание —
  [ревью P-007](P-007-test-speedup-review.md) m-5/m-6/m-7/набл.3; текущие файлы
  GitVersioning.kt, JGitHistory.kt и их тесты; контекст — GitHistory.kt, EventLog.kt.
- **Метод:** статический разбор diff и текущих файлов; трассировка всех путей
  публичных результатов до/после; сверка инвентаря замков с исходниками JGit
  6.10.1 (RefDirectory, RefDirectoryUpdate, ReflogWriter, FileRepository —
  fetched с тега `v6.10.1.202505221210-r`). Сборки/прогоны не выполнялись
  (read-only; в дереве параллельная правка T-347 — по условию ревью).

## Вердикт (кратко)

**0 blocker / 0 major / 2 minor.** Контракт выполнен: AC-1 (репродьюсеры
действительно красные до фикса — подтверждено по коду), AC-2 (различение
«пропуск по замыслу» / «ошибка настроек/открытия» корректно, публичные
результаты не изменились ни на одном пути), m-7 закрыт для всех замков,
которые реально оставляют операции приложения. Запреты соблюдены.
**Задачу можно считать закрытой**; minor'ы — follow-up / на усмотрение primary.

---

## Соответствие контракту

- **AC-1.** Мутационный контроль оценён по коду тестов (Gradle не запускался).
  Красные до фикса подтверждаются для всех 9 заявленных:
  - `JGitHistoryTest` (3): ref-lock → старый `recoverStaleIndexLock` удалял только
    `index.lock`, `git.commit()` падал `LockFailedException` → `Failed` (тест ждёт
    `Committed`); `config.lock` → `FileBasedConfig.save()` не берёт замок →
    `open` рождал «corrupt» (тест ждёт `Success`); `HEAD.lock` → `create()` не
    пишет HEAD (возврат `link()` в `FileRepository.create` игнорируется) →
    `verify` бросает → «corrupt» (тест ждёт HEAD).
  - `GitVersioningTest` (6): reset/history/content без `outcomeOf` → SUCCESS при
    `Failed`/`Corrupt`; реальный путь — `historyTimings[0]` (corrupt lookup) был
    SUCCESS; ошибка открытия и нечитаемые настройки → `null` → старый маппер
    `else -> SUCCESS`. Тесты «history off → SUCCESS» и «Missing → SUCCESS» —
    защитные (зелёные и до фикса), это корректно: они фиксируют решение AC-2.
  - Ослабленных/пустых проверок нет: ассерты точечные (outcome, trigger/operation,
    наличие и operation строки `git.error`, точные последовательности outcome на
    реальном пути). Запрет «не менять семантику commitAll/reset/history», FR-H и
    S-016 §11 соблюдён; `EventLog` не тронут; продукт вне списка файлов не менялся
    (docs-файлы коммита — процессные: BACKLOG, task, testing-flaky).
- **AC-2.** `CommitAttempt`/`HistoryLookup` различают: пропуск по замыслу
  (`Off`: history/mirror off, нет папки, нет зеркала, нечитаемый rootId) →
  `Unavailable(failed=false)` → SUCCESS без `git.error`; ошибка настроек
  (`readSettings() == null`, строка `git.error operation=settings` уже есть) и
  ошибка открытия (`historyFactory` бросил, `git.error operation=open`) →
  `Unavailable(failed=true)` → FAILURE. Публичный результат `null` сохранён.
  `commitNowSync` при нечитаемых настройках не доходит до попытки (записи нет) —
  как и зафиксировано в контракте. Мапперы тотальны (sealed `when` без else),
  бросить не могут; cancellation → COALESCED не тронут.
- **AC-3.** `check.sh` SUCCESS и Maestro `--only 00,95` 2/2 заявлены в task-файле
  (прогон `--no-build` на APK из исходников задачи); ревьюер независимо не
  перепроверял (read-only + несобираемое дерево из-за T-347). Деплой/dogfood
  отложен к T-347 — явное решение в шапке задачи, не дефект.

### Публичные результаты: сверка до/после (регрессий нет)

Все пути `runCommit`/`history`/`content`/`resetHistory`/`commitNowSync`
прослежены попарно: `settings==null`, flags off, rootId/dirName null, зеркало
отсутствует, factory бросил, commitAll бросил/вернул значение, внешний catch —
публичные значения идентичны коду до коммита; изменился только outcome записей
(цель задачи). Потребители: `VersionHistory`/`GitVersioningHistory` — чистая
делегация; `FileVersionsViewModel` (versions screen, restore/reset) обрабатывает
все sealed-варианты, сигнатуры не менялись — регрессий нет. Поиск использований
`history/content/resetHistory/commitNowSync` в `app/src/main` — только эти два
потребителя + singleton `AppContainer`.

### Безопасность восстановления замков

- **Сериализация подтверждена независимо:** `GitVersioning` — singleton
  (`AppContainer.kt:692`), все операции под `gitMutex`; `JGitHistory` создаётся
  только через `historyFactory` под тем же mutex; `reset()` вызывает `commitAll`
  внутри себя; других вызовов `JGitHistory.open` в продукте нет; multi-process
  отсутствует, gitdir приватный. Живого замка на старте операции быть не может —
  правило «любой `*.lock` осиротевший» безопасно. Удаление замков не трогает
  work-tree и `objects/` — потери данных пользователя нет.
- **Инвентарь замков сверен с исходниками JGit 6.10.1:** `add`/`pruneIndex` →
  `index.lock` (верх gitdir ✓); `commit` → `refs/heads/<branch>.lock` (walk
  `refs/` ✓); `open`/`configure` → `config.lock`, `create()` → `HEAD.lock`
  (верх ✓); `packed-refs.lock` — верх ✓. **Reflog-замков в этой версии нет:**
  `ReflogWriter.log()` пишет append'ом через `FileOutputStream` без `LockFile`
  (проверено по исходнику) — гипотеза о непокрытых `logs/refs/….lock` не
  подтвердилась, `logs/` сканировать не нужно. `tmp_obj_` под `objects/` — не
  замки, не трогаются ✓. IOException восстановления перехватывается:
  `commitAll` → `Failed`, `open` → «corrupt»-экземпляр (FR-H сохранён).
- Граница покрытия: смерть в `create()` между созданием `objects/` и записью
  HEAD восстанавливается не полностью — см. F-1.

---

## Minor

### F-1. Реалистичная смерть в `create()` (HEAD.lock + уже созданный `objects/`) всё ещё рождает «corrupt»; новый тест покрывает невозможное состояние

- **Где:** `core/git/src/main/java/com/example/andromacs/core/git/JGitHistory.kt:307-318`
  (`openRepository`, эвристика `looksLikeRepository = HEAD || objects`);
  тест `core/git/src/test/java/com/example/andromacs/core/git/JGitHistoryTest.kt:327-339`.
- **Суть:** `FileRepository.create()` (JGit 6.10.1, проверено по исходнику)
  создаёт `refs/`, `logs/`, `objects/`, `branches/`, `hooks/` **до** взятия
  `HEAD.lock`. Смерть процесса в этом окне оставляет `objects/` + `HEAD.lock`
  без HEAD. При следующем `open` восстановление удаляет `HEAD.lock`, но
  `looksLikeRepository` истинно по `objects/` → `create()` пропускается →
  `verify()` бросает «HEAD is missing» → экземпляр «corrupt» до ручного сброса.
  Тест `open recovers a HEAD lock left by a death during repository creation`
  создаёт `HEAD.lock` **без** `objects/` — состояние, которое реальная смерть в
  `create()` породить не может; заявленное покрытие «смерти при создании»
  номинально. Комментарий `recoverStaleLocks` («HEAD.lock … death during
  repository creation») обещает больше, чем достигается.
- **Репродьюсер (тест):** `Files.createDirectories(gitDir.resolve("objects"))`;
  `Files.createFile(gitDir.resolve("HEAD.lock"))`; `JGitHistory.open(gitDir, workTree)`;
  `commitAll("save: v1")` → сейчас `Corrupt` («HEAD is missing»), ожидается
  `Committed`. На текущем коде красный; после фикса F-1 — зелёный.
- **Что изменить:** в `openRepository` считать репозиторий требующим создания
  при отсутствии HEAD (в этом состоянии `config` тоже ещё не записан —
  `create()` безопасен), либо явно документировать границу и переименовать
  тест/комментарий. Смягчающие обстоятельства: окно одноразовое на корень
  (миллисекунды при первом включении истории), исход честный (`Corrupt`),
  рабочий путь восстановления есть («Сбросить историю») — потому minor,
  не major.

### F-2. Не покрыт тестами путь «history unavailable» в history/content/resetHistory (outcome изменён SUCCESS→FAILURE)

- **Где:** `app/src/main/java/com/example/andromacs/core/git/GitVersioning.kt:202-203, 228-229, 266-267`
  (ранний возврат `Failed(UNAVAILABLE_MESSAGE)` при lookup `Off`/`Broken`);
  `app/src/test/java/com/example/andromacs/core/git/GitVersioningTest.kt` —
  соответствующих ассертов нет.
- **Суть:** до коммита эти пути писали `outcome=success` (не было `outcomeOf`),
  теперь — `failure` (исход из значения, контракт). Поведение изменено, но не
  закреплено тестом: регрессия ветки (например, возврат к дефолтному мапперу)
  не поймается. Аналогично варианты `Off` в `runCommit` (mirror off, нет папки
  зеркала) покрыты только через `gitHistoryEnabled=false` — сама ветка покрыта,
  но варианты не различаются тестами. Это gap покрытия, не дефект поведения
  (аналог m-6 ревью P-007).
- **Репродьюсер (тест, зелёный сразу):** `gitHistoryEnabled=false`;
  `versioning.history("notes.org")` → `Failed`; ассерт `perf.git.history`
  `outcome=FAILURE`; то же для `content` и `resetHistory` (trigger=reset).
  Дополнительно: `mirrorEnabled=false` / отсутствующая папка зеркала →
  `onSynced` → `perf.git.commit` SUCCESS без `git.error`.
- **Что изменить:** добавить тесты unavailable-путей (3 операции) и хотя бы
  один вариант `Off` кроме `gitHistoryEnabled=false`.

---

## Наблюдения (не дефекты)

1. **Реальный `JGitHistory.open` не бросает** — повреждение возвращается
   «corrupt»-экземпляром, поэтому `HistoryLookup.Broken` достижим только через
   бросивший factory (тестовый fake). Реальный отказ открытия даёт
   `Done(Corrupt)` → FAILURE + `git.error operation=commit` (а не `open`, как
   буквально написано в контракте). Исход честный в обоих случаях; расхождение
   только в атрибуте operation строки журнала — на усмотрение primary, можно
   уточнить формулировку контракта.
2. **Асимметрия «выключено»:** коммит при выключенной истории — SUCCESS
   (пропуск по замыслу), а `history`/`content`/`resetHistory` в том же состоянии
   возвращают `Failed` → FAILURE. Это прямое следствие контракта «исход из
   значения» (публичные результаты различаются: `null` vs `Failed`); versions
   screen опирается на `status()` и не вызывает чтение при DISABLED/UNAVAILABLE.
3. **`.git.lock` в work-tree:** `create()` при gitdir вне work-tree берёт замок
   на файл-указатель `<workTree>/.git` — вне области восстановления (gitdir +
   refs/). Безвреден: повторно не lock'ится (create пропускается), в staging не
   попадает (не `*.org`), при пересборке зеркала удаляется. Покрытия не требует.
4. **Проверки AC-3** приняты по записи task-файла (прогон на APK из исходников
   задачи, `--no-build`); независимый повтор — на следующей чистой точке сборки
   (вместе с деплоем T-347, как и запланировано). Флейк эмулятора задокументирован
   (testing-flaky п.32) — процессно корректно.

## Итог

| Severity | Найдено | Обязательность до закрытия |
|---|---|---|
| blocker | 0 | — |
| major | 0 | — |
| minor | 2 (F-1 граница смерти в create() + номинальный тест; F-2 gap покрытия unavailable-путей) | follow-up / на усмотрение primary |

Фикс минимальный, обоснованный, публичная семантика git-операций сохранена,
FR-H не ослаблен, замки операций приложения покрыты полностью (сверено с
исходниками JGit 6.10.1). **T-346 можно закрывать**; F-1/F-2 — кандидатами в
малый follow-up (или принятие владельцем при закрытии).
