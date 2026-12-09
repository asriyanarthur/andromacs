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
