# T-234: Резолв `[[id:UUID]]`-ссылок через индекс Room (M52)

- **ID:** T-234
- **Статус:** `done` (2026-11-22; **AC-9 подтверждён владельцем 2026-11-23
  («принимаю»)**, M52 закрыт — [архив](../history/milestones/M52.md))
- **Milestone:** M52
- **Связь со спецификацией:** [S-009](../specs/S-009-advanced-org-features.md)
  §18 (поправка M52, FR-ID1…ID6, AC-5…AC-9, TC-8…TC-10); OQ-015 (дефолт
  «резолв через индекс» — реализован)
- **Обоснование выбора движка:** `Rust/нативно` — properties (`:ID:`) есть в
  модели v1 (`Headline.properties`), операция обязана работать без Emacs
  (ADR-0017 §4, R-ENGINE). Sidecar не участвует.

## Контекст

Сейчас `LinkResolver` возвращает `UnsupportedId` → диалог-заглушка
«Ссылки id: пока не поддерживаются» (`OutlineScreen.kt:241,288`).
Свойства в индексе Room НЕ хранятся вовсе: `HeadlineEntity`
(`app/.../core/database/IndexEntities.kt:38-60`) и `HeadlineIndexRow`
(`core/parser/.../OrgIndexRows.kt:39-52`) без properties; `OrgIndexMapper`
(`OrgIndexRows.kt:97-124,148-163`) их отбрасывает. БД — `AppDatabase`
version 3, `fallbackToDestructiveMigration()` (прецедент v3 — T-232/M50:
колонка `isDone`, индекс пересобран пассом). Ссылки кликабельны в outline
в заголовке И теле (`OutlineFaceText.kt:143/179/262-301`); переход в другой
файл — существующий колбэк `onOpenFileLink(path, line)` →
`AppRoot.kt:529-531` (`navState.replace(Screen.Outline(...))`).

## Описание работы

1. **Индекс (FR-ID1).** `HeadlineIndexRow.orgId: String?` ←
   `headline.properties["ID"]` (точный ключ; нет/пусто → null) в
   `OrgIndexMapper`; `HeadlineEntity.orgId` + маппинг
   `IndexEntityMapper.kt`; `AppDatabase` version **4** (destructive
   fallback существующий — проверить, что после миграции индекс
   пересобирается, как в T-232); `IndexDao.findByOrgId(orgId):
   List<HeadlineEntity>` ORDER BY filePath, headlineIndex.
2. **Резолвер (FR-ID2).** `LinkResolver.kt:68`: `UnsupportedId` →
   `ResolvedLink.Id(id)`; пустой id → `Invalid`; суффикс `::search`
   отбрасывается. Обновить `LinkResolverTest` и все использования
   `UnsupportedId` (grep по репо).
3. **App-слой (FR-ID3/ID4).** `feature/links/IdLinkRepository` +
   Room-реализация (`suspend resolve(id): Found(filePath, startLine) |
   NotFound`; дубликаты — первый по порядку DAO). Wiring `AppContainer`
   (паттерн `RoomAgendaRepository`, `AppContainer.kt:368-369`). IO-диспетчер.
4. **VM/UI (FR-ID5/ID6).** `OutlineViewModel`: suspend-резолв id
   (`resolveLink` для прочих схем не ломать). `OutlineScreen.onLinkClick`
   (:247-296): ветка `Id` → Found в текущем файле — прокрутка к startLine
   (существующий механизм); другой файл — `onOpenFileLink(path, startLine)`;
   NotFound — диалог `outline_link_id_not_found`. Удалить заглушку и строку
   `outline_link_id_unsupported`. Журнал `ui.link.id`
   (`outcome=found|not_found`, UUID/путь не логировать).
