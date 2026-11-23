# T-236: Команда `org-id-get-create` — создание `:ID:` (M52 dogfood)

- **ID:** T-236
- **Статус:** `done` (2026-11-23; AC-10/AC-22: код+тесты+флоу зелёные,
  задеплоен — [реестр](../history/deployments.md); **подтверждены владельцем
  2026-11-23 («принимаю»)**, M52 закрыт — [архив](../history/milestones/M52.md))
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
| 2026-11-23 | Реализовано (executor-pro qwen4-max-preview): реестр 18/8/1, createId/mxCreateId (ignoreCase), mapper orgId ignoreCase, wiring, строки, флоу 98; JVM parser 363/0, editor 310/0, app 671/0×2; connected OutlineScreenTest 52/0 + EditorScreenTest 25/0; Maestro --only 00,98 PASS=2/0 с первого прогона; visual sanity light+dark. Круги: 1; executor-pro qwen4-max-preview |
| 2026-11-23 | **«Принимаю» владельца** — AC-10/AC-22 подтверждены, M52 закрыт и перенесён в [архив](../history/milestones/M52.md); OQ-015 закрыт |

## Доказательства (2026-11-23)

- **JVM:** `:core:parser:test` **363/0** (было 362; +1 mapper-тест, 1 обновлён
  под ignoreCase), `:core:editor:test` **310/0**, `:app:testDebugUnitTest`
  **671/0** (было 654; +2 MxCommandsTest, +10 OutlineViewModelTest,
  +5 EditorViewModelTest), `:app:testReleaseUnitTest` **671/0**.
  Новые тесты: реестр 18/8/1 + fuzzy «ид»/«идентификатор»/«айди»/«org-id»;
  mapper orgId из `:id:`/`:Id:` (дубликаты по регистру — первый, значение
  точно); createId created/exists/failure/load-failure/exception/no-op/
  clear-notice + журнал `ui.id.create` без UUID; mxCreateId created/exists/
  ignoreCase/no-headline/один-undo+redo/planning-порядок+рост окна.
- **Instrumented (R-INSTR точечно):** `OutlineScreenTest` **52/0** (48+4:
  pending→тап→ID записан fake repo, exists без save, баннер ошибки,
  null-репозиторий→команда скрыта); `EditorScreenTest` **25/0** (23+2:
  UUID один раз + повтор «уже есть» без изменения буфера, no-headline;
  состав палитры обновлён 7→8). Единственное падение первого прогона —
  хелпер `editorText()` читал `SemanticsProperties.Text`, которого нет у
  BasicTextField (есть `EditableText`); фикс хелпера, повторный прогон
  EditorScreenTest 25/0 (R-RERUN).
- **Maestro (одноразовый прогон автором, R-TRACE):**
  `.maestro/run.sh --device emulator-5554 --only 00,98` → **PASS=2 FAIL=0**
  с первого прогона; артефакты `.maestro/out/20261123-075557`
  (98_id_create.xml: tests=1 failures=0, 2m33s). Трассировка — ниже.
- **Visual sanity (быстрый режим §2):** скриншоты light+dark — палитра
  редактора (org-id-get-create вторым пунктом, описание «Создать ID
  заголовка») и баннер «У заголовка уже есть ID» читаемы в обеих темах;
  bounds пункта [42,614][489,677] ниже статус-бара; тап команды работает
  (баннер появился). Память: free 59% (норма).
- **Самопроверка AC-10/AC-22:** UUID только при отсутствии —
  `OutlineViewModel.createId` (load → ключ ID ignoreCase → Exists без save /
  save+reload) и `EditorViewModel.mxCreateId` (read ignoreCase → EXISTS без
  изменения / set одним applyMxEdit); существующий не перезаписывается
  (JVM+instrumented: saves=0, буфер тот же); сообщения
  outline_id_exists/editor_id_exists/editor_mx_no_headline, баннер
  outline_id_create_error; реестр 18/8/1 (MxCommandsTest); шаг 4 — mapper
  ignoreCase (OrgIndexMapperTest); тесты зелёные; флоу 98 точечно PASS +
  трассировка; **деплой выполнен** deployer'ом 2026-11-23 (коммит `051e0d5`,
  sha256 совпадает — [реестр](../history/deployments.md)); подтверждение
  владельца получено 2026-11-23 («принимаю», M52 закрыт).

