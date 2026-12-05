# T-302: IME повестки не перекрывает файловый drawer (ревью M73 D-3)

- **ID:** T-302
- **Статус:** `in-progress` (реализовано 2026-12-05, задеплоено
  `1d621c6`; AC-1…AC-4 подтверждены проверками, AC-5 — dogfood владельца;
  M74 закрывает primary подтверждением)
- **Milestone / связь:** M74 / ревью [S-054](../specs/S-054-tags-exclude-from-inheritance.md) D-3
  ([отчёт](../reviews/S-054-review-tags-exclusion.md)); поведение S-053 FR-9
- **Движок:** `Rust/нативно` (UI-слой Compose, Org-семантика не затрагивается)

## Цель

Клавиатура повестки (S-053 FR-9: поднимается сама при входе) не должна
перекрывать нижнюю часть файлового drawer ни при каком пути открытия.
Сейчас IME-подавление повестки учитывает только mx-палитру/панель фильтров/
диалог дат (`AgendaScreen.kt`: `dialogOpenNow`/`dialogOpen`), а файловый
drawer — нет: (а) открытие edge-жестом самого drawer не проходит через
drag-путь повестки с `keyboard?.hide()`; (б) перезапрос IME после обновления
списка (`LaunchedEffect(state.groups, …)`) поднимает клавиатуру поверх
открытого drawer. Тест-обход задокументирован (testing-flaky п.20, T-301);
продуктовый долг не отслежен — ревью M73 D-3.

## Файлы

- `app/src/main/java/com/example/andromacs/feature/agenda/AgendaScreen.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/agenda/AgendaScreenTest.kt`
- `.maestro/00_setup_folder.yaml`, `.maestro/109_tags_exclude_inheritance.yaml`
  (снять тест-обход IME — продуктовый фикс должен делать его ненужным)
- `docs/testing-flaky.md` (п.20 — обновление: продуктовый фикс T-302)
- Запрещено: прочий продуктовый код; wire/мост; спеки S-054/S-053.

## Контракт

1. `AgendaRoute` и внутренняя `AgendaScreen`: новый параметр
   `fileDrawerOpen: Boolean = false` (hoisted `drawerOpen` AppRoot,
   `AppRoot.kt:239` — `drawerState.targetValue == DrawerValue.Open`;
   на широких экранах permanent-drawer не меняет drawerState → false).
2. `fileDrawerOpen` входит в три условия подавления ввода повестки:
   - `keysBlocked` (~627): аппаратные буквы не исполняют команды повестки,
     пока открыт файловый drawer (ввод принадлежит его полю фильтра);
   - `dialogOpenNow` (~658): перезапрос IME после обновления списка
     (`LaunchedEffect(state.groups, …)`) не поднимает клавиатуру поверх drawer;
   - `dialogOpen` (~713): открытие drawer ЛЮБЫМ путём гасит клавиатуру и
     отдаёт фокус корню (существующий эффект); закрытие — возврат клавиатуры
     держателю ввода (паттерн T-292, без изменений).
3. `AppRoot`: `AgendaRoute(..., fileDrawerOpen = drawerOpen)`.
4. Maestro 00/109: убрать обход `tapOn "Фильтр по имени или пути" +
   hideKeyboard`; маркер открытия drawer вернуть «Обновить список»
   (канонический паттерн до T-301); repeat-while оставить. Комментарии
   обновить (фикс T-302, обход снят).
5. testing-flaky п.20: дополнение «продуктовый фикс T-302 (M74): drawer
   входит в условия подавления IME; обход снят с 00/109».

## AC

- AC-1: с поднятой клавиатурой повестки swipe открывает drawer — «Обновить
  список» видим БЕЗ тестового обхода (device: Maestro 00/109 зелёные).
- AC-2: обновление повестки при открытом drawer не поднимает клавиатуру
  снова (эффект `state.groups` early-return по `dialogOpenNow`).
- AC-3: аппаратная буква при открытом drawer не двигает курсор повестки
  (instrumented: `fileDrawerOpen=true` → `onCursorMove` не вызван).
- AC-4: закрытие drawer возвращает клавиатуру держателю ввода (T-292
  паттерн не сломан; существующие agenda-тесты зелёные).
- AC-5: JVM `:app:testDebugUnitTest` зелёный; connected `AgendaScreenTest`
  зелёный; Maestro `--only 00,109` зелёный; visual sanity light+dark.

## Проверки

- `. scripts/env.sh && ./gradlew :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.agenda.AgendaScreenTest`
- `.maestro/run.sh --only 00,109` (обход снят — прогон доказывает фикс)
- `./scripts/visual-sanity.sh`
- НЕ запускать: полный сьют, check-90 (быстрый режим).

## Dogfood

- Владелец: повестка (клавиатура поднята) → свайп слева → drawer открыт,
  «Обновить список» виден сразу; тап файла работает; «Назад» закрывает
  drawer, клавиатура возвращается. Деплой — этим же блоком (R-DEPLOY).

## Запреты

- Не менять логику T-292 (возврат фокуса после панели) и FR-9 (авто-IME
  при входе) — только добавить drawer в условия подавления.
- Не рефакторить соседний код (R-DISCIPLINE); drag-путь (~844) оставить.

## История

| Дата | Что |
|---|---|
| 2026-12-05 | Создано по ревью M73 D-3 (minor, продуктовый долг); исполнитель — primary |
