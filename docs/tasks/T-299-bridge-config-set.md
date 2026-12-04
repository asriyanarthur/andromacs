# T-299: мост v8 — config/set применяет org-tags-exclude-from-inheritance (S-054 FR-4/FR-6/FR-8)

- **ID:** T-299
- **Статус:** `todo`
- **Milestone:** M73
- **Связь со спецификацией:** [S-054](../specs/S-054-tags-exclude-from-inheritance.md) FR-4, FR-6, FR-8
- **Обоснование выбора движка:** `Emacs-sidecar` — setq org-переменной внутри
  моста; наследование тегов вычисляет org при `org-map-entries` (ADR-0018, R-ENGINE).

## Контекст

Мост (`app/src/main/assets/emacs/andromacs-bridge.el`, версия 7) выполняет
MATCH штатным `org-map-entries`; `org-tags-exclude-from-inheritance` сейчас
не задаётся — действует дефолт org `("ARCHIVE")`. Диспетчер —
`andromacs-bridge--dispatch` (строка 1251). JSON-массивы приходят вектором
(`json-parse-string :array-type 'array`, строка 1310). Self-test —
`emacs/tests/andromacs-bridge-self-test.el` (хелперы `ast--result`,
`ast--outline-lines`, `ast--error-code`), запускается
`scripts/emacs-bridge-selftest.sh` на устройстве/эмуляторе со встроенным
Emacs (прецедент T-258).

## Описание работы

1. Мост:
   - `andromacs-bridge-version` → `"8"` + строка в docstring-истории
     («8 = config/set: org-tags-exclude-from-inheritance (S-054, T-299)»);
   - обработчик `andromacs-bridge--config-set (params)`:
     - достать `tagsExcludeFromInheritance` (alist-get); не вектор/список →
       `andromacs-bridge-invalid-params`; каждый элемент — строка, matching
       org-tag-re (`"\\`[[:alnum:]_@#%]+\\'"`), иначе -32602;
     - `(andromacs-bridge--org)` затем
       `(setq org-tags-exclude-from-inheritance (append tags nil))`;
     - ответ `(list :ok t)`;
   - ветка диспетчера `((string= method "config/set") …)` — рядом с
     `outline/query`; комментарий в шапке Methods.
2. Фикстура NEW `emacs/tests/fixtures/tags-inherit.org` (bridge-only; НЕ в
   `test-fixtures/org/` — там скан Rust golden-тестов):

   ```org
   * Archived parent :ARCHIVE:project:
   ** Child one
   ** Child two :project:
   * Plain parent :work:
   ** Plain child
   ```

   Без TODO-ключей и дат. Строки 0-based: 0/1/2/3/4.
3. Self-test — новый блок после «outline/query match expressions»:
   - дефолт: `+ARCHIVE` → `(0)`; `+project` → `(0 1 2)`; `+work` → `(3 4)`;
     `-ARCHIVE` → `(1 2 3 4)` (дети архивного родителя тег «не видят»);
   - `config/set {"tagsExcludeFromInheritance":["ARCHIVE","project"]}` →
     `(:ok t)`; `+project` → `(0 2)` (Child one без локального тега отпал);
   - `config/set {"tagsExcludeFromInheritance":[]}` → `+ARCHIVE` → `(0 1 2)`;
   - ошибки: params без ключа / не-массив / элемент не строка / `"bad:tag"`
     → `-32602`;
   - в конце блока восстановить дефолт `config/set ["ARCHIVE"]`.
4. `scripts/emacs-bridge-selftest.sh`: добавить `tags-inherit.org` в список
   обязательных файлов (строки 47–52) и в `cp`-строки (88–98).

## Acceptance criteria

- AC-1: `hello`/`status` сообщают bridge 8; существующие self-test-кейсы
  зелёные без изменений ожиданий.
- AC-2: новые кейсы AC из спеки (TC-3) зелёные: дефолт, свой список, пустой
  список, `-ARCHIVE`, ошибки -32602.
- AC-3: `config/set` идемпотентен; повторный вызов с тем же списком — `(:ok t)`.
- AC-4: wire-форматы существующих методов не изменились; entry-limit/бюджеты
  не тронуты.

## Definition of done

- AC выполнены; self-test зелёный; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл (статус/история/круги+модель).
- Коммит `feat(emacs): bridge v8 config/set — org-tags-exclude-from-inheritance (S-054, T-299)`.
- M-задача: независимое ревью R-REVIEW-IND до закрытия M73 (организует primary).

## Dogfood-чек-лист

Не применимо (мост без UI; деплой — T-301).

## Необходимые тесты

- elisp self-test (устройство/эмулятор): кейсы выше.
- JVM-тесты не затрагиваются (мост — elisp).

## Проверки

- Эмулятор + установленный debug-APK (`:app:assembleDebug`, `adb install -r`),
  bundled-данные распакованы (движок включён хотя бы раз — иначе скрипт
  честно откажет). Затем: `./scripts/emacs-bridge-selftest.sh`.
- `. scripts/env.sh` для JDK/SDK/adb.
- НЕ запускать: полный Maestro-сьют, check-90 (быстрый режим).

## Риски

- Имя ключа расходится с T-298 → канон `tagsExcludeFromInheritance` (S-054 FR-4).
- setq до загрузки org → обработчик сначала вызывает `andromacs-bridge--org`.
- Фикстура в `test-fixtures/org/` сломала бы Rust golden-скан → только
  `emacs/tests/fixtures/`.

## Зависимости

- От: T-298 (имя метода/ключа). На: T-300 (проводка), T-301 (гейт).

## Оценка сложности

M (≤ 1 дня: обработчик + self-test + фикстура + скрипт).

## Затронутые файлы

- `app/src/main/assets/emacs/andromacs-bridge.el`
- `emacs/tests/andromacs-bridge-self-test.el`
- `emacs/tests/fixtures/tags-inherit.org` (NEW)
- `scripts/emacs-bridge-selftest.sh`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-04 | Создано (S-054 accepted; исполнитель — deepseek 4.1 flash, selectel) |
