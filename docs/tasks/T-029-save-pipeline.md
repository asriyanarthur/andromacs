# T-029: Save pipeline: зеркало → SAF, ревизии

- **ID:** T-029
- **Статус:** todo
- **Milestone:** M4
- **Связь со спецификацией:** S-005

## Контекст

Сохранение должно пройти путь «буфер → зеркало → проверка внешнего fingerprint → SAF»
и не блокировать UI. `FileStateStore`/`MirrorStore` (T-017/T-018) уже дают ревизии и
манифест, `SafMirrorContentSource` — чтение SAF; записи через SAF ещё нет.

## Описание работы

1. Чистая политика `SavePlan`/`SavePolicy` (JVM): решение save/conflict/error по
   сохранённому fingerprint (`FileStateStore`) и текущему fingerprint SAF; без Android.
2. `SafFileWriter` (`:app`): `openOutputStream` с `"wt"`, temp sibling + rename где
   поддерживается; fallback — прямая запись после бэкапа содержимого в зеркало.
3. `SaveCoordinator` (`:app`, IO-диспетчер): запись в зеркало (атомарно) → проверка
   ревизии/fingerprint → запись SAF → пересчёт fingerprint, bump revision/manifest,
   обновление `MirrorStatus`/UI; ошибки провайдера — явный state.
4. UI: кнопка «Сохранить», прогресс, ошибка с предложением повторить/«Сохранить как»
   (последнее — только если поддержано; иначе явное сообщение).

## Acceptance criteria

- AC-1: успешное сохранение проходит путь зеркало→SAF, ревизия/fingerprint обновляются.
- AC-2: повторное сохранение без внешних изменений не создаёт конфликт.
- AC-3: сбой SAF (нет rename/ошибка) не теряет данные: зеркало/бэкап остаются, UI
  показывает ошибку; всё вне main thread.
- AC-4: unit-тесты политики и pipeline с fake SAF (без Android-контекста, где возможно).

## Definition of done

- Стандарт; JVM-часть зелёная; app/instrumented — честно «не проверено», если нет SDK.
- Docs: S-005, docs/07 (стратегия записи), STATE/BACKLOG/T-029/CHANGELOG.

## Необходимые тесты

- unit: матрица save/conflict/error, атомарная стратегия/fallback (fake SAF).
- instrumented: запись в реальный SAF-провайдер (позже).

## Риски

- Провайдеры без rename → fallback может быть неатомарным; всегда бэкап в зеркале.
- Гонка с фоновым sync (WorkManager) → сериализовать через существующий mutex/очередь.
- OQ-007 (BOM/переносы) — сохранять исходный стиль.

## Зависимости

От: T-027, T-028. На: T-030, T-032.

## Оценка сложности

L

## Затронутые файлы

- `core/io`/`:core:editor` (чистая политика), `app/.../core/mirror` + `feature/editor`
- tests, docs/07

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M4 по S-005) |
