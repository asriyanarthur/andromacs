# T-309: `C-l` в редакторе — recenter (центр / верх / низ)

- **ID:** T-309
- **Статус:** `done` (2026-12-06; AC подтверждены dogfood владельца
  «подтверждаю»; деплой `8b79c14`)
- **Milestone / связь:** M78 / [S-057](../specs/S-057-recenter-c-l.md)
- **Движок:** `не применимо` — UI-прокрутка

## Цель

`C-l` в редакторе ставит **визуальную** строку под point в центр окна;
повторные нажатия — верх, низ (`recenter-top-bottom`). Point, выделение, текст,
undo-стек и dirty-флаг не меняются.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/editor/EmacsKeys.kt` —
  `RECENTER` + `forChar`/`forHardwareKey` (`Key.L`, ctrl);
- `app/src/main/java/com/example/andromacs/feature/editor/EditorScreen.kt` —
  обработка в `runEmacsKey` + прокрутка `scrollState`;
- общая логика позиций: `app/src/main/java/com/example/andromacs/feature/agenda/Recenter.kt`
  (из T-308) либо вынести в `ui/` — на усмотрение исполнителя, но **одна**
  реализация цикла;
- тесты: `EmacsKeysTest` (JVM), `EditorScreenTest` (instrumented).

## Контракт

1. `EmacsKey.RECENTER` (`logName = "recenter-top-bottom"`), motion = `null`
   (экранная команда, как isearch).
2. `C-l` → центрирование **визуальной** строки под point: позиция считается по
   `TextLayout.getLineForOffset(point)` и `getLineTop/getLineBottom` (паритет
   `C-n`/`C-p` из T-273).
3. Целевой offset: `CENTER` — `lineCenter − viewport/2`; `TOP` — `lineTop`;
   `BOTTOM` — `lineBottom − viewport`. Клампится в `0..scrollState.maxValue`.
4. Point/selection не меняются; `onSelectionChanged` не вызывается; journal
   `ui.editor.emacs_key command=recenter-top-bottom`.
5. Позиция сбрасывается в `CENTER` при смене файла/окна буфера.
6. Команда доступна только при фокусе поля редактора. При открытой панели
   поиска/замены `C-l` инертен (S-057 FR-6/§8): существующее исключение
   S-047 FR-3c разрешает без фокуса лишь `C-s`/`C-r`/`C-g`, не навигацию.

## AC

- AC-1: `EmacsKey.forChar('l', ctrl = true)` → `RECENTER`;
  `forHardwareKey(Key.L, ctrl = true)` → `RECENTER`; `'l'` без Ctrl — `null`.
- AC-2: JVM — целевой offset для центра/верха/низа и клампинг по краям.
- AC-3: instrumented — `C-l` центрирует строку под point; текст, point и
  selection не изменились; dirty-флаг прежний.
- AC-4: `EditorScreenTest` 69/69; `AgendaScreenTest` 85/85 (общие компоненты).
- AC-5: dogfood.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*Emacs*"
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.editor.EditorScreenTest
```

## Dogfood

1. Редактор, длинный файл, point в середине → `C-l`: строка в центре.
2. Ещё `C-l`: у верхнего края; ещё: у нижнего; ещё: центр.
3. Текст и position не изменились, «не сохранено» не появилось.
4. `C-l` в начале/конце файла — без ошибок, упирается в край.
5. `C-l` при открытой панели поиска — панель работает, фокус не потерян.

## Запреты

- Не менять `C-v`/`M-v`, `C-n`/`C-p`, окно буфера и chunked-скролл.
- Не трогать undo-стек/selection.
- Не дублировать цикл позиций: одна реализация на обе поверхности.

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано по решению владельца (P-002, «как в emacs») |
| 2026-12-05 | Реализовано: `EmacsKey.RECENTER` (`'l'`/`Key.L`+Ctrl, motion=null), позиция строки — визуальная (`getLineForOffset`), координата включает верхний padding поля (16.dp); point/selection не меняются. `EmacsKeysTest` 14/14, `EditorScreenTest` 68/68. Dogfood ждёт владельца |
| 2026-12-06 | Независимое ревью: 0 blocker, 2 major. D-2 (`C-l` работал при панели поиска) — инертность закреплена + instrumented-guard; D-5 (мгновенный `scrollTo` вместо анимации) — `animateScrollTo`; D-7 — KDoc/имя теста/счётчики поправлены. Отчёт: [S-057-review](../reviews/S-057-review-recenter-c-l.md) |

| 2026-12-06 | Dogfood подтверждён владельцем («ок, подтверждаю»): три стойки, point/текст на месте, инертность при панели поиска; M78 закрыт, [архив](../history/milestones/M78.md) |

Круги: 1; DeepSeek V4.1 Flash 1017 (primary).
