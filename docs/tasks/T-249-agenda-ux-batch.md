# T-249: Agenda UX — жесты, нижняя панель ‹ ›, 3 режима вида, теги-чипы (M56)

- **ID:** T-249
- **Статус:** `todo`
- **Milestone:** M56
- **Связь со спецификацией:** S-043 FR-7, FR-13, FR-14 (пункты владельца
  7, 13, 14); amend S-032/S-022/S-023/S-031/S-039, OQ-S039-5 закрыт
- **Обоснование выбора движка:** `Rust/нативно` — презентация нативной
  модели, Emacs не участвует (ADR-0017 §4, R-ENGINE).
- **Исполнитель:** executor-pro (M/L: VM + экран + панель + флоу, R-MODEL)

## Контекст

Укрупнённая задача (R-PARALLEL: один горячий файл AgendaScreen.kt —
чек-лист вместо трёх задач). Решения владельца 2026-11-23: дефолты
S-043 §15 приняты, вопросов не задавать; функционал в приоритете —
замедления фиксировать в отчёт (primary внесёт в docs/11 § «Долг
производительности»), НЕ оптимизировать в круге.

Текущее устройство (разведка primary 2026-11-23):
- Жесты строки: `AgendaScreen.kt:774-790` combinedClickable — короткий
  тап = меню (:775, пункты «Открыть»/«Открыть с сужением»/refile/
  properties :831-880), долгий = onOpen(true) (narrowing, S-032 FR-D1).
  `onOpen(filePath, startLine, focus)` :194; initialFocus в outline.
- Верх: `AgendaHeader` :458-542 (вызов :314-323): agenda-back (опц.),
  метка недели/дня, «/» agenda-filter-panel-button :503-522, «?»
  agenda-help-button :523-530, ☰ drawer-open :531-540. Modeline снизу
  (:426, AgendaModeline :549+).
- Правая панель: `AgendaFilterPanel.kt` — режимы TODAY/WEEK/NO_DATE
  (FilterChip :89-126), org-запрос :132-184, TODO-чипы :187-199,
  «Сбросить фильтры» :200-210. Тег-чипов нет (S-024 FR-A).
  `state.availableTags` в UiState УЖЕ есть.
- Навигации по неделям нет: WEEK всегда от state.today; в VM нет
  weekOffset/next/prev.
- Режимы AgendaMode (core/parser) — TODAY/WEEK/NO_DATE; секции
  AgendaView.sections(groups, mode) (core).

## Описание работы (чек-лист)

### FR-7: жесты (инверсия)
1. Короткий тап по строке → `onOpen(false)` (обычный режим, скролл к
   строке заголовка, БЕЗ narrowing). Долгий тап → меню.
2. Меню: «Открыть с сужением» (onOpen(true)), refile, properties;
   пункт «Открыть» (без сужения) убрать — покрыт коротким тапом.
3. Атомарность перехода (T-244) не регрессировать.

### FR-13: хром и навигация
4. `AgendaHeader` убрать целиком (метка, /, ?, ☰, agenda-back).
   Системный «Назад» — существующий роутинг; drawer — свайпом (есть).
5. Нижняя панель (над modeline): иконка ‹ (неделю назад), метка недели
   по центру («Неделя W%1$d» от смещённой недели), иконка › (вперёд),
   иконка фильтров (открывает правую панель; индикатор активного
   фильтра/запроса сохранить). testTag: `agenda-week-prev`,
   `agenda-week-next`, `agenda-week-label`, `agenda-filter-panel-button`
   (переезжает сюда). M-x FAB остаётся (не перекрывать панель).
6. VM: `weekOffset: Int = 0`, `prevWeek()/nextWeek()`; WEEK-окно
   строится от `today + 7*offset`; TODAY-подобные секции и «Просрочено»
   считаются от РЕАЛЬНОГО сегодня (не смещаются). Метка недели — от
   смещённого окна.
