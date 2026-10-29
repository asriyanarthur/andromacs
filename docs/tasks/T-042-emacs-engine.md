# T-042: `EmacsEngine` + Noop/Fake (M7)

- **ID:** T-042
- **Статус:** todo
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

Приложение должно зависеть только от `EmacsEngine`; движок недоступен — штатное
состояние и базовые сценарии не ломаются (US-16).

## Описание работы

1. `EmacsEngine` / `EngineAvailability` (`AVAILABLE/STARTING/UNAVAILABLE`) по
   [docs/09-emacs-bridge.md](../09-emacs-bridge.md).
2. `NoopEmacsEngine`: availability UNAVAILABLE, методы возвращают
   `EngineResult.Unavailable`/ошибку без побочных эффектов.
3. `FakeEmacsEngine`: детерминированные сценарии успех/ошибка/таймаут/недоступность,
   скриптуемые ответы, `cancel`/`shutdown`, протокол версии.
4. Все методы — suspend; никаких Android-зависимостей в контракте.
5. Тесты: hello→status→file/index→agenda/build; Noop не пишет; Fake timeout/error;
   availability transitions.

## Acceptance criteria

- AC-1: Fake покрывает успех/ошибку/таймаут/недоступность детерминированно.
- AC-2: Noop не меняет файлы/состояние и возвращает Unavailable.
- AC-3: availability Flow корректен при старте/сбое/shutdown.
- AC-4: Все методы контракта реализованы и покрыты.

## Definition of done

- Стандарт; docs/09 обновлён; JVM-тесты; UI не требуется.

## Необходимые тесты

- unit: сценарии Fake, Noop, availability, cancel/shutdown.

## Риски

- Fake не должен маскировать реальные ошибки клиента; сценарии явные.
- Контракт может расшириться в M8 — версия протокола.

## Зависимости

От: T-041. На: T-043.

## Оценка сложности

M

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
