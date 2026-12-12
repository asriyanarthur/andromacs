# R-REVIEW-IND: T-384 Editor-only cutover — круг 3

**Вердикт: PASS — 0 blocker / 0 major / 0 minor.**

Проверены `build/review-t384/fix-round2.patch` и отчёт круга 2. Изменён только этот новый отчёт.

- **Новый delta корректен.** `pendingJumpFromExplicitRequest` устанавливается только для `jumpToLine()` во время Loading и сбрасывается после применения либо при `releaseBuffer()`. Route-навигация с непустым `startLine` перезаписывает pending jump и снимает explicit-признак. Ordinary reopen без строки очищает route-owned failed jump, но сохраняет независимый explicit occur jump до загрузки. Гонки двух одинаково приоритетных целей или нового stale-intent пути в этой схеме не найдено.
- **M-1 остаётся закрыт:** per-path `lastRefreshKey`, route disposal/re-entry и clean/dirty same-revision guards не изменены.
- **m-1 остаётся закрыт в обоих направлениях:** failed focused navigation не оставляет jump/focus при ordinary reopen; released occur jump больше не теряется. Тест `EditorInitialFocusTest` по-прежнему проверяет пустой `selectionRequest`; существующий `EditorViewModelOccurTest` покрывает reopen jump.
- **m-2 остаётся закрыт:** legacy `OUTLINE`/`EDITOR` tokens отклоняются Saver-ом и не превращаются в файловые буферы.

Новых записей, autosave, dirty-data или навигационных регрессий в delta не найдено. Заявленные зелёные `EditorViewModelOccurTest` и `EditorInitialFocusTest` учтены; независимый повторный запуск в этом ревью не выполнялся.
