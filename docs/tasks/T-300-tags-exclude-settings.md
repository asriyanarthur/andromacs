# T-300: настройка «Не наследуемые теги в поиске» — UI, хранение, проводка (S-054 FR-2/3/5/7)

> ред. 2026-12-09: настройка выключения Emacs убрана (ADR-0024, P-008).
> Упоминания ключей `emacs_engine_*`, ADR-0005 и «включите движок» ниже —
> исторические: то, что было сделано тогда (убрано в P-008).


- **ID:** T-300
- **Статус:** `done` (2026-12-05; ревью R-REVIEW-IND пройдено —
  [отчёт](../reviews/S-054-review-tags-exclusion.md), 0 blocker/major;
  minor D-4 (осиротевший KDoc) исправлен primary)
- **Milestone:** M73
- **Связь со спецификацией:** [S-054](../specs/S-054-tags-exclude-from-inheritance.md) FR-2, FR-3, FR-5, FR-7
- **Обоснование выбора движка:** `Emacs-sidecar` (применение списка —
  `config/set` движка, T-298/T-299); UI/хранение — нативные. Без движка
  настройка сохраняется, query-режим — штатный `ENGINE_REQUIRED` (ADR-0005).

## Контекст

Паттерн настройки Emacs-формата — `todo_keywords` (S-021): `FolderSettings` →
DataStore → `SettingsViewModel` (draft/error/save/reset + callback применения)
→ `SettingsScreen` → `AppContainer`. Отличие S-054: **пустая строка —
валидное сохранённое значение** (пустой список, org `nil`), а не «умолчание»;
умолчание — только отсутствие ключа (S-054 FR-2, OQ-S054-1).

## Описание работы

1. `app/.../core/settings/FolderSettings.kt`:
   `val tagsExcludeFromInheritance: String? = null` + KDoc (null = умолчание
   ARCHIVE; "" = ничего не исключается).
2. `FolderSettingsRepository.kt`:
   `suspend fun writeTagsExcludeFromInheritance(value: String?)`.
3. `DataStoreFolderSettingsRepository.kt`:
   - `Keys.TAGS_EXCLUDE_FROM_INHERITANCE_NAME = "tags_exclude_from_inheritance"`
     + `stringPreferencesKey`;
   - read: `tagsExcludeFromInheritance = preferences[Keys.TAGS_EXCLUDE_FROM_INHERITANCE]`;
   - write: `null` → `preferences.remove(key)`; **иначе сохранить значение
     как есть, включая пустую строку** (НЕ повторять `writeTodoKeywords`,
     который стирает blank — здесь blank осмысленен);
   - KDoc-список ключей дополнить.
4. `SettingsViewModel.kt`:
   - `SettingsUiState`: `tagsExcludeDraft: String = ""`,
     `currentTagsExclude: String` (эффективный список для подсказки),
     `tagsExcludeError: TagsExclusionError? = null`,
     `savedTagsExclude: String? = null`, `tagsExcludeSaved: Boolean = false`,
     `canSaveTagsExclude` (по паттерну `canSaveTodoKeywords`);
   - `onTagsExcludeChanged(text)` — draft + `OrgTagsExclusion.parse` ошибка;
   - `saveTagsExclude()` — невалидное не сохранять; trim; пустой draft →
     сохранить `""`; `writeTagsExcludeFromInheritance(value)`;
     `AppLog.event("ui.settings.tags_exclude_save")`; callback
     `applyTagsExcludeFromInheritance(value)` только если эффективный список
     изменился (`fromStorageOrDefault(new) != fromStorageOrDefault(saved)`);
   - `resetTagsExclude()` — `writeTagsExcludeFromInheritance(null)` + callback
     (умолчание ARCHIVE), draft очистить;
   - конструктор/factory: `applyTagsExcludeFromInheritance: suspend (String?) -> Unit = {}`
     (паттерн `applyTodoKeywords`, строки 107/528);
   - `load()` — заполнить draft/saved/current из репозитория.
5. `SettingsScreen.kt`: раздел после «Ключевые слова TODO» (строка ~339),
   до Emacs-секции: заголовок, подсказка, `OutlinedTextField` (singleLine,
   isError, supportingText: ошибка / «Сейчас: …»), кнопки «Сохранить теги» /
   «Сбросить», notice «Теги сохранены». testTags: `tags-exclude-input`,
   `tags-exclude-save`, `tags-exclude-reset`. Параметры-лямбды и проброс из
   `AppRoot.kt` (паттерн `applyTodoKeywords`, AppRoot ~973).
6. `AppContainer.kt`:
   - `suspend fun applyTagsExcludeFromInheritance(value: String?)`:
     effective = `OrgTagsExclusion.fromStorageOrDefault(value)`; если
     `emacsEngine !is NoopEmacsEngine` → `engine.configSet(ConfigSetParams(effective))`
     best-effort (try/catch, лог; ошибка не ломает сохранение);
   - `activateEmacsEngine()` (строка 348): после успешного `hello`, ДО
     reconcile — прочитать настройку и отправить `configSet` (best-effort);
     покрывает старт/рестарт движка (S-054 FR-5).