5. **Фикстуры + флоу (AC-8).** НОВЫЕ фикстуры `test-fixtures/org/id-source.org`
   (ссылка `[[id:…][…]` в теле заголовка + битая `[[id:нет-такого]]`) и
   `id-target.org` (заголовок с `:PROPERTIES:`/`:ID:`). Существующие
   фикстуры и golden-снапшоты НЕ менять. Добавить в seed `.maestro/run.sh`
   (`seed_device`); проверить JVM-тесты/флоу, утверждающие число файлов/
   фикстур, — при необходимости обновить (трассировка R-TRACE). НОВЫЙ флоу
   `.maestro/96_id_link.yaml`: тап по id-ссылке в теле → открыт id-target на
   заголовке; битая ссылка → диалог «не найден». Теги — существующие
   (`outline-*`), новых контролов кроме диалога нет.

## Acceptance criteria

- AC-5…AC-9 — по [S-009 §18](../specs/S-009-advanced-org-features.md)
  (переход/прокрутка/диалог; дубликаты детерминированно; v4-пересборка;
  тесты + одноразовый прогон `--only 00,96` автором + visual sanity;
  деплой + dogfood владельца).

## Definition of done

- [x] AC выполнены (AC-5…AC-8 — доказательства ниже; AC-9 — деплой deployer'ом
      + dogfood владельца, ожидается); тесты зелёные; сборка не сломана.
- [x] Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- [x] «Круги: N; модель каждого круга» — в истории ниже.
- [ ] Коммиты — Conventional Commits; коммит ДО деплоя (чистое дерево).
      **Блок:** `git commit` executor'у отклонён permission-системой среды
      (запрет коммитов субагентом); все изменения — в рабочем дереве поверх
      d1d2a21, план коммитов ниже — исполняет primary.

## Доказательства (2026-11-22, executor-pro qwen4-max-preview)

### Самопроверка по AC

- **AC-5** (переход/прокрутка, заголовок и тело, без Emacs): ветка `Id` в
  `OutlineScreen.onLinkClick` → Found в текущем файле — `scrollTarget`
  (существующий механизм), другой файл — существующий `onOpenFileLink`
  (AppRoot:529-531, навигация не менялась). Обе поверхности кликабельны через
  `OutlineFaceText.rawRow` (заголовок и тело — один raw-узел). Проверено:
  instrumented `idLink_inBody_…`, `idLink_inHeadline_…`,
  `idLink_inTheCurrentFile_scrollsToTheHeadline` (48/48 класса) + ручной тап
  на эмуляторе light/dark (скриншоты прочитаны: фокус-баннер «Фокус: Цель
  id-ссылки», тело цели видно, вводный раздел скрыт). Emacs не участвует
  (движок в E2E выключен по умолчанию).
- **AC-6** (не найден/дубликаты, заглушка удалена): `IdResolution.NotFound` →
  диалог `outline_link_id_not_found`; дубликаты — первый row DAO-порядка
  (filePath, headlineIndex), без диалога выбора. `UnsupportedId` и строка
  `outline_link_id_unsupported` удалены (grep по репо — 0 вхождений в коде).
  Проверено: JVM `RoomIdLinkRepositoryTest` (fake DAO: Found/NotFound/
  дубликаты/blank), `OutlineIdLinkTest`, instrumented
  `idLink_notFound_showsTheDialogAndStaysInTheFile` + ручной тап битой ссылки
  (диалог «Заголовок с таким ID не найден.», «Закрыть», файл остался).
- **AC-7** (индекс v4, orgId из `:ID:`, destructive-пересборка, индексированный
  запрос): `HeadlineIndexRow.orgId` ← `properties["ID"]?.ifBlank { null }`
  (точный ключ); `HeadlineEntity.orgId` + `Index(["orgId"])`; `AppDatabase`
  version 4, существующий `fallbackToDestructiveMigration` (прецедент v3/T-232:
  пересборка пассом onStart sync → IndexScheduling, S-025). `findByOrgId` —
  SQL по индексированной колонке, без скана файлов. Проверено: JVM
  `OrgIndexMapperTest` (есть/нет/пусто/blank/lowercase-ключ + фикстура
  id-target), `IndexDaoTest` (Robolectric: порядок дубликатов, round-trip,
  reindex без свойства), `IndexEntityMapperTest` (round-trip orgId).
  Первый запуск после обновления: E2E-прогон с `pm clear` (v4 создаётся с
  нуля) — строка цели в повестке = индекс построен, тап резолвится (флоу 96).
