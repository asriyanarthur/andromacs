# T-399: Границы буфера через M-x и хорды на софт-клавиатурах

- **ID:** T-399
- **Статус:** `done` (S-задача, напрямую в `main`, `b4acd0c0`; деплой —
  [реестр](../history/deployments.md), dogfood — у владельца)
- **Milestone:** M87 (S-066, dogfood-запрос владельца 2026-12-16)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) (движения — S-047
  FR-4, T-267: `M-<`/`M->` уже работают с аппаратной клавиатуры),
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Основание:** dogfood T-398, пункт 3 — владелец: «`M-<` не работает на
  unexpected keyboard в принципе... это можно исправить?» и «добавь как M-x,
  но я еще хочу чтобы оно работало в unexpected keyboard — так можно?»
- **Тип:** S (маленькая; напрямую в `main` после гейтов, docs/15 п.12a)

## Диагноз

1. **Софт-клавиатуры не собирают тройные хорды с символами.** В UEWK
   (раскладка QWERTY US) `<` — это NE-свайп по клавише «c»: значение без
   Android-keycode отправляется в поле **текстом** (commitText), Alt при
   этом теряется — приложение не получает KeyEvent вовсе, поэтому `M-<`
   «не работает в принципе». `Shift+запятая` в UEWK не существует как
   клавиша. Канонический биндинг `Chord(COMMA, alt, shift)` в приложении
   уже есть и работает с любой клавиатуры, способной послать
   `KeyEvent(COMMA, META_ALT|META_SHIFT)`.
2. **M-x-палитра покрывает все команды, кроме движений буфера.**
   `beginning-of-buffer` / `end-of-buffer` — стандартные имена Emacs; их
   нет ни в палитре, ни в M-x-диспетчере, хотя само движение в VM
   (`movePoint`) готово и покрыто тестами (EditorKeys, T-267).

## Решение

1. **M-x `beginning-of-buffer` / `end-of-buffer`** — работает с любой
   клавиатуры (UEWK/Gboard/аппаратная): палитра получает две FILE-команды
   (immediate, не heading), диспетчер зовёт тот же путь, что клавиши
   `M-<`/`M->`: `onEmacsMotion(BEGINNING_OF_BUFFER, absoluteCursorOffset(),
   viewportLines(), "mx")` + синхронная публикация выбора. В mc-режиме —
   как и клавишами: run-once у мастера (fan-out whitelist их не включает).
2. **`M-<`/`M->` в UEWK — рецепт владельцу, код приложения не меняется:**
   кастомная раскладка UEWK поддерживает макро-клавиши
   (`doc/Possible-key-values.md`): значение вида `M<:alt,shift,keyevent:55`
   (55 = `KEYCODE_COMMA`, 56 = `KEYCODE_PERIOD` для `M>`) отправляет
   настоящий `KeyEvent(COMMA, META_ALT|META_SHIFT)` — существующий биндинг
   приложения срабатывает без правок. Рецепт — в «Dogfood» ниже и в ответе
   владельцу.

## AC

- **AC-1:** M-x `beginning-of-buffer`/`end-of-buffer` присутствуют в
  палитре editor-режима (FILE, immediate), кликабельны; курсор приходит в
  начало/конец сужения (`M-<` = point-min сужения, как T-376), окно
  следует, буфер/dirty/undo не меняются. Device-тест реального поля — на
  обе команды.
- **AC-2:** палитра: счётчики обновлены (52 → 54; FILE 38 → 40), описания
  и алиасы на месте; клавишные `M-<`/`M->` не тронуты.
- **AC-3:** `check.sh` SUCCESS; S-гейт: тесты задачи (MxCommandsTest JVM
  + EditorMxCommandsTest device) зелёные; полный connected не требуется
  (S-задача, docs/15 «Режимы разработки»).

## Dogfood

1. UEWK: `M-x` → «beginning-of-buffer» (или алиас «начало буфера») —
   курсор в начале файла; «end-of-buffer» («конец буфера») — в конце.
2. UEWK, литеральные хорды: Настройки UEWK → Layouts → Add an alternate
   layout → Custom layout → в любую строку добавить:
   `<key c="M<:alt,shift,keyevent:55" />` и
   `<key c="M>:alt,shift,keyevent:56" />`
   (или свайпами: `nw="M<:alt,shift,keyevent:55" ne="M>:alt,shift,keyevent:56"`
   на существующей клавише) → появившиеся клавиши шлют настоящий `M-<`/`M->`.
3. Аппаратная клавиатура — как раньше: `Alt+Shift+,` / `Alt+Shift+.`.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-16 | Создана по dogfood-запросу владельца (пункт 3 T-398): `M-<` из UEWK уходит текстом (без keycode), M-x-вход в границы буфера отсутствовал |
| 2026-12-16 | **Закрыта в тот же день:** M-x `beginning-of-buffer`/`end-of-buffer` (FILE, immediate; диспетчер → `onEmacsMotion` с текущим курсором, run-once в mc); MxCommandsTest 40/40 (реестр 60→62, editor 52→54), device 25/25, `check.sh` SUCCESS (app JVM 1598/1598); код `b4acd0c0`, деплой — реестр; UEWK-рецепт литеральных хорд (`keyevent:55/56`) — § Dogfood |
| 2026-12-16 | Гейт T-389 поймал пропуск: +2 device-флоу не были учтены в `EXPECTED_TOTAL` (767 ≠ 765, страж полноты); константа поднята до 767 (`23437c1b`), connected перегнан. Урок: при новых instrumented-тестах страж обновляется в том же коммите (T-398 AC-4) |
