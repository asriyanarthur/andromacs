# 13. Testing Strategy

## Пирамида

```
        ▲  E2E / instrumented (эмулятор): smoke UI-флоу, SAF-интеграция
       ▲▲  Robolectric: Room DAO, Android-контекстные юниты
      ▲▲▲  JVM unit (главный объём): парсер, sync-логика, конфликты, протокол
     ▲▲▲▲  Golden-файлы + fuzz-lite: корпус test-fixtures/org
```

Приоритет: **JVM unit > Robolectric > instrumented**. Все тесты, которые можно прогнать без эмулятора, должны быть такими.

## Обязательные тесты на старте (M0–M3)

1. **Парсер `.org`** (JVM, golden files):
   - заголовки уровней 1..N, TODO/DONE/NEXT/WAITING, `[#A]`, теги;
   - `SCHEDULED:`/`DEADLINE:`/`CLOSED:`, `:PROPERTIES:`, drawers, src-блоки (непрозрачные);
   - позиции (startLine/endLine), CRLF/LF, без финального `\n`, Unicode/русский, пустой файл, большие файлы (не падаем, потоково).
2. **File state tracking** (`:core:io`, уже в M0 ✅):
   - hash changed / mtime changed / size changed / file deleted / file added / external conflict.
3. **Логика зеркала** (M2):
   - копируются только изменённые файлы; повторное копирование при изменении; неизменённые не трогаются.
4. **Room DAO** (Robolectric, M5): upsert по файлу, удаление строк файла, запросы поиска/agenda.
5. **EmacsBridge contract** (JVM, M7): serialization NDJSON, ошибки, таймауты, fake engine.
6. **Конфликт-детекция** (JVM, M2/M4): матрица состояний (внешнее изменение × локальные изменения).
7. **EditorBuffer** (`:core:editor`, JVM, M4): буфер строк, BOM/переносы/финальный newline,
   edit API и dirty; byte-exact round-trip фикстур (T-027/T-028).

## Golden-файлы (test-fixtures/org/)

| Файл | Покрывает |
|---|---|
| `simple.org` | базовые заголовки, текст |
| `todo.org` | TODO/DONE/NEXT/WAITING, приоритеты |
| `properties.org` | `:PROPERTIES:` |
| `nested.org` | глубокая вложенность |
| `planning.org` | SCHEDULED/DEADLINE/CLOSED |
| `large.org` | масштаб (сгенерирован детерминированно) |
| `unicode.org` | русский/юникод |
| `links-and-blocks.org` | ссылки, src-блоки, drawers |
| `empty.org` | пустой файл |
| `no-final-newline.org` | без финального `\n` |
| `crlf.org` | CRLF-переносы |

Правила: фикстуры — **только добавление/уточнение**, не переписывать произвольно (это снапшоты для тестов). Изменения фикстур — только с обновлением тестов в том же коммите.

### Golden-снапшоты outline (T-023)

- Эталоны: `core/parser/src/test/resources/snapshots/<fixture>.snap`.
- Формат — нормализованный JSON outline (**не сырой текст**): `lines`, дерево `roots`
  (`level`, `startLine`, `endLine`, `title`, TODO, приоритет, теги, planning, properties,
  children) и `blocks` (`kind`, позиции). `path` не пишется (имя файла = фикстура),
  ключи properties сортируются, переносы — LF. Кодек — `SnapshotCodec` без зависимостей;
  тесты сравнивают текст, снапшоты никогда не парсятся.
- Снапшоты есть для `simple`, `todo`, `properties`, `nested`, `planning`, `unicode`,
  `links-and-blocks` — 7 содержательных фикстур. `large.org` (1 200 заголовков) вместо
  огромного снапшота проверяется инвариантами (`LargeFixtureTest`): число секций/задач,
  max уровень, точные границы каждой секции и задачи, planning/tags/priority.
- Edge-фикстуры (`empty`, `no-final-newline`, `crlf`) — поведенческие ассерты
  (`EdgeFixtureTest`), не снапшоты. Структурные инварианты (вложенность диапазонов,
  endLine-семантика, блоки) проверяются на **всех** фикстурах (`OutlineInvariantTest`).

**Обновление снапшотов** (осознанно, вместе с изменением парсера/фикстуры):

```bash
./gradlew :core:parser:test --rerun-tasks -DupdateSnapshots=true
# или:
UPDATE_SNAPSHOTS=1 ./gradlew :core:parser:test --rerun-tasks
```

