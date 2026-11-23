# T-236: Команда `org-id-get-create` — создание `:ID:` (M52 dogfood)

- **ID:** T-236
- **Статус:** `todo`
- **Milestone:** M52 (дополнение dogfood, не новый milestone)
- **Связь со спецификацией:** [S-009 §18 FR-ID7](../specs/S-009-advanced-org-features.md)
  (AC-10, TC-12); [S-038](../specs/S-038-mx-command-palette.md) ред. T-236
  (FR-E2, AC-22)
- **Обоснование выбора движка:** `Rust/нативно` — properties есть в модели
  v1, `PropertiesEditor`/`UUID.randomUUID` работают без Emacs (R-ENGINE).

## Контекст

Запрос владельца 2026-11-23 (dogfood M52): «добавь команду для добавления
id». Сейчас `:ID:` ставится только вручную через редактор свойств —
автогенерации нет (аналог Emacs `org-id-get-create`). Резолв id-ссылок
уже работает (T-234). Инфраструктура готова:
- `PropertiesRepository` (`feature/properties/PropertiesRepository.kt`):
  `load(path, startLine) → Loaded(title, properties, raw)` /
  `save(path, startLine, raw, properties)` — save-pipeline с конфликтами;
  wiring `AppContainer.kt:651-652`; в `OutlineViewModel` НЕ подключён
  (добавить опциональным параметром, паттерн `idLinkRepository` T-234);
- `PropertiesEditor` (`:core:editor`, T-051): чистые get/set по буферу;
- редактор: `HeadingAtCursor` + `applyMxEdit` (T-235 — одно изменение
  буфера, dirty, один undo-шаг, без форс-сейва);
- реестр: `MxCommands.kt` — `ALL`=17 (HEADING+FILE), `forEditor()`=7,
  `forAgenda`=1; HEADING-диспетчер outline — `OutlineScreen.mxHeadingCommand`
  (:571-586), pending/фокус — существующий FR-T-механизм.

## Описание работы

1. **Реестр.** `MxCommand(id="org-id-get-create", kind=HEADING,
   descriptionRes=R.string.mx_desc_org_id_get_create, aliases=
   ["ид","идентификатор","айди"])` в HEADING-группе `ALL` (17→18);
   `forEditor()` 7→8 (в_HEADING-подобной группе по id). `forAgenda`/
   `QUICK_OUTLINE` не менять. JVM-тест фиксирует 18/8/1.
2. **Outline.** `OutlineViewModel.createId(headline)`:
   `propertiesRepository.load(relativePath, headline.startLine)` →
   ключ `ID` (**без учёта регистра** — `:id:`/`:Id:` равнозначны, как
   org-entry-get в Emacs; уточнение владельца 2026-11-23) уже есть → `Exists`
   (сообщение `outline_id_exists`, файл не меняется); нет →
   `save(..., properties + PropertyRow("ID", UUID.randomUUID().toString()))`
   → Saved → `load()` (reload outline); Failed → баннер по паттерну
   planning/clock (`outline_id_create_error` + текст ошибки). Журнал
   `ui.id.create` (`outcome=created|exists`; UUID НЕ логировать).
   Диспетчер: `MxCommands.ORG_ID_GET_CREATE` в `mxHeadingCommand` —
   цель через существующий фокус/pending (FR-T), новых механизмов нет.
   Wiring: опциональный `propertiesRepository` в VM/OutlineRoute/AppRoot
   (паттерн T-234 `idLinkRepository`; null → команда скрыта из палитры,
   как onOpenAgenda=null).
3. **Редактор.** `EditorViewModel.mxCreateId(absoluteCursorOffset)`:
   `HeadingAtCursor` → нет заголовка → false + `editor_mx_no_headline`;
   `PropertiesEditor.get(buffer, line)` содержит `ID` (ключ без учёта
   регистра) → сообщение
   `editor_id_exists`, буфер не меняется; иначе
   `PropertiesEditor.set(buffer, line, "ID", UUID.randomUUID().toString())`
   → `applyMxEdit` (одно изменение, undo, окно/сужение следуют).
   Диспетчер EditorScreen — в ветке heading-команд.
4. **Индекс — регистронезависимый ключ (уточнение владельца, FR-ID1 ред.).**
   `OrgIndexMapper` (`core/parser/.../OrgIndexRows.kt`): `orgId` ←
   значение свойства с ключом `ID` **без учёта регистра**
   (`properties.entries.firstOrNull { it.key.equals("ID", ignoreCase = true) }`,
   blank → null; при дубликатах ключа differing only by case — первый,
   детерминированно). ЗНАЧЕНИЕ свойства сравнивается точно (регистр
   важен). JVM-тест: `:id:`/`:Id:` индексируются как `:ID:`.