7. Режимы вида (заменяют чипы TODAY/WEEK/NO_DATE в панели, 3 FilterChip):
   - **Неделя** (дефолт): текущий WEEK — дневные заголовки внутри секций;
   - **Список**: все секции (Просрочено/Сегодня/На этой неделе/Без даты)
     плоским списком БЕЗ дневных заголовков; weekOffset не влияет;
   - **Даты**: записи с датами, сгруппированные по дате по возрастанию
     с дата-заголовками (формат дня как в WEEK), записи без даты —
     в конце секцией «Без даты»; weekOffset сдвигает окно недели для
     группировки (записи вне окна — в секцию «На этой неделе»/«Без даты»
     по текущей модели; исполнитель фиксирует точную семантику в отчёте).
   Презентация — в app-слое (VM/новый файл feature/agenda), core/parser
   НЕ менять (AgendaMode/AgendaView остаются для совместимости).
   Сворачивание секций (S-023) и «Просрочено свёрнуто» (T-130) сохраняются.
8. Справка «?»: контент существующего help-диалога → M-x команда
   `agenda-help` (реестр forAgenda + диспетчер AgendaScreen); кнопки «?»
   больше нет.

### FR-14: теги-чипы
9. В панели FlowRow FilterChip по `state.availableTags`
   (`agenda-filter-tag-$tag`), тап → `viewModel.toggleTag(tag)`
   (нативный путь всегда). «Сбросить фильтры» сбрасывает и теги
   (clearFilters уже есть). Счётчик modeline учитывает (существующий).

### Общее
10. JVM-тесты: weekOffset (границы недели, просрочка от реального
    сегодня), 3 режима вида (состав/порядок/заголовки), жесты-колбэки,
    теги-чипы; существующие тесты VM/секций адаптировать.
11. Instrumented (R-INSTR точечно): AgendaScreenTest — новый хром,
    жесты, режимы, теги.
12. Maestro точечно (контракт требует): `--only 00,70,75,80,85` —
    жесты/хром изменились, флоу ОБЯЗАТЕЛЬНО обновить с письменной
    трассировкой (R-TRACE); новый флоу не требуется.
13. Visual sanity light+dark: нижняя панель, режимы, теги, меню.
14. Замедления (если заметны) — числа в отчёт, НЕ оптимизировать.

## Acceptance criteria

- AC-1 (FR-7): короткий тап открывает без narrowing (баннер сужения не
  появляется, скролл к задаче есть); долгий — меню; «Открыть с
  сужением» из меню работает; T-244-атомарность не регрессировала.
- AC-2 (FR-13): верхней строки нет; ‹ › сдвигают неделю (метка
  обновляется), просрочка от реального сегодня; 3 режима вида дают
  заявленную структуру; справка в M-x; modeline/FAB сохранены.
- AC-3 (FR-14): все теги вида — чипы, toggle фильтрует нативно, сброс
  работает.
- AC-4: JVM :app:testDebugUnitTest зелёный; AgendaScreenTest зелёный;
  Maestro 00,70,75,80,85 PASS (трассировки в task-файле); visual sanity.

## Проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,70,75,80,85 --keep-emulator
```

Эмулятор переиспользовать (тёплый контур), не гасить; демоны не останавливать.

## Запреты

- core/parser (AgendaMode/AgendaView/модель) — не менять; runQuery/
  query-режим, подписки T-129, коалесинг T-247 — не ломать.
- Навигацию/BackRouting, save-pipeline, зеркало — не менять.
- Не коммитить; STATE/BACKLOG/CHANGELOG/docs/11 — зона primary.
- Перф-оптимизации в круге НЕ делать (решение владельца) — только фиксация.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: M55 (T-246/T-247 в HEAD — нативный дефолт + коалесинг).
  На: гейт M56. Параллельна T-250 (иконка, файлы не пересекаются).

## Затронутые файлы

- `app/.../feature/agenda/AgendaScreen.kt`, `AgendaViewModel.kt`,
  `AgendaFilterPanel.kt` (+ новый файл презентации режимов, если нужен)
- `app/.../feature/mx/MxCommands.kt` (agenda-help)
- `app/src/test/.../agenda/AgendaViewModelTest.kt`,
  `app/src/androidTest/.../agenda/AgendaScreenTest.kt`
- `.maestro/70,75,80,85` (трассировки обязательны)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-043 accepted, дефолты приняты владельцем |