Затем просмотреть `git diff` снапшотов и закоммитить их **в том же коммите**. Вручную
снапшоты не редактируются. Обычный прогон сравнивает actual с файлом и при расхождении
падает с diff'ом (номер строки + контекст). `--rerun-tasks` нужен, потому что тест может
считаться up-to-date.


## Инструменты

- JUnit 4 (JVM и Robolectric; на JVM-модулях — `kotlin-test`).
- Robolectric (Android-контекст без эмулятора), `@Config(sdk=[34])` для стабильности.
- Compose UI tests (androidx compose ui-test) — **instrumented**, не обязательны на старте; заготовка в `app/src/androidTest/`.
- Fuzz-lite: простой генератор случайных строк для парсера (детерминированный seed).
- **Maestro** — E2E на эмуляторе по accessibility-дереву (без распознавания скриншотов), см. ниже.

## E2E на эмуляторе (Maestro)

Флоу лежат в [`.maestro/`](../.maestro) в корне репозитория, раннер — `.maestro/run.sh`.

Почему Maestro, а не распознавание скриншотов: ассерты идут по accessibility-дереву
(текст, content-desc, testTag), поэтому не зависят от пикселей, разрешения и оформления
экрана; тексты в приложении русские, а системный DocumentsUI — на локали эмулятора
(английский), поэтому в селекторах используются регулярные выражения.

```bash
export JAVA_HOME=/opt/homebrew/opt/openjdk@17
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
export MAESTRO_CLI_NO_ANALYTICS=true

.maestro/run.sh                          # сборка + эмулятор + установка + все флоу
.maestro/run.sh --device emulator-5554  # уже запущенный эмулятор
.maestro/run.sh --only 10,20            # только указанные флоу
.maestro/run.sh --keep-emulator         # не гасить эмулятор в конце
```

Раннер: собирает `:app:assembleDebug` (ABI `arm64-v8a`), поднимает AVD, если нет
устройства, кладёт фикстуры в `/sdcard/Documents/org-e2e`, ставит APK, сбрасывает данные
приложения (`pm clear` — детерминированный первый запуск), прогоняет флоу по порядку и
гасит эмулятор и adb-сервер. Артефакты (логи, скриншоты, иерархии, logcat) — в
`.maestro/out/<timestamp>/` (в git не попадают).

| Флоу | Что проверяет |
|---|---|
| `00_setup_folder.yaml` | выбор папки через системный SAF-пикер (DocumentsUI), появление списка `.org` |
| `10_diagnostics.yaml` | экран «Диагностика»: агрегаты `perf.*`, события `nav.*`/`ui.*`, копирование отчёта, очистка |
| `20_navigation.yaml` | переходы между экранами пишутся в журнал как `nav.*` |
| `30_outline.yaml` | открытие `.org`-файла, дерево заголовков, замер `perf.outline.load` |

Особенности, на которые стоит смотреть при правке флоу:

- селектор Maestro — **полное совпадение** регулярки с текстом элемента: для вхождения
  в строку нужен вид `.*perf.folder.scan.*`;
- `runFlow: when:` проверяется в момент выполнения, поэтому условия веток должны быть
  взаимно исключающими (иначе вторая ветка выполнится после первой);
- системный пикер грузит списки асинхронно — ждём `extendedWaitUntil` по
  content-desc заголовка (`Files in …`), а не по кнопке;
- `launchApp` перезапускает процесс — журнал в памяти начинается заново, поэтому каждый
  флоу проверяет только события своего запуска.

## Что проверяется на эмуляторе позже (заготовка androidTest)

- `FolderSetupScreenTest` (M1, T-011): статичный экран выбора папки; сам системный SAF-пикер
  автоматизируется Maestro-флоу `00_setup_folder.yaml`.
- M1+: SAF-флоу (выбор папки — через Maestro), восстановление папки, список файлов.
- M3+: outline-экран: дерево, folding, переходы.
- M4+: редактирование → сохранение → проверка содержимого SAF-файла.

## CI

- Пока скрипты: `scripts/check.sh` (полная проверка) и `scripts/maybe-run-tests.sh` (JVM-тесты без SDK).
- GitHub Actions / иной CI — отдельная задача (backlog), потребует ADR о runner'ах с Android SDK.

## Критерий «тест принят»

- Тест детерминирован (без сна/сетевых данных), документирует поведение, падает при регрессии соответствующего инварианта.
- Новые фикстуры — с обоснованием в комментарии/доке.
