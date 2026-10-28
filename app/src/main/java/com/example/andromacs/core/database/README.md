# com.example.andromacs.core.database

Room-слой: entities/DAO/database. **Только кэш/индекс** (ADR-0004), пересоздаваемый из зеркала.

- Спека: S-006 (M5).
- Статус: пакет создан в M0; реализация — M5. В M0 Room присутствует только как runtime-зависимость.
- KSP + room-compiler подключаются в M5 (ADR-0008).