7. `strings.xml`: строки раздела (`settings_tags_exclude_section` =
   «Не наследуемые теги в поиске», label/hint/save/reset/saved/current,
   ошибки INVALID_CHAR/TOO_LONG, маркеры «ARCHIVE (умолчание)» /
   «ничего не исключается»); подсказка объясняет: пусто = наследуется всё,
   «Сбросить» = умолчание ARCHIVE, регистр важен.
8. Справка (FR-7): `agenda_help_tags_body` дополнить абзацем: теги
   наследуются детьми, кроме тегов из настройки «Не наследуемые теги
   в поиске» (умолчание `ARCHIVE`); локальный тег матчится всегда.

## Acceptance criteria

- AC-1: раздел виден в настройках; `ARCHIVE project` сохраняется, переживает
  перезапуск процесса; «Сейчас: ARCHIVE project».
- AC-2: пустое поле + «Сохранить теги» → сохранена пустая строка, «Сейчас:
  ничего не исключается»; «Сбросить» → ключ удалён, «Сейчас: ARCHIVE (умолчание)».
- AC-3: `bad:tag` / `a+b` → ошибка под полем, значение не сохранено.
- AC-4: при доступном движке сохранение отправляет `config/set` с эффективным
  списком; после рестарта движка список применяется после hello (FR-5);
  ошибка отправки не ломает сохранение (лог).
- AC-5: движок выключен — сохранение работает, `config/set` не вызывается
  (Noop), query-режим по-прежнему `ENGINE_REQUIRED`.
- AC-6: справка org-запроса содержит абзац про наследование и настройку.
- AC-7: unit/Robolectric зелёные; instrumented `SettingsScreenTest` (затронутый
  класс) зелёный; visual sanity light+dark (UI-изменение, docs/15 §2).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл; CHANGELOG.md (≤3 строк,
  что изменилось для пользователя + S-054/T-300).
- Коммит `feat(app): настройка не наследуемых тегов org-запросов (S-054, T-300)`.
- M/L-задача: независимое ревью R-REVIEW-IND до закрытия M73 (организует primary).

## Dogfood-чек-лист

Полный чек-лист владельца — в T-301 (деплой). Здесь: не применимо (без деплоя).

## Необходимые тесты

- unit: `SettingsViewModelTest` — save/reset/валидация/callback (включая
  различие null vs "" и «список не изменился → callback не вызван»);
  `DataStoreFolderSettingsRepositoryTest` — null удаляет ключ, "" сохраняется,
  значение читается; `FolderSettingsTest` — дефолт поля.
- instrumented: `SettingsScreenTest` — ввод/сохранение/notice (R-INSTR:
  только этот класс).

## Проверки

- `. scripts/env.sh && ./gradlew :core:parser:test :core:emacs:test :app:testDebugUnitTest`
- `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.settings.SettingsScreenTest`
- `./scripts/visual-sanity.sh` (скриншоты light+dark прочитать, bounds новых
  контролов ниже статус-бара).
- НЕ запускать: полный connected-сьют, Maestro, check-90 (быстрый режим).

## Риски

- Пустая строка стирается по инерции паттерна `writeTodoKeywords` → явный
  запрет в контракте (п.3) + тест AC-2.
- Hoisting состояния Compose (R-DISCIPLINE, прецедент T-214): draft живёт в
  ViewModel, не в `remember` экрана.
- Callback применения не должен блокировать UI на ошибке движка → best-effort.

## Зависимости

- От: T-297 (модель), T-298 (configSet), T-299 (мост отвечает). На: T-301 (гейт).

## Оценка сложности

M (1–2 дня: 8 main-файлов + 4 тестовых).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/core/settings/FolderSettings.kt`
- `app/src/main/java/com/example/andromacs/core/settings/FolderSettingsRepository.kt`
- `app/src/main/java/com/example/andromacs/core/settings/DataStoreFolderSettingsRepository.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsViewModel.kt`
- `app/src/main/java/com/example/andromacs/feature/settings/SettingsScreen.kt`
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt`
- `app/src/main/java/com/example/andromacs/ui/AppRoot.kt`
- `app/src/main/res/values/strings.xml`
- `app/src/test/java/com/example/andromacs/feature/settings/SettingsViewModelTest.kt`
- `app/src/test/java/com/example/andromacs/core/settings/DataStoreFolderSettingsRepositoryTest.kt`
- `app/src/test/java/com/example/andromacs/core/settings/FolderSettingsTest.kt`
- `app/src/androidTest/java/com/example/andromacs/feature/settings/SettingsScreenTest.kt`

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-04 | Создано (S-054 accepted; исполнитель — deepseek 4.1 flash, selectel) |
| 2026-12-04 | Реализовано (круг 1, 2 дефекта тестовой обвязки — см. ниже): модель+репозиторий+DataStore (ключ `tags_exclude_from_inheritance`, пустая строка сохраняется), `SettingsViewModel` (draft/error/save/reset + callback, различие null/""), раздел экрана настроек (testTags `tags-exclude-input/-save/-reset`), проводка `AppContainer` (после hello → до reconcile; callback) + `AppRoot`, строки и справка `agenda_help_tags_body`. Unit/Robolectric зелёные, `SettingsScreenTest` 12/12, visual sanity light+dark. |

