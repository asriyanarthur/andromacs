# HANDOFF — точка возобновления (2026-12-06, M79/M80 ещё не начаты)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файл задачи.
> Удалить файл после того, как задача M79/M80 сдвинется с места (или
> переписать актуальным состоянием).

## Где мы

- `main` = `origin/main` = `176662f`, 706 коммитов, рабочее дерево чистое.
- Римоут: `git@github.com:asriyanarthur/andromacs.git` (SSH, ключ
  `~/.ssh/pytralinux.ppk`; в репозитории — `core.sshCommand`, локальная
  настройка, в git не коммитится).
- M76/M77/M78 закрыты (архив); M79/M80 — спеки и задачи созданы, **код не
  начат**.

## Что читать перед кодом

1. [docs/15-agent-workflow.md](15-agent-workflow.md) — правила (R-TASK,
   R-REVIEW-IND, R-DEPLOY, R-DISCIPLINE, R-MODEL).
2. [S-058](specs/S-058-emacs-keys-all-modes.md) / [S-059](specs/S-059-mark-copy-yank.md)
   — принятые спеки (решения владельца).
3. Task-файлы T-310…T-316 — контракты и AC.
4. [P-003](proposals/P-003-emacs-keys-all-modes.md) / [P-004](proposals/P-004-mark-copy-yank.md)
   — откуда решения (в т.ч. «кнопки» = клавиши, не экранные кнопки).

## План (порядок — можно менять по решению владельца)

M80 (не зависит от M79):
1. **T-314** — kill-ring + mark/region в редакторе (`C-SPC`, `M-w`, `C-y`,
   `M-y`), `EmacsKeys`, M-x-запасной вход. Начать с JVM `KillRing`/`Regions`,
   затем editor screen.
2. **T-315** — общий `ListCursor` из повестки + выделение строк в outline/
   occur/clocktable/search + `M-w`.
3. **T-316** — read-only point/mark в просмотре версии.

M79 (нужен для «все режимы»):
4. **T-310** — `EmacsScreenKey` + focusable/IME-хост + `M-x` (7 режимов,
   `MxMode.SEARCH`/`VERSION`).
5. **T-311** — `C-v`/`M-v` (страницы) везде.
6. **T-312** — isearch везде (панель повестки, мини-панель версии).
7. **T-313** — `M-s o`.

Рекомендация: сначала M80 (T-314), т.к. он самодостаточен; либо M79 первым,
если хотите сначала клавиатурный слой.

## Текущий статус в документах

- Все T-310…T-316 помечены `in-progress`, но фактически `todo` — поправить
  при старте (поставить `todo`, затем `in-progress` на первой задаче).
- STATE/BACKLOG уже перечисляют задачи; после каждой задачи — обновлять.

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM-тесты: `./gradlew :app:testDebugUnitTest --tests "*...*"` и
  `:core:editor:test`.
- Instrumented: `./gradlew :app:connectedDebugAndroidTest ...` (эмулятор,
  среда; Maestro 109 требует Emacs-движок — известное environmental-падение).
- Деплой (по R-DEPLOY) — после коммита: `:app:assembleDebug`, `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/`, shasum, строка в
  [реестр](history/deployments.md).
- Деплой-файл: `andromacs-app-debug-arm64-v8a.apk` (одно имя на весь проект).
- Push: `git push` (pre-push теперь активен — прогоняет `check.sh`).