- **AC-8** (тесты + одноразовый прогон автора + visual sanity): числа ниже;
  `run.sh --only 00,96` — PASS=2 FAIL=0 (трассировка ниже); visual sanity
  light+dark выполнена (скриншоты прочитаны, тапы проверены, uiautomator dump:
  диалог ниже статус-бара, bounds [235,1115][807,1168]).
- **AC-9** (деплой + dogfood): деплой выполнен deployer'ом 2026-11-22
  (коммит `3fd14b0`, sha256 совпадает — [реестр](../history/deployments.md));
  подтверждение владельца получено 2026-11-23 («принимаю», M52 закрыт).

### Тесты (было → стало, failures везде 0)

- JVM `:core:parser:test`: 359 → **362** (+3: orgId properties.org,
  orgId id-target.org, missing/blank/lowercase).
- JVM `:core:io:test`: 247 → **249** (−1 «unsupported», +3: Id/пустой/::search).
- JVM `:app:testDebugUnitTest`: 629 → **641** (+12: IndexDaoTest +2,
  IndexEntityMapperTest +1, RoomIdLinkRepositoryTest +5 (новый, fake DAO),
  OutlineIdLinkTest +4 (новый)). Release-вариант не перезапускался (контракт
  быстрого режима — только debug).
- Instrumented (R-INSTR, затронутый класс): `OutlineScreenTest` 44 → **48/48**
  (+4 id-теста; первый прогон 44/48 — хелпер клика использовал
  `getStringAnnotations`, в Compose 1.7+ ссылки — `LinkAnnotation`, исправлен
  на `getLinkAnnotations`; точечный перезапуск 4/4, затем класс целиком 48/48).
- Команды: `JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME=… ./gradlew
  :core:parser:test :core:io:test :app:testDebugUnitTest`;
  `:app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest`.
- Maestro: `.maestro/run.sh --device emulator-5554 --only 00,96 --no-build
  --keep-emulator` → **PASS=2 FAIL=0**, артефакты
  `.maestro/out/20261122-233544` (журнал: ровно 2 события `ui.link.id` —
  `outcome=found` и `outcome=not_found`, UUID/путей нет; FATAL нет).

### Трассировка флоу 96 (R-TRACE) и итерации автора

Прогон 1 (`out/20261122-233255`): FAIL на `assertVisible: "id-source.org"`
под открытым диалогом — AlertDialog отдельное окно, узлы экрана под ним в
accessibility-дамп не попадают. Фикс: ассерт «остались в файле» перенесён
после закрытия диалога. Прогон 2 (`out/20261122-233544`): PASS.

Состояния прогона 2 (по шагам флоу):
1. `launchApp` после 00: папка выбрана (pm clear run.sh стёр выбор, 00 вернул),
   seed восстановлен (14 .org: 12 прежних + id-source/id-target), даты
   `__TODAY__=2026-11-22/__TODAY_DOW__=Sun` подставлены staging'ем run.sh.
2. «Agenda: …»: повестка дома, синк+индекс-пасс запущены.
3. Строка «Цель id-ссылки» в «Сегодня»: индекс Room v4 построен (повестка
   читает ту же таблицу headlines, что и findByOrgId; orgId заполнен тем же
   пассом) — сигнал готовности вместо таймера.
4. Drawer → id-source.org: outline источника, 3 заголовка; ссылки в теле и
   заголовке кликабельны (LinkAnnotation внутри raw-узла).
5. Тап центра узла «Источник id-ссылок» (средняя визуальная строка — сама
   ссылка: UUID переносится на 2 строки; ссылки НЕ отдельные a11y-узлы,
   Maestro тапает центр TextView — фикстура сверстана под это):
   `ui.link.id outcome=found` → onOpenFileLink → replace(Screen.Outline(
   id-target.org, 5)) → top-bar «id-target.org», баннер «Фокус: Цель
   id-ссылки», тело цели видно, «Вводный раздел» скрыт (сужение).
