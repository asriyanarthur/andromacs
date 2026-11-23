# T-243: Поиск внутри *Occur* через правую панель (isearch-forward, M54)

- **ID:** T-243
- **Статус:** `in-progress`
- **Milestone:** M54
- **Связь со спецификацией:** [S-041](../specs/S-041-occur-and-buffer-list.md)
  ред. M54 dogfood-2 (FR-O10, FR-O9 ред.; AC-17/AC-18)
- **Обоснование выбора движка:** `Rust/нативно` — подстрочный поиск по тексту
  снапшота (TextFind), Emacs не участвует (ADR-0017 §4, R-ENGINE).

## Контекст

Запрос владельца 2026-11-23 (dogfood-2): «сделай чтобы в буфере occur можно
было искать через правую панель». Сейчас QUICK_OCCUR/forOccur = 3
buffer-команды (T-242); поиска внутри списка совпадений нет. Образец —
inplace-поиск outline (S-037 FR-S, панель внизу по S-038 FR-F1).

Код-точки (после T-242, HEAD a2923e4):
- `feature/occur/OccurScreen.kt` — Box-корень с горизонтальным детектором →
  Scaffold (☰/✕) → контент-Box (состояния + LazyColumn `occur-list` +
  MxFab overlay) → RightDrawerHost + MxQuickPanel(QUICK_OCCUR);
  `runMxCommand` (kill/list/switch), журнал target=buffer.
- `feature/outline/OutlineFindPanel.kt` — панель «Найти» (FindMatch:
  rowIndex/startLine/range; теги outline-find-*); расчёт в OutlineScreen
  (:~1192-1207): TextFind.matches по rawSlice строк, currentIndex,
  matchesByRow, автоскролл listState.scrollToItem, ‹ › % size, журнал
  find_open/next/prev/close (запрос НЕ логируется).
- `:core:parser` `TextFind.matches(text, query): List<IntRange>` —
  подстрока, регистронезависимо, непересекающиеся диапазоны.
- `feature/mx/MxCommands.kt` — forOccur()/QUICK_OCCUR (T-242), ISEARCH_FORWARD
  уже в ALL; MxQuickPanel параметризован составом (T-242).
- Строки: `outline_find` («Найти»), `outline_find_hint`, `outline_find_count`
  («%1$d/%2$d») — переиспользовать; contentDescription ‹ › ✕ существующие.

## Описание работы

1. **Реестр (FR-O9 ред.).** `forOccur()` = 4 (isearch-forward + kill-buffer/
   list-buffers/switch-to-buffer, по id); `QUICK_OCCUR` = forOccur().
   ALL/forEditor/forAgenda/QUICK_OUTLINE НЕ менять (JVM-тест фиксирует).
2. **Панель поиска (FR-O10).** В OccurScreen — состояние findOpen/findQuery
   (rememberSaveable), панель ВНИЗУ под списком (паттерн S-038 FR-F1: FAB в
   области списка не перекрывается): поле (моно), счётчик «n/m», ‹ ›, ✕;
   теги `occur-find-bar/input/count/prev/next/close`. Переиспользовать
   `OutlineFindPanel` с параметризацией тегов/подсказки ЛИБО новый
   OccurFindPanel тем же паттерном (выбор исполнителя, поведение идентично).
3. **Расчёт и подсветка.** Корпус — `snapshot.matches[].text` (весь список,
  ≤1000): `TextFind.matches` на строку → диапазоны; rowIndex = индекс в
   списке совпадений. Подсветка — слой ПОВЕРХ occur-подсветки
   (primaryContainer): находки — отличимый цвет (например secondaryContainer),
   текущее — tertiaryContainer (паттерн S-037 FR-S3); ссылки/номера строк не
   ломаются. Текущее = первое при новом запросе; ‹ › циклически (% size),
   скролл `listState.scrollToItem(rowIndex)` (LazyColumn-состояние hoisted).
   Пустой запрос/нет совпадений → «0/0», ‹ › неактивны. Замена снапшота →
   пересчёт (ключ remember — snapshot), текущее сбрасывается.
4. **Вход и диспетчер.** Пункт «Найти» правой панели (MxQuickPanel,
   QUICK_OCCUR) и палитры FAB → закрыть панель/sheet → findOpen=true;
   `runMxCommand` ветка ISEARCH_FORWARD. Журнал: `ui.mx.command`
   (id=isearch-forward, target=buffer), `ui.occur.find_open/find_next/
   find_prev/find_close` (matches); запрос НЕ логируется.
