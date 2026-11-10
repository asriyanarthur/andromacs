# T-071: Закрытие M12 (регресс, документация, данные)

- **ID:** T-071
- **Статус:** `done`
- **Milestone:** M12
- **Связь со спецификацией:** S-012 (AC-6)

## Контекст

M12 (S-012) добавляет narrowing и фокус. Нужно закрыть milestone по правилам репозитория:
регресс тестов, актуализация документов и моделей данных.

## Описание работы

1. Полный прогон проверок: `./scripts/check.sh` (или JVM-наборы, если нет Android SDK) —
   зафиксировать числа тестов и 0 failures.
2. `docs/06-data-model.md` — добавить `OutlineFilter`/`OutlineNarrowing` в раздел
   доменных моделей.
3. `docs/OPEN-QUESTIONS.md` — OQ-017 (персистентность сужения/фокуса) с выбранным
   дефолтом (в памяти, как folding — OQ-006).
4. `docs/STATE.md` — статус M12, что сделано, что не проверено.
5. `docs/BACKLOG.md` — раздел M12, статусы T-069…T-071, итоговые числа тестов.
6. `CHANGELOG.md` — запись M12.
7. `docs/specs/S-012-…md` — статус `implemented` (с оговорками, если Android-часть не
   проверена).

## Acceptance criteria

- AC-1: все тесты зелёные (0 failures), числа зафиксированы в STATE/BACKLOG/CHANGELOG.
- AC-2: `docs/06-data-model.md`, OPEN-QUESTIONS, STATE, BACKLOG, CHANGELOG обновлены.
- AC-3: S-012 → `implemented` (или `accepted`, если Android-часть не проверена — с честной
  оговоркой).

## Definition of done

- AC выполнены; документы обновлены; сборка не сломана.
- Коммиты — Conventional Commits.

## Необходимые тесты

- Регресс: полный набор (`./scripts/check.sh`).

## Риски

- Нет Android SDK на машине → `:app`/Compose не компилируется; это фиксируется
  оговоркой, а не «зелёной» проверкой.

## Зависимости

- От: T-069, T-070. На: — .

## Оценка сложности

S (полдня)

## Затронутые файлы

- `docs/06-data-model.md`, `docs/OPEN-QUESTIONS.md`, `docs/STATE.md`, `docs/BACKLOG.md`,
  `docs/specs/S-012-narrowing-and-subtree-focus.md`, `CHANGELOG.md`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Выполнено: регресс `./scripts/check.sh` — SUCCESS (Android SDK 36), тесты **934** (io 219, parser 196, editor 92, emacs 99, app 328 = 164 × 2 варианта), 0 failures, lint и assembleDebug — SUCCESS; S-012 → implemented; `docs/06-data-model.md` (модели narrowing), OQ-017, STATE/BACKLOG/CHANGELOG/роадмап обновлены. Оговорка: instrumented-тесты UI не запускались (нужен эмулятор). |
