# T-056: M9 — интеграция, QA и закрытие проекта (M9)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-056
- **Статус:** done (JVM-регресс выполнен; Android/Compose/SAF/реальный Emacs не проверены — нет SDK)
- **Milestone:** M9
- **Связь со спецификацией:** S-009

## Контекст

Финальная задача проекта: фактический регресс JVM-части, аудит консистентности
навигации/DI/документации и закрытие M9/M1–M9. Новой функциональности не добавлялось.

## Регресс (факт, 2026-10-29)

- `./gradlew --version` — Gradle **8.14.6**, Kotlin 2.0.21 (Gradle), JVM **17.0.20**
  (Homebrew). Замечание: без `JAVA_HOME`/PATH `./gradlew` не находит Java — `check.sh`
  сам локализует JDK 17, прямой вызов требует `JAVA_HOME`.
- `./gradlew tasks` (конфигурация без SDK) — **BUILD SUCCESSFUL**.
- `./scripts/check.sh` — **SUCCESS**, Android-часть честно пропущена
  (`SDK location not found`); скрипт гоняет **все четыре** JVM-модуля:
  `:core:io:test :core:parser:test :core:editor:test :core:emacs:test` — правок не
  потребовалось.

| Модуль | Тесты | Failures | Errors | Skipped |
|---|---:|---:|---:|---:|
| `:core:io` | 219 | 0 | 0 | 0 |
| `:core:parser` | 176 | 0 | 0 | 0 |
| `:core:editor` | 92 | 0 | 0 | 0 |
| `:core:emacs` | 86 | 0 | 0 | 0 |
| **Итого JVM** | **573** | **0** | **0** | **0** |

- `:app` (JVM unit, Robolectric, DataStore) и `androidTest` (Compose) **не
  компилировались и не запускались** — нет Android SDK/эмулятора.
- `git log --oneline | wc -l` — **146** коммитов на момент начала T-056
  (+ финальные коммиты задачи); `git status` — чисто после каждого коммита.

## Аудит консистентности (находки и правки)

- **Навигация `MainActivity`:** ветки `captureTemplates → properties → refile →
  settings → capturing → searching → agenda → files/outline → editor` достижимы,
  флаги `openedFromSearch`/`openedFromAgenda`/`refreshKey`/session-ключи согласованы;
  после refile/properties outline перечитывается (`outlineRefresh`).
- **Найдено и исправлено:** системная кнопка «Назад» обрабатывалась только в
  Outline/Editor — на Search/Agenda/Capture/Settings/Properties/Refile/CaptureTemplates
  она закрывала Activity. Добавлен `BackHandler(onBack)` во все маршруты (мелкая
  правка UI-навигации, логика не менялась).
- **Найдено и исправлено:** в `AppContainer` остался дублирующий KDoc-блок от T-048
  над `emacsMirrorIndexer` (документация, не код).
- **Wiring `AppContainer`:** один `mirrorMutex` для sync/save/refile/properties/clock;
  `safSavePipeline` — единственный writer; `applicationScope` для fire-and-forget
  уведомлений движка; `emacsEngines`/`emacsAgendaSource` резолвят текущий движок;
  базовые экраны не зависят от движка (ADR-0005).
- **Документация:** `BACKLOG` — все задачи T-001…T-056 done; `STATE` обновлён;
  `CHANGELOG` содержит разделы M0…M9; `roadmap` M9 закрыт. Спека S-009 переведена в
  implemented с оговоркой.
- **Решение по AC-4:** отдельная декомпозиция M10 **не создавалась** — по решению
  пользователя T-056 закрывает проект. Возможные направления зафиксированы в
  `docs/BACKLOG.md` («Дальше») и `OPEN-QUESTIONS`, без спек/задач (SDD: спека перед
  задачами; M10 начнётся с новой спеки).

## Закрытие

- **M9 закрыт**; S-009 → implemented (Android/Compose/SAF/реальный Emacs — не
  проверены). M1–M9 считаются реализованными на уровне кода и JVM-тестов.
- `docs/STATE.md`: итоговый статус + чеклист первого прогона с Android SDK.
- `README.md`: статус M9 (код готов, Android-сборка не проверена).
- `docs/14-roadmap.md`: M9 ✅, итог роадмапа.

## Чеклист первого прогона с SDK (порядок)

1. `./gradlew :app:compileDebugKotlin` + KSP/Room generation (первый реальный шанс
   найти ошибки компиляции `:app`, которых не видит JVM-часть).
2. `./gradlew :app:testDebugUnitTest` — все VM/DataStore/Robolectric-тесты
   (`FolderSetupViewModelTest`, `OutlineViewModelTest`, `Editor…`, `Search…`,
   `Agenda…`, `Settings…`, `Refile…`, `Properties…`, `Capture…`,
   `DataStore…RepositoryTest`).
3. `./gradlew lint` и `assembleDebug`.
4. Эмулятор/устройство: SAF-выбор папки → скан → список → outline → editor →
   save/конфликт → поиск → agenda (native) → capture (inbox и шаблон) → refile →
   properties → clocking → links (file/internal/external/id) → настройки
   (Emacs off/on, шаблоны capture).
5. Фоновые сценарии: WorkManager sync/index, отзыв разрешения, смена папки.
6. Emacs-sidecar: реальный `emacs_engine_command`, статус/hello, `agenda/build`,
   `file/index`/`file/changed`, freshness/stale — только вручную.
7. Проверить permission-манифест (нет INTERNET) и поведение system back на всех
   экранах (правка T-056).

## Acceptance criteria

- AC-1: T-050…T-055 done, `check.sh` зелёный — ✅.
- AC-2: регресс-чеклист M1–M9 зафиксирован выше/в STATE (что проверено JVM и что нет) — ✅.
- AC-3: M9 закрыт с честной оговоркой Android/UI — ✅.
- AC-4: M10-декомпозиция — **не делалась осознанно** (проект закрыт по решению
  пользователя); направления отмечены в BACKLOG/OPEN-QUESTIONS — ✅ (с изменением
  формулировки).

## Definition of done

- docs/tasks/T-056, STATE, BACKLOG, CHANGELOG, roadmap, S-009, README обновлены.
- `./scripts/check.sh` ✅; дерево чистое.

## Риски

- `:app` ни разу не компилировался: возможны ошибки в Compose/навигации/DI, которые
  выявит только SDK-прогон.
- Реальный Emacs-процесс/транспорт, SAF-запись и WorkManager не проверялись.
- Семантика Org-паритета (refile/clock/links/query) проверена golden/JVM-тестами, но не
  сравнивалась с живым Emacs.
- `id:`-ссылки и разделение DEADLINE/SCHEDULED отложены (OQ-015, S-009).

## Оценка сложности

S

## Затронутые файлы

- `app/.../feature/{search,agenda,capture,settings,properties,refile}/*` (BackHandler)
- `app/.../app/AppContainer.kt` (KDoc)
- docs/tasks/T-056, STATE, BACKLOG, CHANGELOG, roadmap, S-009, README

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-10-29 | Создано (декомпозиция M9 по S-009) |
| 2026-10-29 | Выполнено: регресс 573 JVM-тестов, аудит навигации/DI/док, BackHandler на всех маршрутах, закрытие M9/проекта, SDK-чеклист. |
