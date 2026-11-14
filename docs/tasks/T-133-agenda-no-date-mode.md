# T-133: Режим «Без даты» в повестке

- **ID:** T-133
- **Спека:** S-024 (FR-B)
- **Статус:** implemented (2026-11-14)

## Что сделано

1. `AgendaMode.NO_DATE` добавлен в `core/parser/.../AgendaView.kt`.
2. `AgendaView.sections(NO_DATE)` — возвращает только раздел `NO_DATE`.
3. Третий `FilterChip` «Без даты» в `AgendaScreen.kt` (после «Сегодня» и «Неделя»).
4. Строка `agenda_mode_no_date` в `strings.xml`.
5. `AgendaViewTest` — добавлен тест `no_date mode shows only no_date section` и проверка пустых групп для `NO_DATE`.