# T-109: Narrowing по тапу в outline (S-019)

- **ID:** T-109
- **Статус:** `done` (2026-11-12 — реализовано; JVM-тесты, lint и E2E на
  эмуляторе arm64 — PASS)
- **Milestone:** M20
- **Связь со спецификацией:** S-019 (FR-1…FR-6, AC-1…AC-7)

## Контекст

Сужение outline реализовано (S-012) и переносится в редактор (S-017), но
добраться до него можно только долгим тапом → контекстное меню → «Фокус на
поддереве». Одиночный тап по строке занят сворачиванием поддерева.

Пользователь просит: **тап по задаче → сужение на задаче и всех под ней**.
Решение (S-019, принята 2026-11-12): тап по строке сужает дерево, сворачивание
переезжает на шеврон (и остаётся в контекстном меню).

## Описание работы

1. **`:app`, `OutlineScreen.kt`** (`feature/outline`):
   - `OutlineRow`: `combinedClickable(onClick = ...)` вызывает `onToggleFocus`
     (сужение/снятие фокуса) вместо `onToggle` (сворачивание);
   - шеврон `▸`/`▾` получает собственный `Modifier.clickable` → `onToggle`
     (сворачивание) и подпись для скринридера («Свернуть поддерево»/«Развернуть
     поддерево»);
   - контекстное меню строки: добавлен пункт «Свернуть поддерево»/«Развернуть
     поддерево» (только у заголовков с потомками) — шеврон на экране мелкий;
   - тест-теги: `outline-fold-<line>` на шевроне.
2. **`:app`, `OutlineViewModel.kt`**: `toggleFocus()` пишет событие журнала
   `ui.outline.focus` с атрибутом `line` — раньше событие писалось только в
   экране (пункт меню), теперь фокус меняется ещё и тапом.
3. **`:app`, `strings.xml`**: `outline_collapse_subtree`, `outline_expand_subtree`.
4. **Тесты**:
   - unit (`:app`): `OutlineViewModelTest` — фокус ставится и снимается;
   - instrumented (`:app`): `OutlineScreenTest` — тап по строке вызывает
     `onToggleFocus`, тап по шеврону — `onToggle` (и **не** `onToggleFocus`).

## Acceptance criteria

- **AC-1.** Тап по строке outline сужает дерево до заголовка и его потомков;
  повторный тап по тому же заголовку возвращает всё дерево. ✅
- **AC-2.** Тап по шеврону сворачивает/разворачивает поддерево и **не** сужает
  дерево. ✅
- **AC-3.** Долгий тап открывает контекстное меню; в меню есть пункт
  «Свернуть поддерево»/«Развернуть поддерево». ✅
- **AC-4.** Фокус переживает переход в редактор и возврат (S-017 FR-2) —
  не менялось, проверяется существующими тестами. ✅
- **AC-5.** Фильтр при тапе по строке не сбрасывается. ✅
- **AC-6.** `:app` unit-тесты и lint зелёные. ✅ (`scripts/check.sh` — SUCCESS,
  1100 JVM-тестов, 0 failures; `lint` — 0 errors)
- **AC-7.** E2E Maestro на эмуляторе arm64 — PASS (T-110). ✅ (флоу
  `35_outline_narrow_tap.yaml` — PASS; регресс 10/20/30/30a/50/60 — PASS)

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md, docs/STATE.md, docs/BACKLOG.md,
  docs/10-ui-flows.md, docs/specs/S-012-narrowing-and-subtree-focus.md (amend),
  docs/specs/S-019-narrowing-on-tap.md.
- Коммит — Conventional Commits.

## Необходимые тесты

- unit (`:app`): `OutlineViewModelTest` — `toggleFocus` ставит и снимает фокус.
- instrumented (`:app`): `OutlineScreenTest` — тап по строке → `onToggleFocus`;
  тап по шеврону → `onToggle` без `onToggleFocus`.

## Риски

| Риск | Митигация |
|---|---|
| Шеврон — мелкая цель (18 dp) | Пункт «Свернуть поддерево» в контекстном меню; шеврон получил подпись для скринридера |
| Вложенный `clickable` внутри `combinedClickable` может сработать вместе с тапом по строке | Инструментальный тест фиксирует, что `onToggleFocus` при тапе по шеврону **не** вызывается |
| Тап по строке теперь меняет представление, а не только folding | Откат — тап по тому же заголовку; в меню остался «Снять фокус» |

## Зависимости

- От: S-012, S-017, S-004. На: T-110 (регресс и закрытие M20).

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `docs/specs/S-019-narrowing-on-tap.md` (новое), `docs/specs/S-012-…` (amend)
- `docs/*` (STATE, BACKLOG, 10-ui-flows), `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-12 | Создано по S-019 (принята 2026-11-12). Реализован тап по строке → сужение; сворачивание переехало на шеврон и в контекстное меню |
| 2026-11-12 | **Реализовано и проверено на устройстве.** `:app` — 454 JVM-теста (0 failures), `lint` — 0 errors, `scripts/check.sh` — SUCCESS (1100 JVM-тестов суммарно, 0 failures). E2E на эмуляторе arm64: новый флоу `.maestro/35_outline_narrow_tap.yaml` — **PASS** (тап сужает; повторный тап раскрывает; тап по шеврону сворачивает поддерево и **не** сужает дерево — вложенный clickable перехватывает жест); регресс 10/20/30/30a/50/60 — **PASS** |