## Трассировка флоу 98 (R-TRACE, прогон 20261123-075557)

1. seed run.sh: demo.org исходный («Заголовок один» без ID, «Задача два»
   с `:ID: task-1`, «Сделано три» без ID); флоу 00 выбрал папку → повестка.
2. drawer → demo.org → outline: 3 заголовка видны, дерево развёрнуто.
3. M-x → «ид» → org-id-get-create: фокуса нет → баннер «org-id-get-create:
   тапните строку», файл не изменён (saves=0 подтверждён instrumented).
4. Тап «Заголовок один» → createId: save-pipeline записал
   `:ID: 171b5b7e-703e-4d02-9546-2ad418559752`, reload — UUID виден в
   raw-slice строки; баннер pending снят.
5. Меню строки → «Свойства…»: экран свойств, строка ID с тем же UUID видна.
6. «Назад» → outline; повтор команды → тап строки → «У заголовка уже есть
   ID», UUID в строке не изменился (файл не перезаписан).
7. «Редактировать»: буфер содержит ID «Заголовка один» и task-1; тап ниже
   текста → курсор в конце → «Сделано три» (FR-E3), IME+KeyBar, FAB видна.
8. M-x → «ид» → команда: drawer `:PROPERTIES:/:ID:
   5dead3b3-6061-40ba-bfc8-b2e3ca593b81/:END:` вставлен под «Сделано три»
   одним изменением; маркер «●» (dirty) виден.
9. save-buffer («сохр») → «Сохранено (провайдер без атомарной замены)»,
   буфер чистый.
10. Повтор команды → «У заголовка уже есть ID» (editor_id_exists); маркер
    «●» НЕ появился (буфер не изменён ⇒ значение ID то же); финальные
    ассерты: UUID «Сделано три» на месте, FAB видна. Флоу PASS.

## План коммитов (Conventional, каждый зелёный; коммитит primary)

1. `feat(parser): orgId индекса — ключ ID без учёта регистра (T-236, FR-ID1 ред.)`
   — `OrgIndexRows.kt` + `OrgIndexMapperTest.kt`; зелёный: `:core:parser:test` 363/0.
2. `feat(mx): org-id-get-create в реестре и outline (T-236, S-009 FR-ID7)`
   — `MxCommands.kt`, `strings.xml`, `OutlineViewModel.kt`, `OutlineScreen.kt`,
   `AppRoot.kt` + `MxCommandsTest`, `OutlineViewModelTest`, `OutlineScreenTest`;
   зелёный: `:app:testDebugUnitTest` + connected OutlineScreenTest 52/0
   (старый EditorScreenTest 7-id ассерты совместимы с составом 8).
3. `feat(editor): org-id-get-create по заголовку под курсором (T-236, FR-ID7)`
   — `EditorViewModel.kt`, `EditorScreen.kt` + `EditorViewModelTest`,
   `EditorScreenTest`; зелёный: `:core:editor:test` + `:app:testDebugUnitTest`
   + connected EditorScreenTest 25/0.
4. `test(e2e): флоу 98_id_create — org-id-get-create (T-236, TC-12)`
   — `.maestro/98_id_create.yaml`; зелёный: `--only 00,98` PASS=2/0.
5. `docs(m52): T-236 done — доказательства/трассировка, STATE/BACKLOG/CHANGELOG`
   — docs; зелёный: `scripts/docs-lint.sh`.

## Отклонения / заметки исполнителя

- Уточнение контракта (ignoreCase, коммит 697d842) пришло посреди круга —
  реализовано в трёх местах + mapper; тесты точного ключа перевёрнуты под
  новую семантику. Не отклонение.
- Instrumented-запрос палитры — «org-id» (латиница): ввод кириллицы в
  compose-тестах недетерминирован; русские алиасы покрыты JVM-тестами и
  Maestro-флоу («ид»).
- Баннер «уже есть» в outline — цвет onSurfaceVariant (информационный),
  ошибка — error-цвет паттерна planning/clock; в редакторе — паттерн
  mxNoHeadline (авто-скрытие 3 с).
- Защитный fallback: неудачный set в редакторе (повреждённый drawer) →
  NO_HEADLINE-сообщение без изменения буфера (прецедент mxCycleTodo T-235).
