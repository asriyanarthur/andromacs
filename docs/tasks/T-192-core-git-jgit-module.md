# T-192: `:core:git` — JGit-модуль истории версий

- **ID:** T-192
- **Статус:** `done` (2026-11-15; check.sh SUCCESS — `:core:git` 12 тестов,
  всего JVM 1808/0 + `:app` 894; JGit 6.10.1.202505221210-r + slf4j-nop
  1.7.36; отклонения: pruneIndex сверх info/exclude + дельта через
  `status()` — отражены в S-035 FR-A/ADR-0022)
- **Milestone:** M42
- **Связь со спецификацией:** S-035 (FR-A, TC-1, AC-1, AC-5), ADR-0022

## Контекст

Владельцу нужна git-история org-файлов на устройстве (S-035): автокоммит при
сохранении и после синка зеркала, экран версий, восстановление. Репозиторий
живёт на приватном зеркале: gitdir `filesDir/git/<rootDir>` отдельно от
worktree `filesDir/mirror/<rootDir>` (ADR-0022 — orphan-cleanup зеркала
удаляет всё, кроме `state.tsv` и `.conflict-backups/`, поэтому `.git` внутри
зеркала нельзя). Эта задача — только чистый JVM-модуль с JGit-обёрткой и её
тесты; никакой Android-проводки и UI (это T-193/T-194).

Спека: `docs/specs/S-035-git-version-history.md` (FR-A, TC-1). Решение:
`docs/adr/0022-jgit-history-layer.md`.

## Описание работы

1. **Зависимости** — `gradle/libs.versions.toml`:
   - `[versions]`: `jgit = "6.10.x"` — последняя доступная 6.x на Maven
     Central (проверить; **не 7.x** — JGit 7 требует Java 17 runtime API
     (например `HexFormat`), которых нет на Android API 26 без desugaring);
     `slf4j = "<версия, совпадающая с транзитивным slf4j-api JGit>"` (6.x —
     линия 1.7.x).
   - `[libraries]`: `jgit = { group = "org.eclipse.jgit", name = "org.eclipse.jgit", version.ref = "jgit" }`,
     `slf4j-nop = { group = "org.slf4j", name = "slf4j-nop", version.ref = "slf4j" }`.
2. **Модуль** — `settings.gradle.kts`: добавить `include(":core:git")`
   (рядом с `:core:io`…`:core:logging`, строки 25–30). Создать
   `core/git/build.gradle.kts` по образцу `core/io/build.gradle.kts`
   (kotlin.jvm plugin, toolchain 17, jvmTarget 17):
   - `api(libs.jgit)` (или implementation + api-интерфейсы — на усмотрение,
     но `:app` в T-193 не должен зависеть от jgit напрямую);
   - `runtimeOnly(libs.slf4j.nop)`;
   - `testImplementation(libs.kotlin.test.junit)`.
3. **API** — пакет `com.example.andromacs.core.git`, файлы в
   `core/git/src/main/java/...`:
   - `data class CommitInfo(val hash: String, val shortHash: String, val timeMillis: Long, val message: String)`
   - `sealed interface CommitResult` — `Committed(hash: String, changed: List<String>)`,
     `NothingToCommit`, `Corrupt(message: String)`, `Failed(message: String)`
   - `sealed interface HistoryResult` / `ContentResult` — по тому же
     принципу (успех / `Corrupt` / `Failed`); рабочих исключений наружу не
     бросать (всё ловить, JGit-исключения → `Failed`/`Corrupt`;
     `Corrupt` — когда репозиторий не открывается/повреждён).
   - `interface GitHistory : AutoCloseable` с методами:
     `commitAll(message: String): CommitResult`;
     `history(relativePath: String, limit: Int): HistoryResult` (список
     `CommitInfo`, новые первыми, только коммиты, затрагивающие
     `relativePath`);
     `content(relativePath: String, commitHash: String): ContentResult`
     (байты файла в этом коммите; файла нет в коммите → отдельный
     `Missing`-вариант, не ошибка);
     `reset(): CommitResult` (удалить gitdir, пересоздать репозиторий,
     базовый коммит `init: baseline`).
   - `object JGitHistory` (или class) — фабрика
     `open(gitDir: java.nio.file.Path, workTree: java.nio.file.Path): GitHistory`:
     - репозитория нет → `FileRepositoryBuilder().setGitDir(...).setWorkTree(...).build()`
       + `repo.create()`; есть → открыть; при `RepositoryNotFoundException`/
       повреждении — вернуть `Corrupt`-обёртку (методы которой возвращают
       `Corrupt`, а `reset()` пересоздаёт);
     - записать в config репо `user.name=Andromacs`, `user.email=andromacs@localhost`;
     - записать `<gitDir>/info/exclude` (создать каталог `info` при нужде),
       содержимое ровно:
       ```
       *
       !*/
       !*.org
       ```
       (игнорировать всё, кроме `.org`; каталоги не игнорировать, чтобы
       git спускался в подкаталоги). Перезаписывать exclude при каждом
       open (идемпотентность);
     - `commitAll`: стейдж нового/изменённого — `git.add().addFilepattern(".")`,
       удалений — `git.add().addFilepattern(".").setUpdate(true)`; затем
       `git.commit().setMessage(message).setAllowEmpty(false)`; если
       индекс пуст (нет дельты) — `NothingToCommit` без создания коммита;
       вернуть hash + список изменённых путей (из DiffFormatter или
       `RevCommit` vs parent);
     - `history`: `git.log().addPath(relativePath).call()`, limit — через
       `setMaxCount(limit)`; `shortHash` = первые 7 символов;
     - `content`: `RevWalk` по hash → `TreeWalk`/`TreeFilter.PathFilter` →
       `objectLoader.bytes`;
     - все методы — под внутренней синхронизацией не нужны (внешний
       `gitMutex` в T-193), но `open` идемпотентен.
