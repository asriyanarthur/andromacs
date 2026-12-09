# T-350: Emacs всегда включён — чистка документации

- **ID:** T-350
- **Статус:** `done` (чистка выполнена 2026-12-09; AC-1…AC-4 ниже)
- **Milestone / связь:** M82 / [S-063](../specs/S-063-emacs-always-on.md) FR-8 (S-063 AC-5);
  [P-008](../proposals/P-008-emacs-always-on.md) §5; [ADR-0024](../adr/0024-emacs-mandatory-and-always-on.md)
- **Движок (R-ENGINE):** `не применимо`

## Цель

Ни в одном документе настройка выключения Emacs не подаётся как существующая.
Emacs описан как обязательный и всегда включённый.

## Правило чистки (P-008 §5)

1. **Живые документы** (`README.md`, docs/00, 03, 05, 06, 07, 09): переписываются —
   настройка выключения нигде не подаётся как существующая.
2. **Исторические записи** (архивы, закрытые задачи, ревью, прошлые записи
   `CHANGELOG.md`, правимые ADR 0012/0017/0018 и спеки S-008, S-009, S-010,
   S-015, S-016, S-035, S-050, S-054): формулировки, описывающие настройку
   как доступную, переписываются; в файле — пометка
   «ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008)».
   Факты о том, что было сделано тогда, сохраняются в форме «(убрано в P-008)».
3. **Упоминания ADR-0005 текстом** (файл удалён 2026-12-09): переписываются на
   ADR-0024 либо на пометку «файл удалён; решение отменено».
4. **Комментарии в коде**, где движок назван опциональным или ADR-0005 подан
   как действующее правило, — на ADR-0024.

Точный список файлов снимается поиском в начале задачи и прикладывается ниже
(таблица «Инвентаризация»); исходные тексты остаются в истории git.

## Инвентаризация (2026-12-09)

Живые документы переписаны (настройка нигде не подана как существующая):
`README.md`, `docs/00-vision.md`, `docs/03-user-stories.md`,
`docs/05-architecture.md`, `docs/06-data-model.md`,
`docs/07-file-access-and-sync.md`, `docs/09-emacs-bridge.md`.
ADR-0012/0017/0018: поправки ADR-0024 дополнены ред. P-008, исторические
пункты помечены «убрано в P-008». Комментарии в коде: 22 правки в 17 файлах
(`ADR-0005` → ADR-0024/ADR-0017 §4; «engine off/disabled» → «unavailable»;
строка-обоснование `EngineChoice.REASON_MODEL_V1` без снятого критерия).
`CHANGELOG.md`: запись пакета (≤3 строк) + пометка об исторических упоминаниях.

Исторические файлы получили пометку «ред. 2026-12-09: настройка выключения
Emacs убрана (ADR-0024, P-008)»; упоминания ключей/ADR-0005 в них — исторические:

