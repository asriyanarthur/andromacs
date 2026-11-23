# T-240: M-x +4 команды (occur/list-buffers/switch-to-buffer/kill-buffer) + флоу 99/100 (M54)

- **ID:** T-240
- **Статус:** `in-progress`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  FR-M1…M3, AC-8, TC-7, TC-10…TC-12
- **Обоснование выбора движка:** `Rust/нативно` — команды маппятся на
  нативные действия (реестр буферов, occur-скан); Emacs не участвует
  (ADR-0017 §4, R-ENGINE).

## Контекст

T-238 (реестр/панель/kill) и T-239 (occur-запуск) готовы. Разведка (2026-11-23):

- `MxCommands.kt`: ids :20-44, HEADING :47 (9), FILE :107 (9), ALL=18 :167,
  EDITOR_FILE :175 (3), forEditor()=8 :229, forAgenda=1 :216,
  QUICK_OUTLINE=1 :244, filter :200 (FuzzyMatch id+алиасы), byId :206
  (ищет только ALL — новые команды в ALL, резолвятся).
- Диспетчеры: OutlineScreen.kt `runMxCommand` :654 (FILE :611-620, HEADING
  :625-642), EditorScreen.kt :744 (:750-777), agenda — палитра
  `forAgenda` (AgendaScreen.kt:389 ui.mx.open).
- `MxPaletteSheet.kt:61` — общий sheet (теги `mx-*`, полная высота);
  `MxFab` — FAB экранов.
- Maestro: старший номер 98 (`98_id_create.yaml`); свободны 99/100;
  seed-фикстуры — `.maestro/fixtures/` (demo.org и т.п.), run.sh делает
  per-flow reseed (T-215); `--only` ОБЯЗАТЕЛЬНО с 00 (R-RERUN).

## Описание работы

1. **Реестр (FR-M1).** +4 записи `Kind.FILE`: `occur`, `list-buffers`,
   `switch-to-buffer`, `kill-buffer` (в FILE → ALL=22). Составы:
   `forEditor()`=12 (+все 4), `forAgenda`=3 (+list-buffers,
   switch-to-buffer; occur/kill-buffer скрыты — нет текущего буфера).
   `QUICK_OUTLINE` без изменений. Алиасы/описания — S-041 FR-M1/§7
   (`mx_desc_occur` «Найти строки по regex (Occur)»,
   `mx_desc_list_buffers` «Список буферов (панель)»,
   `mx_desc_switch_to_buffer` «Переключить буфер»,
   `mx_desc_kill_buffer` «Закрыть текущий буфер»). JVM-тест фиксирует
   составы 22/12/3 и fuzzy по новым алиасам («оккур», «буф», «закрыть буфер»).
2. **Диспетчеры (FR-M2).** Outline/Editor: `occur` → regex-диалог T-239;
   `list-buffers` → открыть панель (колбэк onOpenDrawer; на широком экране —
   no-op/фокус секции); `switch-to-buffer` → sheet списка буферов;
   `kill-buffer` → kill текущего буфера (диалог T-238 если dirty).
   Agenda: `list-buffers`/`switch-to-buffer` (колбэки роута; null — команда
   скрыта, паттерн FR-T5 S-038). Sheet `switch-to-buffer`: стиль
   MxPaletteSheet (полная высота, fuzzy-поле по именам буферов, маркеры
   `*`/`.`, `*Occur*`; empty «Нет открытых буферов»; теги
   `mx-buffer-item:<path>`, `mx-buffer-empty`). Тап → переключение (FR-B3
   T-238) + закрыть sheet.
3. **Журнал.** `ui.mx.command` (target=file/buffer) — существующий формат;
   запросы sheet/диалога НЕ логировать.
