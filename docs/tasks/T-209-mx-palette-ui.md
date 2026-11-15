# T-209: M-x в outline — полоса, палитра BottomSheet, pending-цель, поиск вниз

- **ID:** T-209
- **Статус:** `done` (2026-11-15; реализация — subagent, прогон instrumented/Maestro — T-211)
- **Milestone:** M45
- **Связь со спецификацией:** S-038 (FR-M1…M5, FR-T, FR-F, TC-3, TC-5, TC-6)

## Контекст

T-208 дал `FuzzyMatch` (:core:parser). Outline после M44: строки без шеврона,
«…», меню строки (фокус/fold/TODO-DONE/clock-in/refile/properties), ⋮-меню
(свернуть/развернуть все, сузить, Emacs-запрос, clock-out, версии), панель
inplace-поиска СВЕРХУ списка (S-037), VM: `rows`, `cycleTodoKeyword`,
`toggleFolding`, `toggleFocus`, `collapseAll/expandAll`, `clearNarrowing`,
`clockIn/clockOut`; narrowing-фокус переразрешается через `resolveFocus`
(OutlineContent, `focusedLine`). Задача — M-x-инфраструктура: 14 команд
(org-schedule/org-deadline придут в T-210 — реестр должен позволять
добавление без переделки), полоса внизу, sheet, pending-режим цели,
панель «Найти» переезжает вниз.

Перед кодом прочитай: OutlineScreen.kt ЦЕЛИКОМ (структура Scaffold/OutlineContent/
OutlineRow/backGuard SideEffect в OutlineRoute), OutlineViewModel.kt,
AppRoot.kt (как подключается OutlineRoute и навигация S-026: Screen.Agenda,
Screen.Capture), feature/mx — новый пакет.

## Описание работы

1. **`feature/mx/MxCommand.kt` + `MxCommands.kt` (новые):**
   `MxCommand(id: String, kind: Kind {HEADING, FILE}, descriptionRes: Int,
   aliases: List<String> = emptyList())`; `MxCommands.ALL` — 14 команд v1
   (S-038 §2: 7 строчных без schedule/deadline: org-todo, org-clock-in,
   org-refile, org-set-property, org-narrow-to-subtree, org-cycle; файловые:
   org-clock-out, outline-hide-suball, org-show-suball, widen,
   isearch-forward, org-match-sparse-tree, org-agenda-list, org-capture);
   `filter(all: List<MxCommand>, query: String): List<MxCommand>` —
   FuzzyMatch.rank по id+aliases; пустой query — входной порядок (строчные,
   затем файловые); алиасы — из FR-M5. Реестр открытый: T-210 допишет
   org-schedule/org-deadline в ALL.
2. **`feature/mx/MxBar.kt` + `MxPaletteSheet.kt` (новые):** полоса 48 dp
   (`surfaceVariant`, «M-x» AppMono + подсказка `mx_bar_hint`, testTag
   `outline-mx-bar`/`outline-mx-open`); `ModalBottomSheet` (testTag
   `outline-mx-sheet`): поле `outline-mx-input` (префикс/лейбл «M-x»,
   автофокус, rememberSaveable-запрос), список пунктов (id моно + описание;
   testTag `outline-mx-item-<id>`), пусто → `outline-mx-empty`
   («Нет такой команды»). Выбор → onCommand(command), sheet закрывается.
3. **OutlineScreen — раскладка:** порядок в контент-Column: баннеры ошибок →
   Box(weight 1f, список) → **панель «Найти» (если findOpen)** → **MxBar
   (если Loaded && rows.isNotEmpty())**. Панель поиска переносится без
   изменений поведения/тегов (FR-F1). MxBar в Error/Loading/пустом списке —
   скрыт.
4. **Pending-режим (FR-T):** VM: `_pendingCommandId: MutableStateFlow<String?>`
   + `pendingCommandId` + `setPendingCommand(id: String?)` (лог `ui.mx.command`
   пишется при ВЫПОЛНЕНИИ, `ui.mx.cancel` — при сбросе непустого pending;
   запрос палитры не логируется). Диспетчер команд — одна функция в
   OutlineScreen: FILE → сразу (соответствующий колбэк + `ui.mx.command`
   `target=file`); HEADING → цель = `resolveFocus(document.roots,
   narrowing.focus)` если фокус активен и переразрешён (выполнить сразу,
   `target=narrow-focus`), иначе `setPendingCommand(id)`. В pending: баннер
   под top bar (testTag `outline-mx-target-banner`, текст `mx_target_banner`
   «%1$s: тапните строку», кнопка «Отмена» `outline-mx-target-cancel`);
   короткий тап строки в OutlineRow при pending → выполнить команду на её
   headline (`target=row`) вместо меню; долгий тап/остальное — без изменений.
   Back (backGuard в OutlineRoute): приоритет — pending → narrowing → выход.
