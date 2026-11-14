# T-132: Убрать чипы тегов с экрана повестки

- **ID:** T-132
- **Спека:** S-024 (FR-A)
- **Статус:** implemented (2026-11-14)

## Что сделано

1. `AgendaScreen.kt` — `FlowRow` рендерит только TODO-чипы, теги (`:tag:`) не рисуются.
2. Условие показа `FlowRow` изменено с `availableTodoKeywords.isNotEmpty() || availableTags.isNotEmpty()` на `availableTodoKeywords.isNotEmpty() || state.filter.isActive` — чтобы кнопка «Сбросить фильтры» была видна, даже если фильтр по тегам активен (установлен через org-запрос).
3. Модель (`AgendaFilter.tags`, `AgendaViewModel.toggleTag`, `AgendaUiState.availableTags`) **не тронута**.
4. Тест `filters_areShownAndClickable` обновлён: `agenda-filter-tag-work` → `assertDoesNotExist()`.