6. «Назад» №1: снимает фокус (S-019 FR-7, диспетчер корня), файл остаётся;
   «Назад» №2: повестка (replace снял источник со стека).
7. Drawer → id-source.org повторно: контент тот же (reseed не менял файл).
8. Тап центра узла «Битая id-ссылка» (заголовок+ссылка+строка текста — центр
   в строке ссылки): `ui.link.id outcome=not_found` → диалог «Заголовок с
   таким ID не найден.» + «Закрыть»; перехода нет.
9. «Закрыть»: диалог исчез, «Источник id-ссылок» на месте — приложение живо.

Замечание sanity (не дефект T-234): повторное открытие того же файла на той
же строке в том же процессе переиспользует ViewModel с уже применённым
initial-фокусом (S-012 FR-9 «фокус один раз на экран») — после снятия фокуса
«Назад» повторный переход открывает файл целиком. Существующее поведение
file-ссылок/поиска; в E2E не проявляется (pm clear на прогон). Навигацию по
контракту не меняли.

### Коммиты (план для primary; executor'у commit запрещён permission-средой)

Каждый коммит оставляет дерево зелёным (проверено по финальному состоянию):

1. `chore(fixtures): id-source.org/id-target.org для id-ссылок (T-234, S-009 §18)`
   — test-fixtures/org/id-{source,target}.org.
2. `feat(parser): orgId в HeadlineIndexRow из :ID: (T-234, S-009 §18 FR-ID1)`
   — core/parser OrgIndexRows.kt + OrgIndexMapperTest.kt.
3. `feat(links): резолв id-ссылок через индекс Room v4 (T-234, S-009 §18)`
   — core/io LinkResolver.kt + LinkResolverTest.kt; app core/database
   {AppDatabase,IndexDao,IndexEntities,IndexEntityMapper,RoomIdLinkRepository}.kt,
   feature/links/IdLinkRepository.kt, feature/outline/{OutlineScreen,
   OutlineViewModel}.kt, app/AppContainer.kt, ui/AppRoot.kt, res/values/
   strings.xml; JVM-тесты {IndexDaoTest,IndexEntityMapperTest,
   RoomIdLinkRepositoryTest,OutlineIdLinkTest}.kt; androidTest
   OutlineScreenTest.kt. (io+app одним коммитом: переименование
   UnsupportedId→Id ломает компиляцию app, если разъезжаться.)
4. `test(maestro): флоу 96_id_link + seed id-фикстур (T-234, AC-8)`
   — .maestro/run.sh + .maestro/96_id_link.yaml.
5. `docs(m52): T-234 реализован — статусы, доказательства, трассировка`
   — docs/tasks/T-234-…, docs/STATE.md, docs/BACKLOG.md, CHANGELOG.md.

### Visual sanity (быстрый режим §2)

- light: drawer (14 файлов), outline источника, переход на цель с фокусом,
  диалог NotFound — скриншоты прочитаны, фон/читаемость в норме, тапы работают.
- dark (`cmd uimode night yes`): outline источника и переход на цель —
  скриншоты прочитаны (лица читаемы на тёмном фоне), тап работает; тема
  возвращена в light после sanity.
- uiautomator dump: диалог ниже статус-бара; новых контролов кроме диалога нет.

## Необходимые тесты

- JVM: `OrgIndexMapper` orgId (есть/нет/пусто), `LinkResolverTest` (Id,
  пустой, `::search`), `IdLinkRepository`/VM (Found/NotFound/дубликаты,
  fake DAO) — паттерн `OutlinePendingCommandTest`
  (`Dispatchers.setMain(UnconfinedTestDispatcher())`, `AppLog.install`).
- Instrumented (R-INSTR, только затронутые классы): DAO-запрос
  (существующий тест БД или новый `IndexDaoIdTest`), `OutlineScreenTest`
  (тап id-ссылки → навигация с fake repo; NotFound → диалог).
