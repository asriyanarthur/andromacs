# T-316: Просмотр версии — read-only point/mark

- **ID:** T-316
- **Статус:** `in_progress`
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-8, FR-1…FR-6
- **Движок:** `нативно`

## Цель

Текст снимка версии получает point/mark и полный Emacs-набор движения;
`C-SPC`/`M-w`/`M-f`/`M-b`/`C-a`/`C-e`/`C-n`/`C-p`/`C-v`/`M-v`/`M-<`/`M->`
работают как в редакторе; `C-y`/`M-y` инертны.

## Файлы

- `feature/versions/FileVersionsScreen.kt` — read-only `TextFieldValue` с
  выделением, motion через `EmacsMotion`, `M-w`;
- `feature/editor/EmacsKeys.kt` — переиспользование маппинга;
- тесты: JVM (если появится чистая часть), instrumented.

## Контракт

1. `TextFieldValue(readOnly = true)`, `BlockCursor` не обязателен; выделение
   рисует поле.
2. Движение — `EmacsMotion.move` на тексте снимка; страницы —
   `viewportLines − 2`, скролл `verticalScroll`/`LazyColumn`.
3. `C-SPC`/`M-w` — как в редакторе; `C-y`/`M-y` — инертны с подсказкой.
4. Журнал `ui.version.key command=... source=hardware|ime`.
5. Текст снимка не редактируется и не сохраняется.

## AC

- AC-1: instrumented — point/mark, движение, выделение и `M-w` на версии.
- AC-2: `C-y`/`M-y` на версии не меняют текст и показывают подсказку.
- AC-3: наборы зелёные; visual; dogfood.

## Запреты

- Не переиспользовать редакторный экран с save/dirty.
- Не менять восстановление версии.