## Проверки (факт)

- `. scripts/env.sh && ./gradlew :app:testDebugUnitTest` — BUILD SUCCESSFUL,
  **1094 теста, 0 падений** (включая `SettingsViewModelTest` +7 кейсов,
  `DataStoreFolderSettingsRepositoryTest` +1, `FolderSettingsTest` — дефолт).
- `./gradlew :app:connectedDebugAndroidTest -P…class=…SettingsScreenTest` —
  BUILD SUCCESSFUL, **12/12** (включая 2 новых кейса раздела).
- `./scripts/visual-sanity.sh --device emulator-5554` + ручной снимок экрана
  настроек light+dark: раздел «Не наследуемые теги в поиске» читаем, контраст
  нормальный, bounds `tags-exclude-input` `[42,1782][1038,2003]`,
  save `[42,2004][434,2130]`, reset `[455,2004][684,2130]` — ниже
  статус-бара; ввод текста и hideKeyboard работают (Maestro-шаг).
- Круги: 2 (оба — `дефект` тестовой обвязки, не контракта/спеки):
  1) новые тестовые фейки `FolderSettingsRepository` в 8 существующих
     тест-файлах не компилировались без нового абстрактного метода —
     добавлены тривиальные реализации (контракт интерфейса, не поведение);
  2) `SettingsScreenTest` падал на `assertIsDisplayed` кнопки без
     `performScrollTo` (раздел ниже сгиба) — добавлен `performScrollTo`, как
     в существующих кейсах экрана.
  Модель: deepseek 4.1 flash (selectel).

## Самопроверка по AC (R-REVIEW)

- AC-1: `SettingsViewModelTest.the stored tags-exclude list is shown`,
  `a valid tags-exclude list is stored and applied` (draft/current/
  `savedTagsExclude`), `DataStoreFolderSettingsRepositoryTest` round-trip
  (значение читается после записи — персистентность DataStore);
  `SettingsScreenTest.tagsExclude_sectionShowsTheCurrentListAndSaves`.
- AC-2: `an empty tags-exclude draft is stored as an empty string`
  (`""` сохраняется как есть, `currentTagsExclude == ""`),
  `reset removes the tags-exclude key and applies the default`
  (ключ удалён → `ARCHIVE`); репозиторий — пустая строка НЕ стирается,
  `null` удаляет ключ.
- AC-3: `an invalid tags-exclude list is not stored and shows the reason`
  (`bad:tag` → `INVALID_CHAR`, 0 записей, callback не вызван);
  `SettingsScreenTest.tagsExclude_invalidDraftShowsTheReasonAndDisablesSave`
  (кнопка disabled). `a+b` покрыт `OrgTagsExclusionTest` (T-297).
- AC-4: `AppContainer.applyTagsExcludeFromInheritance` — `configSet` с
  эффективным списком, try/catch best-effort (лог, не ломает сохранение);
  `activateEmacsEngine` после успешного `hello` читает настройку и вызывает
  его ДО `reconcileCurrent` (FR-5). Unit-проверка поведения отправки —
  интеграционная (движок), проверена self-test-ом моста T-299 (`config/set`)
  и Maestro 109 (T-301); отдельного JVM-теста `AppContainer` нет (класс
  Android/DataStore — вне скоупа «Необходимые тесты»).
- AC-5: `applyTagsExcludeFromInheritance` возвращается сразу при
  `NoopEmacsEngine` (no-op); сохранение — чистый DataStore-путь, не зависит
  от движка; query-режим `ENGINE_REQUIRED` не менялся (T-092 существующий).
- AC-6: `agenda_help_tags_body` дополнен абзацем про наследование и настройку
  (умолчание `ARCHIVE`, локальный тег матчится всегда).
- AC-7: `:app:testDebugUnitTest` 1094/0; `SettingsScreenTest` 12/12;
  visual sanity light+dark — снимки прочитаны, bounds ниже статус-бара.

## Отклонения / решения (обоснование)

- `resetTagsExclude` реализован отдельным suspend-методом (не через
  `onTagsExcludeChanged("") + saveTagsExclude()` как в TODO-ключах): там
  пустое поле ЗНАЧИТ умолчание, здесь пустая строка — осмысленное значение
  («ничего не исключается»), поэтому «Сбросить» обязан удалить ключ, а не
  записать `""` (S-054 FR-2/FR-3).
- Константы testTag раздела вынесены в `SettingsScreen.kt`
  (`TAGS_EXCLUDE_INPUT_TAG` и др.) — их используют и экран, и instrumented-
  тест (единый источник строк).