5. **Строки.** `mx_desc_org_id_get_create` («Создать ID заголовка»),
   `outline_id_exists` («У заголовка уже есть ID»),
   `outline_id_create_error`, `editor_id_exists` («У заголовка уже есть ID»).
6. **Флоу.** НОВЫЙ `.maestro/98_id_create.yaml` на существующих фикстурах:
   outline — M-x → «ид» → баннер → тап строки БЕЗ `:ID:` → открыть
   «Свойства…» → строка ID видна; редактор — курсор на заголовок → FAB →
   «ид» → `:ID:` в тексте; повтор команды → «уже есть», значение не
   меняется. Одноразовый прогон автором `--only 00,98` ОБЯЗАТЕЛЕН +
   трассировка в этот файл (R-TRACE).

## Acceptance criteria

- AC-10 (S-009) / AC-22 (S-038): команда создаёт UUID только при отсутствии
  `:ID:` на обоих экранах; сообщения/баннеры; реестр 18/8/1; тесты зелёные;
  флоу 98 точечно; деплой + dogfood владельца.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md (≤120 строк), BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории ниже.
- git commit субагенту ЗАПРЕЩЁН permission-средой: изменения в дереве +
  план коммитов (Conventional, каждый зелёный) в этот файл — коммитит primary.

## Необходимые тесты

- JVM: `MxCommandsTest` (18/8/1, fuzzy «ид»/«идентификатор»),
  `OrgIndexMapperTest` (orgId из `:id:`/`:Id:` — регистронезависимый ключ),
  `OutlineViewModelTest`/новый (createId: created/exists/failure, fake
  PropertiesRepository, reload вызван), `EditorViewModelTest` (created/
  exists/no-headline, один undo-шаг, буфер не меняется при exists).
- Instrumented (R-INSTR точечно): `OutlineScreenTest` (pending → тап →
  ID записан, fake repo), `EditorScreenTest` (команда в палитре, :ID: в
  тексте, повтор — «уже есть»).
- Maestro: `98_id_create` — `--only 00,98` один раз автором + трассировка.
- Visual sanity light+dark (быстрый режим §2).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:editor:test :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN затронутых>
.maestro/run.sh --device emulator-5554 --only 00,98
```

Полный регресс НЕ гонять. Эмулятор/демоны тёплые — не останавливать.

## Риски

- Ключ свойства `ID` — БЕЗ учёта регистра (уточнение владельца 2026-11-23,
  семантика Emacs org-entry-get): `:id:`/`:Id:` индексируются и считаются
  существующим ID; значение свойства — точное сравнение. Дубликаты ключа,
  отличающиеся только регистром, — первый (детерминированно).
- Конфликт/stale mirror при save → существующий баннер ошибок, файл не
  пишем (паттерн planning).
- Новая команда в ALL меняет порядок/состав палитры outline → тесты
  состава (MxCommandsTest, OutlineScreenTest) могут asserting 17 — обновить.

## Запреты

- Существующий `:ID:` НЕ перезаписывать; пользовательские данные не удалять.
- НЕ менять резолв ссылок (T-234), FAB/sheet/жесты, BackRouting/AppRoot
  (кроме wiring-параметра propertiesRepository по паттерну T-234),
  редактор свойств (PropertiesScreen), существующие фикстуры/снапшоты,
  `.maestro/run.sh`.
- Новых зависимостей/разрешений нет; Emacs не требуется.

## Зависимости

- От: T-234 (резолв), T-235 (applyMxEdit/HeadingAtCursor), T-051
  (PropertiesEditor/Repository); на: — (закрывается dogfood M52).

## Оценка сложности

M (реестр + VM/диспетчеры двух экранов + wiring + флоу)

## Затронутые файлы

- `app/.../feature/mx/MxCommands.kt` (+тест)
- `core/parser/.../OrgIndexRows.kt` (orgId — регистронезависимый ключ, +тест)
- `app/.../feature/outline/{OutlineViewModel,OutlineScreen}.kt` (+тесты)
- `app/.../feature/editor/{EditorViewModel,EditorScreen}.kt` (+тесты)
- `app/.../app/AppContainer.kt`, `ui/AppRoot.kt` (wiring)
- `app/.../res/values/strings.xml`
- `.maestro/98_id_create.yaml` (новый)
- docs: STATE, BACKLOG, CHANGELOG, этот файл

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): запрос владельца «добавь команду для добавления id»; S-009 FR-ID7/AC-10/TC-12, S-038 ред. T-236/AC-22 |
| 2026-11-23 | Уточнение владельца (вопрос про регистр): ключ `ID` — без учёта регистра (семантика Emacs); добавлен шаг 4 (OrgIndexMapper ignoreCase + тест), проверки exist в outline/редакторе — ignoreCase; спека FR-ID1/ID7 ред. |