- **Закрытые задачи (docs/tasks) — 39:** `docs/tasks/T-046-emacs-feature-flag.md`, `docs/tasks/T-047-emacs-settings.md`, `docs/tasks/T-048-emacs-agenda-build.md`, `docs/tasks/T-049-emacs-mirror-revisions.md`, `docs/tasks/T-050-refile.md`, `docs/tasks/T-051-properties.md`, `docs/tasks/T-052-clocking.md`, `docs/tasks/T-053-links.md`, `docs/tasks/T-055-agenda-filters.md`, `docs/tasks/T-056-m9-close.md`, `docs/tasks/T-061-bundled-emacs-e2e.md`, `docs/tasks/T-063-oq016-limits.md`, `docs/tasks/T-066-outline-query-ui.md`, `docs/tasks/T-068-close-m11.md`, `docs/tasks/T-070-narrowing-ui.md`, `docs/tasks/T-088-emacs-sidecar-replacement.md`, `docs/tasks/T-092-outline-query-parity.md`, `docs/tasks/T-094-emacs-capture.md`, `docs/tasks/T-095-emacs-refile.md`, `docs/tasks/T-096-emacs-export.md`, `docs/tasks/T-097-m51-gate-close.md`, `docs/tasks/T-100-outline-focus-anchor.md`, `docs/tasks/T-112-pure-search-and-filter-logic.md`, `docs/tasks/T-113-content-search-and-modes.md`, `docs/tasks/T-114-file-drawer.md`, `docs/tasks/T-122-agenda-home-policy.md`, `docs/tasks/T-193-git-autocommit-wiring.md`, `docs/tasks/T-233-maestro-gate-fixes.md`, `docs/tasks/T-251-font-size-setting.md`, `docs/tasks/T-258-org-clocktable.md`, `docs/tasks/T-279-truncate-settings-command.md`, `docs/tasks/T-280-truncate-render-a11y.md`, `docs/tasks/T-281-truncate-outline.md`, `docs/tasks/T-288-agenda-layout-cursor.md`, `docs/tasks/T-299-bridge-config-set.md`, `docs/tasks/T-300-tags-exclude-settings.md`, `docs/tasks/T-301-m73-gate-deploy.md`, `docs/tasks/T-304-agenda-week-emacs-output.md`, `docs/tasks/T-350-emacs-always-on-docs.md`
- **Архив milestone — 6:** `docs/history/milestones/M07.md`, `docs/history/milestones/M08.md`, `docs/history/milestones/M10.md`, `docs/history/milestones/M11.md`, `docs/history/milestones/M15.md`, `docs/history/milestones/M28.md`
- **Спеки (исторические) — 17:** `docs/specs/S-009-advanced-org-features.md`, `docs/specs/S-010-bundled-emacs-engine.md`, `docs/specs/S-011-engine-semantic-methods.md`, `docs/specs/S-015-rust-parser-core.md`, `docs/specs/S-016-emacs-sidecar-for-unsupported-org-semantics.md`, `docs/specs/S-017-narrowing-in-editor.md`, `docs/specs/S-020-file-drawer-and-regex-search.md`, `docs/specs/S-030-org-faces-and-highlighting.md`, `docs/specs/S-035-git-version-history.md`, `docs/specs/S-039-fullscreen-agenda-right-panel-time.md`, `docs/specs/S-041-occur-and-buffer-list.md`, `docs/specs/S-044-replace-buffer-project.md`, `docs/specs/S-045-org-clocktable.md`, `docs/specs/S-047-emacs-cursor-keys.md`, `docs/specs/S-048-toggle-truncate-lines.md`, `docs/specs/S-054-tags-exclude-from-inheritance.md`, `docs/specs/S-055-agenda-week-emacs-output.md`
- **Прочая история — 3:** `docs/history/OPEN-QUESTIONS-archive.md`, `docs/history/STATE-archive.md`, `docs/history/process-notes.md`
- **ADR — 3:** `docs/adr/0010-no-network-in-mvp.md`, `docs/adr/0016-rust-parser-core.md`, `docs/adr/0023-engine-computes-app-writes.md`
- **Живые реестры и CHANGELOG — 4:** `CHANGELOG.md`, `docs/02-non-goals.md`, `docs/DECISIONS.md`, `docs/OPEN-QUESTIONS.md`

## Поиски (контроль AC-1, AC-2)

```bash
# настройка выключения
grep -rnE 'emacs_engine_enabled|emacs_engine_command|emacs-enabled|emacsEngineEnabled|emacsEngineCommand' --include='*.md' --include='*.kt' . | grep -v '/build/'
# тексты про включение движка
grep -rnE 'включите (его|движок)|включить (Emacs-)?движок|движок (выключен|отключен)' --include='*.md' --include='*.kt' --include='*.xml' --include='*.yaml' . | grep -v '/build/'
# ADR-0005
grep -rnE 'ADR-0005' . | grep -v '/build/'
```

Совпадения допустимы только в пометках об удалении, в ADR-0024, P-008, S-063
и в задачах пакета (они описывают удаление).

## AC

- AC-1 (S-063 AC-5): поиск по документам не находит настройку выключения вне
  пометок об удалении: каждый файл с упоминаниями ключей/ADR-0005 либо
  переписан (живые документы), либо несёт пометку «ред. 2026-12-09 … убрана»
  (исторические); список — в «Инвентаризации». В коде (`app/src`, `core`)
  `ADR-0005` не встречается.
- AC-2: `scripts/docs-lint.sh` — SUCCESS (битых ссылок нет).
- AC-3: `CHANGELOG.md` — запись ≤3 строк о пакете (что изменилось для
  пользователя, ссылка на S-063); прошлые записи с настройкой переписаны по
  правилу.
- AC-4: комментарии в коде не называют движок опциональным; сборка зелёная
  (`./scripts/check.sh`), если правились комментарии в `.kt`.

## Запреты

- Не удалять исторические факты (что и когда было сделано) — только
  переписывать формулировки, подающие настройку как существующую.
- Не трогать ADR-0024, P-008, S-063 и задачи пакета (кроме орфографии).

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-063 (R-TASK). Круги: 0. |
| 2026-12-09 | **Выполнено** (primary, glm-5.4): 7 живых документов переписаны; 3 ADR дополнены; 22 правки комментариев в 17 файлах кода; 71 исторический файл получил пометку; запись пакета в CHANGELOG. Контроль: `grep -rlE 'emacs_engine_enabled|emacs_engine_command|emacs-enabled|emacsEngineEnabled|emacsEngineCommand|ADR-0005' docs README.md CHANGELOG.md` — все совпадения в файлах с пометкой либо в переписанных живых документах/документах пакета; в `.kt` — 0. `docs-lint` SUCCESS. Круги: 1. |