5. **Закрытие.** ✕ убирает панель/подсветку (файл/снапшот не меняются);
   панель — состояние экрана, BackRouting НЕ менять (прецедент S-037).
6. **Флоу (AC-18).** НОВЫЙ `.maestro/101_occur_find.yaml` на существующих
   seed-фикстурах: demo.org → M-x occur → regex с НЕСКОЛЬКИМИ совпадениями
   (например «а» или «Задача|текст» — выбрать по фикстуре, ≥2 строки) →
   *Occur* → свайп справа налево (или тап пункт правой панели) → «Найти» →
   ввод подстроки → счётчик >0 → › → счётчик изменился → ✕ → панель закрыта.
   Одноразовый прогон автором `--only 00,99,101` ОБЯЗАТЕЛЕН + трассировка
   (R-TRACE). Матчеры: панель/диалоги — отдельные окна (testing-flaky п.18),
   text — full-match regex (п.17).
7. **Docs.** Этот файл: числа/трассировки/отклонения; STATE/BACKLOG/CHANGELOG
   — primary.

## Acceptance criteria

- AC-17/AC-18 — по [S-041 §13 ред. M54 dogfood-2](../specs/S-041-occur-and-buffer-list.md).

## Definition of done

- AC выполнены; тесты зелёные; сборка не сломана.
- Обновлены: STATE.md, BACKLOG.md, этот файл, CHANGELOG.md (≤3 строк).
- «Круги: N; модель каждого круга» — в истории.
- Коммиты — Conventional Commits (исполняет primary после ревью).

## Необходимые тесты

- JVM: MxCommandsTest (forOccur=4/QUICK_OCCUR=4, составы 22/12/3/1 не
  изменились, fuzzy «найти» находит isearch-forward в forOccur).
- Instrumented (R-INSTR точечно): OccurScreenTest — пункт «Найти» в правой
  панели и палитре; ввод → счётчик/подсветка; › → текущее меняется + скролл;
  ✕ → панель/подсветка исчезли; пустой запрос → 0/0; новый occur → пересчёт.
- Maestro: 101 (автор, одноразово `--only 00,99,101`) + трассировка.
- Visual sanity light+dark: панель поиска под списком, подсветка находок
  отличима от occur-подсветки, FAB не перекрыт; скриншоты прочитать;
  uiautomator dump в connected НЕ делать (testing-flaky п.19).

## Команды проверки (быстрый режим)

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.occur.OccurScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,99,101 --keep-emulator
```

Эмулятор поднят (тёплый контур) — переиспользовать, не гасить. Полный
сьют/check.sh НЕ гонять. База JVM app 810.

## Риски

- Двойная подсветка (occur-spans + find-spans): офсеты/порядок слоёв не
  должны ломать текст строки — тест на пересечение диапазонов.
- Скролл к текущему при открытой клавиатуре: панель внизу + IME — область
  списка сжимается, scrollToItem после layout (паттерн OutlineScreen).
- Флоу 101: regex с ≥2 совпадениями по фикстуре demo.org — проверить
  содержимое фикстуры до написания шагов (трассировка).

## Запреты

- BackRouting-приоритеты, MxPaletteSheet/MxFab internals, save-pipeline,
  зеркало/индекс, пользовательские данные — не менять.
- ALL/forEditor/forAgenda/QUICK_OUTLINE — не менять.
- OutlineFindPanel/OutlineScreen поведение outline — не сломать (если
  параметризация — существующие теги outline-find-* сохраняются).
- Не коммитить; не останавливать демоны/эмулятор.
- В отчёте: `memory_pressure -Q` (free %).

## Зависимости

- От: T-242 (паритет Occur). На: закрытие M54 (dogfood владельца).

## Оценка сложности

M (Compose UI/состояние экрана — executor-pro, R-MODEL)

## Затронутые файлы

- `app/.../feature/mx/MxCommands.kt` (+тест)
- `app/.../feature/occur/OccurScreen.kt` (+OccurFindPanel если новый,
  +OccurScreenTest)
- `app/.../feature/outline/OutlineFindPanel.kt` (только параметризация,
  если выбрана; поведение/теги outline сохраняются)
- `.maestro/101_occur_find.yaml` (новый)
- docs: этот файл; STATE/BACKLOG/CHANGELOG — primary

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-23 | Создано (primary): запрос владельца dogfood-2 → S-041 FR-O10 |