5. **Навигация (FR-T5):** новые опциональные параметры OutlineRoute/
   OutlineScreen `onOpenAgenda: (() -> Unit)? = null`,
   `onOpenCapture: (() -> Unit)? = null` → команды org-agenda-list/org-capture;
   `null` → команды фильтруются из списка. Проводка в AppRoot.kt (typed-навигация
   S-026 — как существующие переходы; agenda — pop/navigate к Screen.Agenda,
   capture — push Screen.Capture).
6. **Маппинг HEADING-команд:** org-todo→`cycleTodoKeyword`, org-clock-in→
   `clockIn`, org-refile→`onRefile(headline)`, org-set-property→
   `onProperties(headline)`, org-narrow-to-subtree→ фокус уже на нём → no-op,
   иначе установить фокус (существующий `toggleFocus` вызываетсЯ только если
   он НЕ на этом заголовке), org-cycle→`toggleFolding`. FILE: org-clock-out→
   `onClockOut`, outline-hide-suball→`onCollapseAll`, org-show-suball→
   `onExpandAll`, widen→`onClearNarrowing`, isearch-forward→`findOpen=true`,
   org-match-sparse-tree→`narrowDialogOpen=true`.
7. **Строки (values/strings.xml, ru):** `mx_bar_hint` «команды org-mode»,
   `mx_empty`, `mx_target_banner` «%1$s: тапните строку», `mx_cancel`
   «Отмена», `mx_desc_*` — 14 описаний (например `mx_desc_org_todo`
   «Цикл состояния TODO/DONE», `mx_desc_outline_hide_suball` «Свернуть все
   поддеревья», `mx_desc_isearch_forward` «Найти в открытом файле» …).
8. **Журнал:** `ui.mx.open` (открытие sheet), `ui.mx.command` (id, target),
   `ui.mx.cancel` (id).
9. **Тесты:** JVM `MxCommandsTest` (≥5, TC-3: пустой query — порядок и
   состав 14; «hide»→outline-hide-suball первым; алиас «повестка»→
   org-agenda-list; «zzz»→пусто; фильтр недоступных навигационных);
   instrumented `OutlineScreenTest` (TC-5: полоса видна в Loaded/скрыта в
   Error; тап→sheet; ввод «todo»→пункт org-todo; строчная команда без фокуса
   →баннер→тап строки→выполнено (org-todo через fake/колбэк); «Отмена»→
   баннер исчез; панель «Найти» ниже списка) — ТОЛЬКО компиляция
   `:app:compileDebugAndroidTestKotlin`. Maestro `.maestro/39a_mx_palette.yaml`
   (новый, TC-6: demo.org → M-x → «hide» → hide-suball → свёрнуто («…»/потомки
   скрыты) → M-x → «isearch» → панель «Найти» видна → ✕ → M-x → «cycle» →
   баннер → тап «Заголовок один» → потомки скрыты; образцы шагов — 38/39).
   НЕ запускать.
10. **CHANGELOG** + статус/история файла задачи.

## Acceptance criteria

- AC-1: полоса M-x внизу при Loaded; sheet с 14 командами; fuzzy по id+алиасам (TC-3).
- AC-2: файловые — сразу; строчные — фокус narrowing иначе pending+тап; баннер/«Отмена»/Back (FR-T1…T4).
- AC-3: панель «Найти» — внизу над полосой; поведение S-037 не изменилось (существующие тесты зелёные).
- AC-4: журнал `ui.mx.*` без текста запросов.
- AC-5: `:app:testDebugUnitTest`, `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` зелёные.

## Definition of done

- AC выполнены; обновлены этот файл, CHANGELOG; коммит primary:
  `feat(outline): командная панель M-x — fuzzy-палитра и поиск внизу (S-038, T-209)`.

## Необходимые тесты