4. **Маestro-флоу (AC-8, TC-10/11).** НОВЫЕ `.maestro/99_occur.yaml` и
   `.maestro/100_buffers.yaml` на СУЩЕСТВУЮЩИХ seed-фикстурах:
   - 99: открыть demo.org → M-x → «occur» → regex из тела (например
     `Задача`) → *Occur* список виден (номер+текст) → тап по совпадению →
     заголовок виден в outline → «Назад» → список *Occur* → ✕.
   - 100: открыть demo.org → ☰ → открыть второй файл (todo.org или иной
     seed) → ☰ → секция «Буферы» (2 строки, текущий выделен) → тап по
     первому → переключение → редактор второго файла → правка (dirty `*`)
     → ☰ → ✕ dirty-буфера → диалог → «Не сохранять» → буфер исчез,
     переключение на оставшийся; файл на диске цел (проверка содержимого).
   Одноразовый точечный прогон АВТОРОМ `--only 00,99,100` ОБЯЗАТЕЛЕН +
   письменная трассировка в этот файл (R-TRACE, docs/15 § «Режимы» п.4).
5. **Регресс затронутых флоу (TC-12).** testTags палитр/панели не менять;
   флоу 39a/39b/39c/97/20/37/38 — проверить точечно `--only
   00,20,37,38,39a,97` (составы палитр изменились: 39a ассертит список
   команд — обновить ожидания под 22, трассировка обязательна).
6. **Docs.** Amend-баннер S-038 (реестр +4, составы 22/12/3, «ред. M54/
   S-041»); этот файл — числа/трассировки; STATE/BACKLOG/CHANGELOG — primary.

## Acceptance criteria

- AC-8 — по [S-041 §13](../specs/S-041-occur-and-buffer-list.md).
- AC-D1: флоу 99/100 PASS (`--only 00,99,100`, трассировка); затронутые
  существующие флоу PASS точечно (трассировка правок).
- AC-D2: составы ALL/forEditor/forAgenda = 22/12/3 зафиксированы JVM-тестом;
  QUICK_OUTLINE=1 не изменился.

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: MxCommandsTest — составы 22/12/3, алиасы/fuzzy, byId новых id,
  QUICK_OUTLINE без изменений.
- Instrumented (R-INSTR точечно): OutlineScreenTest/EditorScreenTest/
  AgendaScreenTest — новые пункты палитр, switch-to-buffer sheet (маркеры,
  empty), list-buffers открывает панель, kill-buffer вызывает диалог.
- Maestro: 99/100 (автор, одноразово) + точечный регресс затронутых.
- Visual sanity light+dark: sheet switch-to-buffer, палитры с новыми
  командами.

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=<затронутые FQCN>
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,99,100 --keep-emulator
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,20,37,38,39a,97 --keep-emulator
```

Полный сьют НЕ гонять. Тёплый контур.

## Риски

- 39a ассертит состав палитры (16/18 команд исторически) → обновление
  ожиданий обязательно, иначе ложный регресс; трассировка (R-TRACE).
- switch-to-buffer sheet vs MxPaletteSheet: не ломать общий sheet (теги
  `mx-*` используются флоу) — новый sheet отдельный composable.
- Флоу 100 mutates seed (правка+discard) — per-flow reseed run.sh изолирует;
  проверить, что discard не оставляет изменений в seed (R-TRACE).

## Запреты

- НЕ менять MxPaletteSheet/MxFab/жесты, BackRouting-приоритеты, реестр
  буферов/occur-логику (T-238/T-239 готовы — только потребление).
- НЕ удалять/переименовывать существующие testTags.
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-238, T-239. На: T-241 (гейт).

## Оценка сложности

M (реестр + sheet + диспетчеры + 2 флоу — executor-pro, R-MODEL: навигация)

## Затронутые файлы

- `app/.../feature/mx/MxCommands.kt` (+тест), `MxBufferSheet.kt` (новый)
- `app/.../feature/outline/OutlineScreen.kt`, `feature/editor/EditorScreen.kt`,
  `feature/agenda/AgendaScreen.kt` (диспетчеры/колбэки)
- `app/.../ui/AppRoot.kt` (колбэки роутов)
- `app/.../res/values/strings.xml`
- `.maestro/99_occur.yaml`, `.maestro/100_buffers.yaml` (новые),
  `.maestro/39a_mx_palette.yaml` (ожидания состава)
- docs: S-038 amend-баннер, этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): S-041 accepted, контракт по разведке кода |
