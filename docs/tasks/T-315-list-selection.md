# T-315: Выделение строк и движение в списках

- **ID:** T-315
- **Статус:** `in_progress`
- **Milestone:** M80
- **Связь со спецификацией:** [S-059](../specs/S-059-mark-copy-yank.md)
  FR-1…FR-4, FR-7
- **Движок:** `нативно`

## Цель

Общий `ListCursor` (из курсора повестки) даёт point в outline/`*Occur*`/
`*Clocktable*`/результатах поиска; `C-SPC` выделяет строки, движение
расширяет, `M-w` копирует видимый текст строк. В повестке — то же на
существующем курсоре.

## Файлы

- `ui/list/ListCursor.kt` (новый) — ключ строки, `n`/`p`, страницы,
  начало/конец, прокрутка;
- `ui/edit/Regions.kt` — диапазон строк;
- `feature/agenda/AgendaScreen.kt` — mark/region на `cursorKey`, `M-w`;
- `feature/outline/OutlineScreen.kt`, `feature/occur/OccurScreen.kt`,
  `feature/clocktable/ClocktableScreen.kt`, `feature/search/SearchScreen.kt` —
  курсор, выделение, `M-w`, клавиши `n`/`p`, `C-n`/`C-p`, `C-v`/`M-v`,
  `M-<`/`M->`;
- `feature/mx/MxCommands.kt` — `set-mark-command`/`kill-ring-save` в
  соответствующих режимах;
- тесты: JVM `ListCursorTest`, `RegionsTest`; instrumented на каждый экран.

## Контракт

1. Ключи строк стабильны: outline — `startLine`; occur — индекс; clocktable —
   ключ строки; поиск — `filePath:startLine`.
2. `C-SPC` ставит mark; `n`/`p`/страницы расширяют; `C-g` снимает; тап
   ставит point и снимает mark.
3. `M-w` собирает видимый текст диапазона из модели (не Compose), по строке
   на запись; повестка — её emacs-формат.
4. `C-y`/`M-y` в read-only инертны с подсказкой.
5. Подсветка — фон `primaryContainer`; прокрутка к point — `scrollToItem`.
6. Журнал `ui.<screen>.key command=... source=hardware|ime`.

## AC

- AC-1: JVM — `ListCursor` (переходы, границы), `Regions.rows`.
- AC-2: instrumented — выделение и копирование в каждой из пяти списковых
  поверхностей.
- AC-3: повестка — регион строк и текст копии совпадают с экраном.
- AC-4: наборы зелёные; visual; dogfood.

## Запреты

- Не менять жесты короткого/длинного тапа.
- Не трогать автоскролл T-307 (кроме прямого перехода поиска).
