# T-352: Повестка и outline на буфере — point/mark, тап, спаны

- **ID:** T-352
- **Статус:** `todo`
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-2…FR-5, FR-7
- **Движок (R-ENGINE):** `нативно`

## Цель

Повестка и outline используют `ListBuffer` (T-351): символьный point/mark,
регион и `M-w` по тексту, тап ставит point, открытие — RET/двойной тап;
строковые курсоры этих поверхностей удалены.

## Файлы

- `app/.../feature/agenda/AgendaViewModel.kt`, `AgendaScreen.kt`, `AgendaLayout.kt`
  (AgendaCursor — удалить после миграции), `AgendaRowText.kt` (проекция строк);
- `app/.../feature/outline/OutlineViewModel.kt`, `OutlineScreen.kt`;
- `app/.../ui/list/ListCursor.kt` — удалить, если потребителей не осталось;
- тесты: JVM议程/outline VM + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс (миграция на хук инъекции);
- запрещено: save-pipeline, KeyHost/Keymap API (S-060), testTags строк, журнал.

## AC

- AC-1 (TC-3): символьный регион и `M-w` копии фрагмента в общий kill-ring;
  баннер региона — в символах.
- AC-2 (TC-4): одиночный тап ставит point (не открывает), двойной/RET открывает.
- AC-3 (AC-6 S-061): `AgendaCursor`/`ListCursor` не используются повесткой/outline;
  журнал и testTags сохранены.
- AC-4: затронутые unit/instrumented зелёные; Maestro повестки/outline точечно.

## Карта правок (разведка 2026-12-09)

- Повестка: `AgendaViewModel.kt` — `cursorKey/markKey` (~108–113), движение
  (~596–624), `setCursor/clearCursor` (~636–646), mark/region/regionText
  (~648–715), `rowTexts/rowTextOf` (~723–745); `AgendaLayout.kt` — items/types
  (~23–110), `AgendaCursor` (~423–530, удалить после миграции);
  `AgendaScreen.kt` — `inRegion/onHostCommand` (~1189–1246), рендер строк
  (~1411–1429), `AgendaRowShell` (~2004–2057, спаны point/региона сюда);
  тексты строк — `AgendaRowText.row` / `AgendaWeekText.row` (чистые JVM).
- Outline: `OutlineScreen.kt` — LazyColumn (~1727–1736), теги строк (~2042),
  KeyHost (~1363); курсора строк сейчас нет.
- Буфер: `ListBuffer` (`:core/editor`, T-351 готов). Тексты заголовков
  дней/секций/сетки extracting в чистые билдеры — часть задачи.
- **Жесты-исключения:** тап по заголовку секции = свёртка (S-023, флоу 75/85) —
  сохранить; свайпы/long-press меню не трогать (P-006 §8).
- **Maestro-миграция:** одиночный тап по строке больше не открывает → флоу,
  тапающие строки повестки/outline, переводить на двойной тап/RET. Список
  снять в начале задачи: `grep -n 'tapOn' .maestro/*.yaml` по текстам строк
  (известные: 80 «Задача из прошлого», 35/36 outline-строки; заголовки
  секций 75/85 НЕ трогать). Точечный прогон затронутых флоу обязателен.
- **Тесты:** JVM VM-тесты курсора/региона + instrumented `AgendaScreenTest`,
  `OutlineScreenTest`/Robolectric-класс; копия региона в instrumented —
  внедряемый колбэк, не системный буфер (урок T-315 ч.2).

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
.maestro/run.sh --only 00,<флоу повестки/outline> --keep-emulator --device emulator-5554
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
