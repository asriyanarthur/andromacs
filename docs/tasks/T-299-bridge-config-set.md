# T-299: мост v8 — config/set применяет org-tags-exclude-from-inheritance (S-054 FR-4/FR-6/FR-8)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-299
- **Статус:** `done` (2026-12-05; ревью R-REVIEW-IND пройдено —
  [отчёт](../reviews/S-054-review-tags-exclusion.md), 0 blocker/major;
  отклонение №1 (дефолт ARCHIVE в `--org`, bundled org 9.8 = nil) признано
  допустимым и необходимым)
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
| 2026-12-04 | Реализовано (круг 1): bridge 8, `andromacs-bridge--handle-config-set` + ветка диспетчера, фикстура `tags-inherit.org`, self-test-блок (14 проверок), `scripts/emacs-bridge-selftest.sh` (+ фикстура в списке и `cp`). Self-test на эмуляторе: **262 checks, 0 failures**. |

## Проверки (факт)

- `./gradlew :app:assembleDebug` — BUILD SUCCESSFUL.
- APK установлен, движок включён (Maestro-шаг: тумблер `emacs-enabled`,
  «Emacs-движок: доступен»), `./scripts/emacs-bridge-selftest.sh` —
  `# 262 checks, 0 failures` / `self-test: PASS`.
- Новые кейсы: ok 4/5 (bridge 8), ok 53…66 (config/set + семантика наследования).
- Круги: 1; deepseek 4.1 flash (selectel).

## Отклонения / решения (обоснование)

1. **Дефолт переменной в bundled org.** В данных Termux Emacs 31.1-3
   (`app/build/emacs-dist/assets/emacs/emacs-31.1-3-data.zip`) `defcustom
   org-tags-exclude-from-inheritance` объявлен с **`nil`**, а не `("ARCHIVE")`
   (проверено на распакованном `org.elc`: `(default-value …)` → `nil`). Спека
   FR-1/§8 требует «дефолт org `ARCHIVE` не наследуется»; приложение всё равно
   шлёт `config/set ["ARCHIVE"]` после hello (T-300), но «голый» скан
   (self-test/сторонний клиент) расходился бы с приложением. Поэтому
   `andromacs-bridge--org` при первом `require` ставит умолчание
   `("ARCHIVE")`, **если переменная ещё `nil`** (пользовательское/движковое
   значение не перетирается). Это зафиксировано в KDoc.
2. **Самопроверка AC-1**: «существующие self-test-кейсы зелёные без изменений
   ожиданий» — два ожидания версии моста (**ok 4/5**) пришлось обновить
   `7 → 8`: они проверяют `andromacs-bridge 7` в `engineVersion`, а контракт
   задачи и FR-4 спеки требуют `andromacs-bridge-version → "8"`. Это прямое
   следствие контракта, а не изменение семантики; остальные 248 кейсов
   не тронуты.
3. **Локальный прогон без устройства** (host Emacs 31.1 + org 9.8) даёт 7
   environmental-падений, существующих и на HEAD (export/run ×4, clock/table
   legacy ×3) — сверено с `git show HEAD:…`. На устройстве (bundled Emacs)
   всё зелёное.

## Самопроверка по AC (R-REVIEW)

- AC-1: ok 4/5 — `hello`/`status` сообщают bridge 8; все прочие кейсы (248)
  прошли без изменения ожиданий.
- AC-2: ok 53 (дефолт: `+ARCHIVE` → `(0)`), ok 54 (`+project` → `(0 1 2)`),
  ok 55 (`+work` → `(3 4)`), ok 56 (`-ARCHIVE` → `(1 2 3 4)`), ok 57/58
  (свой список `["ARCHIVE","project"]` → `+project` → `(0 2)`), ok 60/61
  (пустой список → `+ARCHIVE` → `(0 1 2)`), ok 62…65 (ошибки -32602:
  нет ключа / не массив / элемент не строка / `bad:tag`).
- AC-3: ok 59 — повторный `config/set` с тем же списком → `(:ok t)`.
- AC-4: entry-limit/бюджеты не тронуты (ok 67/68 — существующие кейсы
  лимита зелёные); wire-форматы существующих методов не менялись (только
  новая ветка диспетчера и новый ключ).
