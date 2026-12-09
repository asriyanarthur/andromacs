# T-353: Occur, clocktable, поиск, версия — тот же буферный контракт

- **ID:** T-353
- **Статус:** `todo`
- **Milestone / связь:** M83 / [S-061](../specs/S-061-buffer-lists.md) FR-2, FR-5, FR-6
- **Движок (R-ENGINE):** `нативно`

## Цель

Остальные списковые поверхности на `ListBuffer`: point/mark/регион, спаны,
тап→point; clocktable (один Text) — скролл к point по высоте строки;
поиск — фокус поля не перехватывает буквы; версия — read-only буфер.

## Файлы

- `app/.../feature/occur/OccurScreen.kt`, `OccurViewModel.kt`;
- `app/.../feature/clocktable/ClocktableScreen.kt`, `ClocktableUi.kt`;
- `app/.../feature/search/SearchScreen.kt`, `SearchViewModel.kt`;
- `app/.../feature/version/` (просмотр версии);
- тесты: instrumented соответствующих экранов + JVM VM;
- запрещено: isearch-reveal T-333 (сохранить), save-pipeline, testTags.

## AC

- AC-1 (TC-5): поиск — буквы в поле запроса не двигают point; clocktable —
  скролл к point; occur/версия — регион и `M-w`.
- AC-2: уроки T-315 ч.2 учтены (копия в instrumented — внедряемый колбэк, не
  системный буфер; clocktable — не LazyColumn).
- AC-3: затронутые тесты зелёные; Maestro occur/clocktable/поиска точечно.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<затронутые>
.maestro/run.sh --only 00,<флоу> --keep-emulator --device emulator-5554
```

## История

| Дата | Что |
|---|---|
| 2026-12-09 | Создано по S-061 (R-TASK). Круги: 0. |
