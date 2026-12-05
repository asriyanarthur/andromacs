# T-311: `C-v`/`M-v` — страницы во всех режимах

- **ID:** T-311
- **Статус:** `in-progress`
- **Milestone:** M79
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-1/FR-3
- **Движок:** `нативно` — прокрутка

## Цель

`C-v`/`M-v` листают страницу в повестке, outline, `*Occur*`, `*Clocktable*`,
результатах поиска и просмотре версии. В повестке курсор остаётся, пока
виден; уехал за край — прижимается к крайней видимой строке.

## Файлы

- `ui/keys/PageScroll.kt` (новый) — `pageRows(visible) = max(1, visible − 2)`;
- `feature/agenda/AgendaScreen.kt` — обработка и клампинг курсора;
- `feature/outline/OutlineScreen.kt`, `feature/occur/OccurScreen.kt`,
  `feature/clocktable/ClocktableScreen.kt`, `feature/search/SearchScreen.kt` —
  `LazyListState.animateScrollBy(viewport × pageRows/visible)`;
- `feature/versions/FileVersionsScreen.kt` — `ScrollState.animateScrollBy`.

## Контракт

1. `PageScroll.pageRows` — чистая; перекрытие 2 строки.
2. Списки: смещение = `viewportPx − 2 × rowHeight` (оценка по видимым
   элементам), клампится `LazyListState`; без пересборки.
3. Повестка: после анимации перечитать `layoutInfo.visibleItemsInfo`; если
   строка курсора не видна — `onCursorMove` на крайнюю видимую (без второго
   автоскролла).
4. Редактор — без изменений (S-047).
5. Журнал `ui.<screen>.key command=scroll-up-command|scroll-down-command`.

## AC

- AC-1: JVM — `pageRows` (мало строк → 1).
- AC-2: instrumented — страница на каждой поверхности, клампинг на границах.
- AC-3: повестка — курсор виден после `C-v`/`M-v` на любой позиции.
- AC-4: наборы зелёные; `check.sh`, `docs-lint`; visual.

## Проверки

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest --tests "*PageScroll*"
./gradlew :app:connectedDebugAndroidTest
```

## Запреты

- Не трогать `C-v` в редакторе и системную вставку в полях.
- Не менять автоскролл «следуй за курсором» (T-307).
