# T-308: `C-l` в повестке — recenter (центр / верх / низ)

- **ID:** T-308
- **Статус:** `in-progress`
- **Milestone / связь:** M78 / [S-057](../specs/S-057-recenter-c-l.md)
- **Движок:** `не применимо` — UI-прокрутка

## Цель

`C-l` в повестке ставит строку под курсором в центр окна (повторные нажатия —
верх, низ), как `recenter-top-bottom`. Курсор не двигается.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaKeys.kt` —
  `RECENTER` + маппинг `Key.L` (ctrl);
- `app/src/main/java/com/example/andromacs/feature/agenda/Recenter.kt` (новый) —
  чистая логика позиций и целевого смещения;
- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt` —
  обработка клавиши и прокрутка;
- тесты: `AgendaKeysTest`/`AgendaLayoutTest` (JVM), `AgendaScreenTest`
  (instrumented).

## Контракт

1. `RecenterPosition { CENTER, TOP, BOTTOM }`; `next()` — центр → верх → низ →
   центр.
2. Повестка центрирует **строку** под курсором (элемент `AgendaLayoutItem.Row`);
   сетка/заголовки не цель.
3. Смещение — пиксельный `scrollOffset` LazyColumn: строка ставится в
   `Recenter.lineTopInViewport(position, высотаСтроки, viewport)`; высота
   строки берётся из layout (второй проход, если строка была за экраном),
   края списка клампит сам `animateScrollToItem`.
4. `cursorKey` не меняется; журнал `ui.agenda.key command=recenter`.
5. Клавиша инертна при открытой панели фильтра/M-x/диалоге (те же правила, что
   у `n`/`p`).
6. Состояние позиции сбрасывается в `CENTER` при смене вида/недели.

## AC

- AC-1: `RecenterPosition.next()` — цикл.
- AC-2: `AgendaKey.forHardwareKey(Key.L, ctrl=true)` → `RECENTER`;
  `Key.L` без Ctrl — не `RECENTER`.
- AC-3: JVM — целевой индекс/смещение для центра, верха, низа; клампинг.
- AC-4: instrumented — после `C-l` строка под курсором в центре видимой
  области, `cursorKey` прежний.
- AC-5: `AgendaScreenTest` 85/85, `AgendaCursorFocusTest` 14/14.
- AC-6: dogfood на устройстве с Unexpected Keyboard.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*Agenda*"
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
```

## Dogfood

1. Повестка, курсор на строке внизу → `C-l` (Ctrl на Unexpected Keyboard):
   строка в центре.
2. Ещё `C-l`: у верхнего края. Ещё: у нижнего. Ещё: снова центр.
3. Курсор и подсветка не сместились, данные не изменились.
4. На длинном списке (>100 строк) прокрутка плавная, без скачков.
5. `C-l` при открытой панели фильтра — ничего не делает.

## Запреты

- Не менять автоскролл «следуй за курсором» (T-307) и порядок строк (S-053).
- Не добавлять кнопки/жесты (решение владельца — только клавиша).

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано по решению владельца (P-002, «как в emacs») |
| 2026-12-05 | Реализовано: `AgendaKey.RECENTER` (`Key.L`+Ctrl), `Recenter` (цикл + геометрия), эффект прокрутки в два прохода (оценка высоты → доводка по фактической); `C-l` инертен при панели фильтра. Unit `RecenterTest` 12/12, `AgendaScreenTest` 85/85, `AgendaCursorFocusTest` 14/14. AC-6 (dogfood) ждёт владельца |

Круги: 1; DeepSeek V4.1 Flash 1017 (primary).
