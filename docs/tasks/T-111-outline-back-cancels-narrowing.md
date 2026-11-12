# T-111: Кнопка «Назад» отменяет сужение в outline (S-019 FR-7)

- **ID:** T-111
- **Статус:** `done` (2026-11-12 — реализовано; JVM-тесты, lint, instrumented и
  E2E на эмуляторе arm64 — PASS)
- **Milestone:** M21
- **Связь со спецификацией:** S-019 (FR-7, AC-8, TC-4…TC-6), S-012 (amend)

## Контекст

Сужение по тапу (M20, S-019) появилось, но выйти из сужения кнопкой «Назад»
было нельзя: системная кнопка сразу закрывала файл, а сужение оставалось в
`NarrowingSession` — при следующем открытии того же файла дерево снова было
суженным, и объяснить это было нечем.

Пользователь просит: **после сужения по тапу кнопка «Назад» (стандартная
андроидовская) отменяет сужение, а не выходит из файла**.

Решение (S-019 FR-7, amend 2026-11-12): системный «Назад» сначала снимает
сужение файла (фокус **и** фильтр — как «Показать весь файл»), остаётся в
файле; следующий «Назад» выходит из файла. Кнопка «‹» в шапке экрана, как и
раньше, всегда выходит из файла.

## Описание работы

1. **`:app`, `OutlineViewModel.kt`** (`feature/outline`):
   - `cancelNarrowing(): Boolean` — снимает сужение файла (фокус + фильтр) в
     `NarrowingSession` и возвращает `true`, если сужение было активно; если
     сужения нет — ничего не меняет и возвращает `false`;
   - `clearNarrowing()` переиспользуется как «показать весь файл» (баннер) и
     как основа `cancelNarrowing()`.
2. **`:app`, `OutlineScreen.kt`** (`OutlineRoute`):
   - `BackHandler` больше не вызывает `onBack()` напрямую: он зовёт
     `viewModel.cancelNarrowing()` и, если сужение снято, **не** выходит из
     файла; иначе — выход, как раньше;
   - кнопка «‹» в шапке (`loggedBack`) по-прежнему всегда выходит из файла;
   - новое событие журнала `ui.outline.narrow_cancel` (атрибут `file`) —
     отмена сужения кнопкой «Назад».
3. **Тесты**:
   - unit (`:app`): `OutlineViewModelTest` — `cancelNarrowing` снимает сужение,
     на чужом файле не влияет, без сужения возвращает `false`;
   - instrumented (`:app`): `OutlineScreenTest` — системный «Назад» снимает
     сужение и **не** вызывает `onBack`; второй «Назад» вызывает `onBack`;
   - E2E (Maestro): `.maestro/36_outline_back_cancels_narrowing.yaml` — тап по
     задаче → «Назад» → дерево снова целиком, файл открыт → «Назад» → список
     файлов.

## Acceptance criteria

- **AC-1.** При активном сужении (фокус по тапу или фильтр) системная кнопка
  «Назад» снимает сужение и **не** выходит из файла. ✅
- **AC-2.** Следующий «Назад» выходит из файла, как раньше. ✅
- **AC-3.** Кнопка «‹» в шапке экрана всегда выходит из файла (поведение не
  менялось). ✅
- **AC-4.** Сужение снимается целиком (фокус **и** фильтр) — как «Показать
  весь файл»; состояние других файлов не затрагивается. ✅
- **AC-5.** `:app` unit-тесты и lint зелёные; `scripts/check.sh` — SUCCESS. ✅
- **AC-6.** E2E Maestro на эмуляторе arm64 — PASS (новый флоу 36 + регресс). ✅

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: этот файл, CHANGELOG.md, docs/STATE.md, docs/BACKLOG.md,
  docs/14-roadmap.md, docs/10-ui-flows.md, docs/specs/S-019-… (amend),
  docs/specs/S-012-… (amend), docs/tasks/T-074-… (список событий).
- Коммит — Conventional Commits.

## Необходимые тесты

- unit (`:app`): `OutlineViewModelTest.cancelNarrowing…` — 3 новых теста.
- instrumented (`:app`): `OutlineScreenTest.systemBack_cancelsTheNarrowingAndOnlyThenLeavesTheFile`.
- E2E (Maestro): `.maestro/36_outline_back_cancels_narrowing.yaml`.

## Риски

| Риск | Митигация |
|---|---|
| Из agenda/по ссылке файл открывается уже суженным (авто-фокус) — «Назад» теперь раскрывает файл, а не возвращает в agenda | Правило едино для любого сужения (S-019 FR-7); выход из файла — следующим «Назад»; кнопка «‹» в шапке выходит сразу |
| Кнопка «‹» и системный «Назад» ведут себя по-разному | Это осознанно: «‹» — «выйти из файла», системный «Назад» — «отменить сужение, потом выйти»; поведение описано в UI-flows |
| Событие журнала: новое имя `ui.outline.narrow_cancel` | Добавлено в список событий (T-074) |

## Зависимости

- От: S-019 (FR-1 — сужение по тапу), S-012 (сужение и фильтр), S-017
  (`NarrowingSession`). На: — .

## Оценка сложности

S (полдня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `.maestro/36_outline_back_cancels_narrowing.yaml`
- `docs/specs/S-019-narrowing-on-tap.md` (amend), `docs/specs/S-012-…` (amend)
- `docs/*` (STATE, BACKLOG, 14-roadmap, 10-ui-flows), `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-12 | Создано по amend S-019 (FR-7). Реализовано: `cancelNarrowing()` во ViewModel, «Назад» в `OutlineRoute` снимает сужение и остаётся в файле, кнопка «‹» по-прежнему выходит. Unit-тесты (3) и instrumented-тест добавлены, instrumented-Kotlin компилируется; unit-тесты зелёные. E2E-флоу 36 добавлен |
| 2026-11-12 | **Реализовано и проверено на устройстве.** `scripts/check.sh` — SUCCESS; `:app` unit-тесты — зелёные (`OutlineViewModelTest`: 38 тестов, 0 failures), `lint` — 0 errors. Instrumented на эмуляторе arm64: `OutlineScreenTest` — 15 тестов, 12 PASS, 3 **предсуществующих** падения (те же падают и на коммите до T-111 — проверено откатом кода): `tappingParent_foldsItsSubtree` (тест устарел после T-109 — тап по строке теперь сужает, а не сворачивает), `clockTotal_isShownInTheRow`, `aLongBody_canBeExpandedInPlace`. Новый тест `systemBack_cancelsTheNarrowingAndOnlyThenLeavesTheFile` — **PASS**. E2E Maestro: новый флоу `.maestro/36_outline_back_cancels_narrowing.yaml` — **PASS**; регресс 00/10/20/30/30a/35/50/60 — **PASS** (10/10) |
