# T-070: Narrowing и фокус в UI outline (ViewModel + экран)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-070
- **Статус:** `done`
- **Milestone:** M12
- **Связь со спецификацией:** S-012 (FR-6…FR-10, AC-2…AC-5)

## Контекст

Чистая модель готовится в T-069. Экран outline сейчас умеет только folding и engine-запрос;
нужны: меню «Сузить…» с диалогом критериев, баннер активного сужения, контекстное меню
«Фокус на поддереве» и авто-фокус при открытии файла по конкретному заголовку
(`initialStartLine` — текущая открытая заметка, как в Orgzly).

## Описание работы

1. `OutlineViewModel` (`app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`):
   - `narrowing: StateFlow<OutlineNarrowing>`; операции `setFilter(filter)`,
     `focusTo(headline)` (переключение фокуса), `toggleFocus(headline)`,
     `clearNarrowing()`;
   - при `load()` сужение сбрасывается (как folding), затем, если задан `initialStartLine`
     и он указывает на заголовок, применяется авто-фокус (S-012 FR-9/FR-10);
   - ViewModel не меняет сам документ — только видимость.
2. `OutlineScreen` (`app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`):
   - пункт «Сузить…» в существующем top-bar меню (`⋮`) → диалог (образец —
     `EngineQueryDialog` в этом же файле): чипы TODO-ключевых слов и тегов из документа,
     чипы приоритета A/B/C, поле текста, кнопки «Применить»/«Сбросить»;
   - баннер над списком, когда сужение активно: текст («Фокус: <заголовок>» / «TODO + :tag»)
     и кнопка «Показать весь файл»;
   - контекстное меню строки (long-press) → пункт «Фокус на поддереве»;
   - видимость строк = сужение → folding (сужение применяется до folding, ключ строки —
     прежний `startLine`);
   - пустой результат фильтра → сообщение «Ничего не найдено» + «Сбросить».
3. Строки в `app/src/main/res/values/strings.xml` (без хардкода русских строк в UI).
4. Тесты `:app`: `OutlineViewModelTest` — `setFilter`/`focusTo`/`clearNarrowing`,
   сброс сужения при перезагрузке, авто-фокус по `initialStartLine` и отсутствие фокуса
   для не- заголовка.

## Acceptance criteria

- [x] AC-1: пункт «Сузить…» открывает диалог с чипами/полем; «Применить» сужает
  список, «Сбросить» снимает сужение.
- [x] AC-2: баннер показывает активное сужение и снимает его по «Показать весь файл».
- [x] AC-3: «Фокус на поддереве» в контекстном меню оставляет фокус-заголовок и его потомков.
- [x] AC-4: открытие outline по `initialStartLine` (переход из agenda/поиска/по ссылке)
  сразу показывает фокус; для строки не-заголовка фокуса нет.
- [x] AC-5: folding продолжает работать внутри сужения; ключи LazyColumn стабильны.
- [x] AC-6: unit-тесты `:app` зелёные (SDK доступен в окружении агента).

## Definition of done

- AC выполнены; тесты зелёные (или честно отмечен skip из-за отсутствия SDK);
  сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md.
- Коммиты — Conventional Commits.

## Необходимые тесты

- unit (`:app`): `OutlineViewModelTest` — сужение, фокус, сброс, авто-фокус.
- instrumented (позже): диалог сужения, баннер, контекстное меню.

## Риски

- `:app`/Compose не компилируется без Android SDK → код пишется по образцам существующих
  composable в этом же файле (FilterChip — как в `AgendaScreen`), проверка — на машине
  с SDK.
- Пересечение с engine-запросом: сужение — нативное и не зависит от движка (ADR-0005).

## Зависимости

- От: T-069. На: T-071.

## Оценка сложности

M (1–2 дня)

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineViewModel,OutlineScreen}.kt`,
  `app/src/main/res/values/strings.xml`,
  `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-10 | Создано |
| 2026-11-10 | Реализовано: `OutlineViewModel.narrowing` + операции, авто-фокус из `initialStartLine`; `OutlineScreen` — «Сузить…»/диалог/баннер/фокус, сужение до folding; строки в `strings.xml`; 9 unit-тестов в `OutlineViewModelTest`. Тесты: `:core:parser:test` 196/0 failures, `:app:testDebugUnitTest` 164/0 failures (`OutlineViewModelTest` 26 тестов), `:app:lintDebug` — SUCCESS. |

## Результат

- `OutlineViewModel`: `narrowing: StateFlow<OutlineNarrowing>` (сброс в `load()`),
  `setFilter` (фокус сохраняется), `focusTo`, `toggleFocus`, `focusToStartLine`
  (игнорирует не-заголовки), `clearNarrowing`; `initialStartLine` в конструкторе
  и `factory(...)` — после успешной загрузки включает авто-фокус, если строка —
  заголовок. Документ не меняется.
- `OutlineScreen`: видимость = `narrow(document.roots)` → `OutlineTree.flatten(...,
  folding.collapsed)`; пункт `outline-narrow` (недоступен без заголовков);
  диалог `outline-narrow-dialog` (чипы TODO/тегов из документа, A/B/C, текст,
  «Применить»/«Сбросить»/«Отмена»); баннер `outline-narrow-banner` с «Показать
  весь файл»; «Фокус на поддереве»/«Снять фокус» (`outline-focus-<line>`) в
  контекстном меню; пустой результат — «Ничего не найдено» + «Сбросить».

