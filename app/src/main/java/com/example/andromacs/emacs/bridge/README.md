# com.example.andromacs.emacs.bridge

Контракт Emacs-моста: `EmacsEngine`, state machine доступности, клиент протокола (JSON-RPC/NDJSON), `FakeEmacsEngine`, `NoopEmacsEngine`.

- Спека: S-008 (M7); реальная интеграция — M8.
- Статус: пакет создан в M0; реализация контракта — M7.
- Сериализация/кодеки — в чистый JVM-модуль (ADR-0009).
- Ограничения: только локальный канал, path whitelist зеркала, никакого сетевого I/O (ADR-0006, ADR-0010).