4. **Тесты** — `core/git/src/test/java/.../JGitHistoryTest.kt` (настоящий
   JGit, `Files.createTempDirectory("andromacs-git-test")`, как в
   `core/io/.../FileFingerprintTest.kt:69`). Покрыть TC-1 спеки минимумом
   10 тестов:
   - open создаёт репо + `info/exclude` с нужным содержимым; повторный open
     не ломает;
   - commitAll стейджит `.org` в корне и во вложенных каталогах;
   - commitAll НЕ стейджит: `state.tsv`, `.conflict-backups/foo.org`,
     `.notes.org.tmp-123`, `image.png`;
   - повторный commitAll без изменений → `NothingToCommit`, HEAD не
     сдвинулся;
   - изменение файла → `Committed`, changed содержит путь;
   - удаление `.org` → фиксируется коммитом;
   - history: порядок (новые первыми), limit, фильтр по пути (коммиты
     другого файла не попадают);
   - content: байты старой версии после изменения; `Missing` для файла,
     которого в коммите нет;
   - reset: история очищается, текущее состояние worktree становится
     базовым коммитом;
   - повреждение (например удалить `objects/` или записать мусор в HEAD) →
     методы возвращают `Corrupt`, не бросают; `reset()` восстанавливает.
5. **check.sh** — в `scripts/check.sh` в JVM-only список (строки ~167–168,
   ветка «без SDK») добавить `:core:git:test` (и в echo-строку списка).

## Acceptance criteria

- AC-1: `:core:git` собирается; `include(":core:git")` в settings; зависимости
  только JGit 6.x + slf4j-nop (+ kotlin-test в test).
- AC-2: `./scripts/check.sh` — SUCCESS (с SDK: test+lint+assembleDebug; новый
  модуль не ломает существующие).
- AC-3: ≥10 JVM-тестов `:core:git` зелёные, покрывают TC-1 целиком, включая
  исключения метаданных зеркала (AC-5 спеки) и `Corrupt`-путь.
- AC-4: JGit 7.x НЕ используется; версия slf4j-nop совпадает с транзитивным
  slf4j-api (нет warning'а о несовпадении в выводе тестов).
- AC-5: публичный API не ссылается на Android-классы (модуль чистый JVM,
  ADR-0009).

## Definition of done

- AC выполнены; `./scripts/check.sh` зелёный.
- CHANGELOG.md обновлён (новая возможность — модуль `:core:git`).
- **НЕ редактировать** `docs/STATE.md`, `docs/BACKLOG.md`, `docs/tasks/*`,
  `docs/specs/*` — это зона primary (статус задачи обновит primary).
- Коммиты — Conventional Commits: `feat(git): …` — **но `git commit` не
  выполнять**: коммитит primary после ревью (рабочее дерево оставить с
  изменениями).

## Необходимые тесты

- JVM unit (`:core:git`) — список в п.4; запуск:
  `cd /Users/asriyanarthur/andromacs && JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/check.sh`
  (или точечно `./gradlew :core:git:test` с теми же переменными окружения).

## Риски

- JGit 6.x использует Java 11 API (`List.of`, `String.repeat`) → на Android
  закрывается D8 backporting (проверка на устройстве — T-195); в JVM-модуле
  риска нет. Митигация: при dex-ошибках в T-193/T-195 — даунгрейд на 5.13.x
  (OQ-S035-5), API-обёртка от этого не меняется.
- slf4j без связки печатает warning → добавлен `slf4j-nop`.
- `TreeWalk`/`RevWalk` требуют закрытия ресурсов → try-with-resources
  (`use {}`), иначе утечки в тестах.

## Зависимости

- От: нет (первая задача M42); на: T-193 (проводка), T-194 (UI).

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `gradle/libs.versions.toml`, `settings.gradle.kts`, `scripts/check.sh`
- `core/git/build.gradle.kts`, `core/git/src/main/java/com/example/andromacs/core/git/*.kt`
- `core/git/src/test/java/com/example/andromacs/core/git/JGitHistoryTest.kt`
- `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary, по S-035/ADR-0022) |
| 2026-11-15 | Реализовано executor'ом: 12 JVM-тестов, check.sh SUCCESS; статус done |