- Maestro: `96_id_link` — одноразовый точечный прогон автором
  `run.sh --only 00,96` ОБЯЗАТЕЛЕН (docs/15 § «Режимы разработки» п.4,
  прецедент T-233) + письменная трассировка в этот файл.
- Visual sanity light+dark на эмуляторе (быстрый режим §2): скриншоты
  прочитать, диалог/переход проверить тапом.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :core:parser:test :core:io:test :app:testDebugUnitTest
# затронутые instrumented-классы (R-INSTR):
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<FQCN через запятую>
# новый флоу (одноразово, автор):
.maestro/run.sh --device emulator-5554 --only 00,96
```

Полный регресс/сьют НЕ гонять (быстрый режим — DEFAULT).

## Риски

- Новая фикстура меняет число файлов в папке → флоу/тесты с count-assert
  могут упасть → проверить grep'ом по `.maestro/` и тестам, обновить
  затронутые (трассировка).
- Destructive v3→v4: индекс пуст до первого пасса → проверить сценарий
  «первый запуск после обновления» (как T-232).
- Суффикс `::search` в id-ссылках реального корпуса → отбрасываем
  документированно (FR-ID2), не «чиним» молча.

## Запреты

- НЕ трогать `feature/editor`, `feature/mx`, `MxCommands`, `EditorScreen`,
  `AgendaScreen` (параллельная задача M53).
- НЕ менять существующие фикстуры и golden-снапшоты; НЕ удалять файлы
  пользователя; новых зависимостей/разрешений нет; Emacs не требуется.
- Навигацию не менять — только существующий `onOpenFileLink`.
- Демоны/эмулятор между задачами не останавливать (тёплый контур).

## Зависимости

- От: T-053 (ссылки), T-232 (прецедент Room v3); на: — (M52 закрывается
  dogfood владельца).

## Оценка сложности

M (multi-file: core/parser + core/io + app database/index/links/outline)

## Затронутые файлы

- `core/parser/.../OrgIndexRows.kt` (+тест)
- `core/io/.../link/LinkResolver.kt` (+тест)
- `app/.../core/database/{IndexEntities,IndexDao,AppDatabase,IndexEntityMapper}.kt`
- `app/.../feature/links/IdLinkRepository.kt` (новый) + Room-реализация
- `app/.../app/AppContainer.kt`, `feature/outline/{OutlineViewModel,OutlineScreen}.kt`
- `app/.../res/values/strings.xml` (+удаление `outline_link_id_unsupported`)
- `test-fixtures/org/id-{source,target}.org` (новые), `.maestro/run.sh`,
  `.maestro/96_id_link.yaml` (новый)
- тесты: JVM + instrumented (см. выше)
- docs: STATE, BACKLOG, CHANGELOG, этот файл; OQ-015 → «Решённые» при закрытии

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-22 | Создано (primary): поправка M52 к S-009 §18, запрос владельца «резолв id» |
| 2026-11-22 | Реализовано (executor-pro qwen4-max-preview): orgId в HeadlineIndexRow/HeadlineEntity (Room v4, destructive fallback + индекс колонки), IndexDao.findByOrgId, ResolvedLink.Id (пустой → Invalid, ::search отбрасывается), IdLinkRepository + RoomIdLinkRepository (IO-диспетчер, дубликаты — первый), переход/прокрутка/диалог в OutlineScreen, журнал ui.link.id (без UUID/путей), заглушка удалена; фикстуры id-source/id-target + seed run.sh (staging с датами) + флоу 96. Тесты: parser 362/0, io 249/0, app debug 641/0, OutlineScreenTest 48/48; --only 00,96 PASS=2 (2 итерации флоу: ассерт под диалогом → после закрытия); visual sanity light+dark. Круги: 1; executor-pro qwen4-max-preview. AC-9 (деплой+dogfood) ожидается; коммиты — primary (git commit executor'у отклонён permission-средой, план в файле) |
| 2026-11-23 | **«Принимаю» владельца** — AC-9 подтверждён, M52 закрыт и перенесён в [архив](../history/milestones/M52.md); OQ-015 закрыт; спека поправка M52 → implemented |
