# com.example.andromacs.core.mirror

Зеркало файлов и синхронизация: MirrorStore, MirrorSyncEngine, FileStateStore,
MirrorSyncWorker, политика конфликтов.

- Спека: S-003 (M2), S-005 (write-back, M4).
- Статус: пакет создан в M0; реализация — T-016…T-020 (M2).
- Инварианты: зеркало пересоздаваемо; внешние файлы не удаляются; только относительные пути (traversal-защита).