- JVM ≥5; instrumented ≥6 (компиляция здесь, прогон T-211); Maestro 39a (прогон T-211).

## Риски

- ModalBottomSheet + автофокус поля: если requestFocus капризничает —
  `LaunchedEffect { focusRequester.requestFocus() }` в runCatching (паттерн M43).
- taп по строке в pending должен ОБГОНЯТЬ combinedClickable.onClick —
  параметр-лямбда onClick в OutlineRow (pending != null → выполнить команду).
- AppRoot-проводка agenda/capture — читать существующие колбэки (drawer/поиск),
  не изобретать навигацию заново.

## Зависимости

- От: T-208; на: T-210 (реестр+диспетчер расширяются), T-211.

## Оценка сложности

L

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/feature/mx/{MxCommand.kt, MxCommands.kt, MxBar.kt, MxPaletteSheet.kt}` (новые)
- `app/src/main/java/com/example/andromacs/feature/outline/{OutlineScreen.kt, OutlineViewModel.kt}`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/mx/MxCommandsTest.kt` (новый)
- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineScreenTest.kt`
- `.maestro/39a_mx_palette.yaml` (новый)
- `CHANGELOG.md`

## Запреты

- Не реализовывать org-schedule/org-deadline (T-210) — в реестре их пока нет.
- Не менять :core:* (T-208 готов), панель «Найти» внутренне (только позиция),
  меню строки/⋮-меню (содержимое).
- Не запускать эмулятор/instrumented/Maestro/assembleDebug; НЕ коммитить;
  демоны Gradle остановить после проверок.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-15 | Создано (primary) |
| 2026-11-15 | Реализовано: `feature/mx` (`MxCommand`, `MxCommands` 14 команд, `MxBar`, `MxPaletteSheet`), диспетчер + pending в `OutlineScreen`/`OutlineViewModel`, панель «Найти» внизу, `onOpenAgenda`/`onOpenCapture` в `OutlineRoute`/`AppRoot`, строки `mx_*`, тесты `MxCommandsTest` (10) / `OutlinePendingCommandTest` (4) / instrumented `OutlineScreenTest` (+7, компиляция), Maestro `39a_mx_palette.yaml`. Гейты: `:app:testDebugUnitTest` 515/0, `:app:compileDebugAndroidTestKotlin`, `:app:lintDebug` — зелёные |
| 2026-11-15 | Отклонения (в отчёте): добавлены строки `mx_prefix` (M-x, non-translatable), `mx_input_hint` (плейсхолдер) и `mx_input_description` (contentDescription поля для E2E). По ревью: `backGuard.active = narrowing.isActive \|\| pendingCommandId != null` (FR-T3/§8 — Back снимает pending раньше narrowing и выхода) + instrumented-тест `systemBack_cancelsTheTapARowModeBeforeLeavingTheFile` |
| 2026-11-15 | Фикс порядка шагов в `.maestro/39a_mx_palette.yaml` по ревью: блок `org-cycle` (toggle) перенесён сразу после `org-show-suball` — иначе после `outline-hide-suball` он РАЗВОРАЧИВАЛ «Задачу два» и финальные assertNotVisible падали; нумерация/комментарии блоков и intro-заголовок приведены к новому порядку |

## Чеклист реализации

- [x] 1. `feature/mx/MxCommand.kt` + `MxCommands.kt` (14 команд, открытый `ALL`, `filter`)
- [x] 2. `MxBar.kt` + `MxPaletteSheet.kt` (48 dp, `surfaceVariant`, sheet с автофокусом)
- [x] 3. Раскладка OutlineScreen: баннеры → список → «Найти» → MxBar
- [x] 4. Pending-режим: VM + баннер + «Отмена» + короткий тап строки + Back-приоритет
      (pending → narrowing → выход; `backGuard.active` учитывает pending)
- [x] 5. Навигация `onOpenAgenda`/`onOpenCapture` (+ фильтрация при `null`)
- [x] 6. Маппинг HEADING/FILE-команд (narrow-to-subtree — не toggle)
- [x] 7. Строки ru (`mx_*`, 14 описаний)
- [x] 8. Журнал `ui.mx.open/command/cancel` (запрос не пишется)
- [x] 9. Тесты JVM + instrumented (компиляция) + Maestro `39a` (прогон — T-211)
- [x] 10. CHANGELOG + этот файл
