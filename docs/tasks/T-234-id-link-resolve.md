# T-234: Резолв `[[id:UUID]]`-ссылок через индекс Room (M52)

- **ID:** T-234
- **Статус:** `todo`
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

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории ниже.
- Коммиты — Conventional Commits; коммит ДО деплоя (чистое дерево).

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