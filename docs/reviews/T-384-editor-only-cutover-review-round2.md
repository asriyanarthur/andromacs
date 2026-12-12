# R-REVIEW-IND: T-384 Editor-only cutover — круг 2

**Вердикт: PASS — 0 blocker / 0 major / 0 minor.**

Проверены `build/review-t384/fix-round1.patch`, S-066, T-383, T-384 и исходный отчёт. Изменён только этот новый отчёт.

- **M-1 закрыт.** Прежний refresh key теперь хранится в per-path `EditorViewModel.lastRefreshKey`; route-local `remember` удалён. `EditorRoute` передаёт ключ в `loadOnEnter`, а `EditorRouteRefreshTest` действительно удаляет route из composition и возвращает его при неизменной revision: clean buffer перечитывается, dirty buffer и число загрузок сохраняются. Заявленный результат route-теста — 2/2 PASS.
- **m-1 закрыт.** Ветка без Loaded теперь присваивает `pendingJumpLine = startLine`, включая `null`, и одновременно очищает pending focus. Тест начинается именно с failed `loadOnEnter(2, true)` и проверяет отсутствие narrowing и `selectionRequest` после ordinary reopen.
- **m-2 закрыт.** `BufferListSaver` отклоняет special slots и legacy-токены `OUTLINE`/`EDITOR`; regression-тест использует исходную парную последовательность и требует `null`, поэтому фантомные file buffers больше не создаются.

Новых регрессий в исправлениях не найдено: forced reload по-прежнему ограничен clean buffer, новых write-path/autosave нет, one-shot focus/release semantics не ослаблены. Независимый повторный запуск тестов в этом ревью не выполнялся.
