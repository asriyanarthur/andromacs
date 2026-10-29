# T-044: Интеграция Noop/Fake и закрытие M7 (M7)

- **ID:** T-044
- **Статус:** done (wiring/статус написаны; Android/Compose не проверялись — нет SDK)
- **Milestone:** M7
- **Связь со спецификацией:** S-008

## Контекст

Финальная задача M7: приложение использует `EmacsEngine` через контейнер, по умолчанию
Noop; статус движка виден, базовые сценарии не зависят от Emacs.

## Что сделано (2026-10-29)

### Wiring

- `AppContainer.emacsEngine: EmacsEngine = NoopEmacsEngine()` — единый seam для M8.
- `:app` зависит от `:core:emacs` (внутренняя зависимость, без новых внешних).
- Никакого запуска процессов/сокетов; M7 остаётся контрактом.

### Статус в UI

- `FolderSetupRoute` собирает `emacsEngine.availability` (initial STARTING).
- В шапке списка файлов — компактная строка:
  «Emacs-движок: доступен / запускается / недоступен» (`emacs-status`).
- Недоступность — информационная, error-цвет; ничего не блокирует.
- `FolderSetupScreen` принимает `emacsAvailability` (default null) — тесты/превью
  работают без движка.

### Интеграционные точки (M8)

- `AppContainer.emacsEngine` — заменить Noop на `EmacsEngineClient` за feature flag.
- `agenda/build` — первый planned semantic path (T-048); сейчас нативный agenda не
  зависит от Emacs.
- Статус/настройки движка — T-047.
- Реальный транспорт — T-045.

### Тесты

- JVM `:core:emacs:test` — **30 тестов, 0 ошибок** (T-041…T-043).
- `:core:io` 200, `:core:parser` 157, `:core:editor` 41.
- App: `FolderSetupScreenTest` +1 (emacs unavailable status), всего 14; **не запускался**
  (нет SDK). `:app` не компилировался.
- `./scripts/check.sh` — SUCCESS (Android skip).

## Acceptance criteria

- AC-1: Приложение работает с Noop без изменений base UX — ✅ по коду; Android unverified.
- AC-2: Статус движка виден и обновляется через availability — ✅ UI-код; не запускался.
- AC-3: Включение Fake не ломает файлы/SAF — ✅ Noop/Fake не пишут; Android wiring unverified.
- AC-4: JVM-тесты M7 зелёные; реальный Emacs не требуется — ✅.

## Definition of done

- M7 закрыт с оговоркой Android/UI unverified; docs обновлены; дерево чистое.

## Необходимые тесты

- JVM core: 30 — ✅.
- App wiring/status — заготовка, не запускалась.

## Риски

- `:app`/Compose/DataStore wiring не компилировались без SDK.
- Статус-строка занимает место в шапке файлов; на узком экране возможен перенос.
- Noop — единственный реально подключённый engine; Fake/Client не в UI.
- Реальный транспорт/настройки — M8.

## Зависимости

От: T-043. На: M8.

## Оценка сложности

M

## Затронутые файлы

- `app/build.gradle.kts`, `app/.../AppContainer.kt`,
  `app/.../feature/files/FolderSetupScreen.kt`, `MainActivity.kt`, strings
- app instrumented test, docs/09/S-008/STATE/BACKLOG/CHANGELOG/roadmap

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M7 по S-008) |
| 2026-10-29 | Реализовано: `AppContainer.emacsEngine=Noop`, статус в Files, seam/точки M8; M7 закрыт с оговоркой. |
