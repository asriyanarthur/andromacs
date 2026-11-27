# T-264: Персистентность folding между сессиями (файл `.el`) — S-046

> Полная форма (M-фича, >3 файлов: `:core:parser`, `:app` VM+store+lifecycle,
> Maestro-флоу + фикстура). Контракт проверяем (R-CONTRACT): точные пути,
> текущий сниппет, AC, команды, запреты.

- **ID:** T-264
- **Статус:** `done` (2026-11-27; круги: 3, основная сессия — код/тесты/деплой + **live-гейт на эмуляторе выполнен**: Maestro fold_persist + AC-6 6/6, instrumented 5/0 + OutlineScreen 72/0; проверка чистым контекстом — субагент alibaba/qwen4-max read-only, находки исправлены)
- **Milestone:** backlog (после M60; НЕ входит в пакет M55–M60; старт по слову владельца)
- **Связь со спецификацией:** [S-046](../specs/S-046-folding-persistence-el.md) (`accepted`,
  решение OQ-006 2026-11-27). Реализация спеки — этот файл.
- **Обоснование выбора движка:** `не применимо` — это не Org-семантика движка
  (ADR-0017 §4), а сохранение UI-состояния outline: чистый Kotlin в `:core:parser`
  (формат) + `:app` (store/lifecycle). Rust-ядро и Emacs-sidecar не участвуют.

## Контекст

`FoldingState` живёт только в памяти `OutlineViewModel` и сбрасывается при каждой
(ре)загрузке (S-040 FR-5 «reset per load», комментарий в коде). Между сессиями
(закрытие файла, фон, смерть процесса) ручная свёртка теряется. Решение владельца
(OQ-006): хранить «как в Emacs» — один текстовый `.el`-файл в ограниченном elisp-
подмножестве. Спека S-046 принята; этот task — реализация. Поведение v1: персистентность
включена всегда (без UI-toggle), out-of-scope #3/#4/#5 спеки не трогаем.

Текущая точка интеграции (проверено 2026-11-27):

`app/.../feature/outline/OutlineViewModel.kt`, `load()` (строки 396–400):

```kotlin
val revision = withContext(ioDispatcher) { repository.revision(relativePath) }
val cached = registry?.outlineState(relativePath)
val base = cached?.folding?.takeIf {
    revision != null && cached.mirrorRevision == revision
}
_folding.value = initialFolding(result.document, result.rawText, base)
```

`initialFolding(document, rawText, base: FoldingState?)` (432–463): `base ?: StartupFolding.initial(...)`,
затем reveal предков цели; `_narrowing.filter.isActive` → `FoldingState()`.
Мутации folding: `toggleFolding` (835), `collapseAll` (844), `expandAll` (852),
`setFilter` (859) → `_folding.value = …`.

Ключ пути — `relativePath` (mirror-относительный `root/file.org`), тот же, что в
`registry.outlineState(relativePath)` / `saveOutlineRevision(relativePath, …)` (S-041).
Живой набор путей для GC — `MirrorStore.listRelativeFiles(rootId)` (существующий,
`core/io/.../MirrorStore.kt:132`).

Файл: `context.filesDir/andromacs-folding.el` (app-private, решение §9/§16 спеки).

## Описание работы

1. **`:core:parser` — `FoldingStatePersistence.kt`** (новый файл, `FoldingState.kt`
   сигнатуру НЕ менять). Чистый компонент:
   - `fun read(lines: List<String>): Map<String, FoldingState>` — только подмножество
     FR-4 (алис строка-путь → список пар `(startLine level)`; комментарии игнорируются;
     кривой список у ключа → ключ игнорируется целиком; версия≠1/нераспарсиваемое →
     пустая карта, без исключений).
   - `fun write(map: Map<String, FoldingState>): List<String>` — полный снимок, пары
     чисел, version-заголовок; `write(read(w)) == w` для валидных карт.
   - `Map`-содержимое: пустой `collapsed` у ключа **остаётся записанным** (FR-4:
     «трогал, всё развёрнуто» — осмысленный пустой список), ключ удаляется только в GC
     (FR-6, шаг 3).
   - JVM-тесты: TC-1/TC-2 спеки (FoldingStatePersistenceTest ≥14: read/write/round-trip/
     кривой ключ/версия/пустая карта → пустой вывод; GC-unit ≥4).
2. **`:app` — `FoldingStateStore`** (новый, `feature/outline/` или пакет store; владеет
   `filesDir/andromacs-folding.el` + coroutine):
   - `suspend fun loadOnce(): Map<String, FoldingState>` (лениво, кэш в памяти, один раз;
     ioDispatcher; отсутствие файла → пустая карта, НЕ ошибка).
   - `fun scheduleWrite(path: String, snapshot: FoldingState)` — дебаунс ~1000 мс,
     single-flight (повторный toggle в окне сбрасывает таймер и пишет последний снимок;
     паттерн OQ-S042-3). Пишет **весь** кэш-map (FR-6 GC применён перед записью), атомарно
     (temp + rename; при kill посреди записи не получить битый файл — NFR-2).
   - `suspend fun flushOnStop()` — немедленная запись текущего снимка для открытого файла
     (если были несохранённые изменения с последнего toggle), без дебаунса; best-effort.
   - GC: перед записью из карты удаляются ключи, отсутствующие в «живом» наборе
     `MirrorStore.listRelativeFiles(rootId)` (FR-6); если карта пуста — файл не пишется
     (удаляется, если был).
3. **`OutlineViewModel`**:
   - поле `val foldingStore: FoldingStateStore?` (wiring в AppContainer; null в тестах —
     поведение как раньше).
   - `load()`: `base` становится трёхуровневым — registry-кэш того же revision
     (существующий S-041 FR-B5, приоритет в живом процессе) → `foldingStore.loadOnce()[relativePath]`
     (кросс-сессия) → `StartupFolding.initial` (S-040). Передаётся в `initialFolding` как
     `base` (reveal предков цели применяется поверх — FR-8). НЕ читать файл на каждый load:
     `loadOnce()` кэширует.
   - после каждой мутации (`toggleFolding`/`collapseAll`/`expandAll`/`setFilter`, где
     `_folding.value = …`) → `foldingStore?.scheduleWrite(relativePath, _folding.value)`
     (FR-2). Не на каждый rows-рекомпозишн (только мутации).
   - doc-комментарий S-040 FR-5 («reset per load, lives until reload, OQ-006») в `load()`
     (строка 426) — поправить: «восстанавливается из персистентного хранилища (S-046),
     fallback STARTUP». Снапшот docs/07 не амандить (правило 7б) — только живая спека/код.
   - журнал: `ui.outline.folding.restore` (`path`, `restored`, `source`=`persisted`/`startup`)
     и `ui.outline.folding.store` (`error`=`missing`/`unreadable`/`parse`/`version`) (FR-1/FR-7).
4. **`OutlineScreen.kt`** — `DisposableEffect` на `Lifecycle.Event.ON_STOP` →
   `vm.flushFoldingStore()` (FR-3). Точный хук: существующий composable lifecycle точки нет —
   добавить минимальный `DisposableEffect(lifecycleOwner)` с `ON_STOP` (не `onCleared` VM —
   он поздно при смерти процесса).
5. **Тесты** (см. «Необходимые тесты»). Instrumented: reopen-after-kill (kill процесса между
   open — `adb shell am kill` / переустановка трёт filesDir, НО убить процесс без clear:
   сценария — открыть → свернуть → Home → `adb shell am force-stop` → переоткрыть; filesDir
   при force-stop живёт). Maestro: новый флоу `fold_persist` (см. спеку TC-5) + R-TRACE.
6. **Проверки по быстрому циклу** (docs/15 § Режимы разработки): unit затронутых модулей +
   visual sanity light/dark + deploy debug-APK + точечный Maestro (R-DEPLOY, R-E2E fast §4).
   Полный гейт НЕ гоняем (быстрый режим; регресс — по запросу).

## Acceptance criteria

- AC-1: reopen со свёрнутым в прошлой сессии узлом (после force-stop+reopen) → узел свёрнут,
  даже при `#+STARTUP: overview` у файла (запись побеждает STARTUP; S-046 AC-1).
- AC-2: файл без записи → поведение S-040 (STARTUP / развёрнуто), `.el` не создаётся на пустом
  файле без folding-действий (S-046 AC-2).
- AC-3: запись с пустым списком (user развернул всё) → reopen развёрнуто поверх `overview`
  (осмысленный пустой список, FR-4).
- AC-4: `.el` отсутствует / битый / версия≠1 → без падений, fallback STARTUP + журнал; следующий
  toggle пишет валидный файл (S-046 AC-4/AC-6).
- AC-5: `.el` в app-private filesDir; содержимое — только mirror-пути + пары целых чисел;
  парсер не исполняет (нет eval); новых разрешений нет (S-046 AC-5).
- AC-6: JVM `:core:parser` + `:app` зелёные; instrumented затронутых классов зелёный; Maestro
  00/30/35/40/80 + новый `fold_persist` флоу зелёные; visual sanity light+dark (быстрый режим §2).
- AC-7: `perf.outline.load` без регресса за бюджет (гейт, не быстрый режим).
- AC-8: debounce: 3 toggle за 0.5 с → одна запись (single-flight); onStop → немедленная запись
  без дебаунса (TV: журнал/время mtime) (FR-2/FR-3).
- AC-9: GC: удалённого из зеркала файла нет в `.el` после следующего toggle; «ни одной живой
  записи» → файл удалён (FR-6).
- AC-10: деплой debug-APK в папку тестирования + sha256 + строка в реестр деплоев + подтверждение
  владельца (dogfood: `home.org` reopen со свёрткой прошлой сессии).

## Definition of done

- AC-1…AC-10 выполнены; тесты зелёные; сборка не сломана (`:app:assembleDebug`).
- Обновлены: STATE.md (строка сводки/«Открытые хвосты» — фолдинг больше не «сбрасывается»,
  ссылка на S-046/T-264), BACKLOG.md (T-264 → `done`, раздел S-046), этот файл (история,
  круги/модель), CHANGELOG.md (≤3 строк: «повторное открытие файла сохраняет свёртку между
  сессиями (файл andromacs-folding.el); #+STARTUP побеждается только когда записи нет»).
- docs-lint SUCCESS (новая спека + ссылки).
- Коммиты Conventional Commits (`feat(outline): …`, `test: …`, `docs: …`).
- «Круги: N; <модель основной сессии>» — в истории ниже (N>1 → пересмотреть контракт).

## Необходимые тесты

- unit `:core:parser:test` — `FoldingStatePersistenceTest` (TC-1 спеки ≥14): read пустой/битый/
  версия≠1 → пусто; валидный алис → карта; пары `(line level)`; нечисловой элемент у ключа →
  ключ игнорируется, остальные читаются; комментарии игнорируются; round-trip `write(read(w))==w`;
  пустая карта → `write` пустой (файл не пишется). GC-unit ≥4 (FR-6).
- unit `:app:testDebugUnitTest` — `OutlineViewModelTest` (TC-3 ≥8): load с записью → восстановлен
  поверх STARTUP; без записи → STARTUP как раньше; пустая запись → развёрнуто; активный
  narrowing при load → expandAll ПОСЛЕ restore (FR-8); toggle → одна запись через ~1 с
  (3 toggle/0.5 с = 1 запись); onStop → немедленная запись; повторный load в живом процессе →
  in-memory (файл не перечитывается); журналы restore/store.
- instrumented (`:app:connectedDebugAndroidTest`, только затронутый класс) — reopen после
  `force-stop` со свёрнутым узлом (AC-1), битый `.el` → без падений (AC-4).
- Maestro — новый флоу `fold_persist` (TC-5) + 00/30/35/40/80 точечно; трассировка R-TRACE.
  Прогон автором ОДИН раз до гейта (быстрый режим §4).
- Visual sanity (light+dark) — до коммита: открытие со свёрткой из прошлой сессии.

## Риски

- `onStop` flush при реальном kill может не успеть (процесс убивают без onStop) — приемлемо:
  основной путь дебаунс (последние несохранённые toggle'ы теряются, как desktop.el). AC не
  требует «нулевой потери» (S-046 US-4). Спека §8/FR-3 это явно допускает — не раздувать.
- `filesDir` трётся при переустановке APK (connected-сьют стирает) — после `pm clear`/переустановки
  персистентность пуста, это ожидаемо (тесты не опираться на выживание filesDir после uninstall).
- Ключ пути: смена `relativePath` (переименование SAF-документа) = новая запись, старая — мусор
  до GC (FR-6). GC завязан на `MirrorStore.listRelativeFiles` — если GC-источник сменится,
  контракт пересмотреть (R-CONTRACT).
- Дебаунс 1 с: выбор значения — S-046 FR-2 (~1000 мс). Если на гейте заметят лишние записи —
  параметр, не переделка.

## Зависимости

- От: S-004/S-036 (folding), T-026 (`FoldingState`/`FoldingKey`), S-040 (STARTUP-initial +
  точка интеграции `load()`/`initialFolding`), S-041 (`BufferRegistry.outlineState(path)` —
  тот же ключ, in-session приоритет), S-012/S-017 (narrowing — НЕ персистим, только порядок
  FR-8), S-003 (зеркало `filesDir/mirror`, `listRelativeFiles`), OQ-S042-3 (коалесинг-паттерн).
- На: Maestro-сьют (новый флоу `fold_persist`); STATE/BACKLOG; реестр деплоев.

## Оценка сложности

M (1–2 дня): чистый компонент в core (формат) + store + 4 точки в VM + lifecycle + тесты +
Maestro-флоу + deploy. Не L: формат ограниченный, движок не участвует, UI не меняется.

## Затронутые файлы

- `core/parser/src/main/java/com/example/andromacs/core/parser/FoldingStatePersistence.kt` (новый)
- `core/parser/src/test/java/com/example/andromacs/core/parser/FoldingStatePersistenceTest.kt` (новый)
- `app/src/main/java/com/example/andromacs/feature/outline/FoldingStateStore.kt` (новый, :app)
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineViewModel.kt`
  (поле store; `load()` base трёхуровневый; мутации → scheduleWrite; журнал)
- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt` (DisposableEffect ON_STOP)
- `app/src/main/java/com/example/andromacs/app/AppContainer.kt` (wiring `FoldingStateStore`, filesDir)
- `app/src/test/java/com/example/andromacs/feature/outline/OutlineViewModelTest.kt` (+TC-3 кейсы)
- `.maestro/fold_persist.yaml` (новый флоу) + фикстура `test-fixtures/org/fold-persist.org`
- `docs/STATE.md`, `docs/BACKLOG.md`, `docs/specs/S-046-folding-persistence-el.md` (история),
  `CHANGELOG.md`, `docs/history/deployments.md`
- **Запрещено:** `FoldingState.kt` (сигнатура), `:core:parser` основная модель, `StartupFolding.kt`
  (не менять), agenda/editor (S-023/S-005), движок/Emacs/Rust, UI-строки/экраны (v1 без toggle),
  `docs/00–14` снапшоты (баннер-указатель при надобности, не амандить)

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-11-27 | Создано (S-046 `accepted`, решение OQ-006 2026-11-27). Точки интеграции проверены в коде (load 396–400/432–463; мутации 835/844/852/859; MirrorStore.listRelativeFiles:132; AppContainer filesDir:599). |
| 2026-11-27 | **Круг 2** (основная сессия, без субагентов): `FoldingStateStore` в `:app` (`filesDir/andromacs-folding.el`, GC по live-путям зеркала из `AppContainer.liveMirrorPaths`, дебаунс 1 с single-flight, `flushOnStop`; пустая карта → файл удаляется, битый файл → пустая карта без исключений) + трёхуровневый base в `OutlineViewModel.load()` (registry snapshot того же revision → store `loadOnce` → STARTUP; журнал `ui.outline.folding.restore` restored/source) + мутации `toggleFolding`/`collapseAll`/`expandAll`/`setFilter(active)` → `foldingStore.scheduleWrite` + `flushFoldingStore()` (viewModelScope ON_STOP) + `DisposableEffect` ON_STOP в `OutlineScreen` + wiring `foldingStore` в `AppContainer`/`AppRoot`→`OutlineRoute` (store создаётся с defaults null — прежние call site'ы и тесты не тронуты) + `FoldingStateStoreTest` (JVM: дебаунс/coalesce/flush/GC/delete/битый файл) + TC-3 в `OutlineViewModelTest` (персист поверх STARTUP / без записи — STARTUP и файл не создаётся / toggle → запись). `:app:testDebugUnitTest` 95/0, `:core:parser:test` зелёный, docs-lint SUCCESS. `FoldingState.kt` doc-комментарии OQ-006 обновлены (сигнатура не менялась). Live-пункты (instrumented reopen-after-kill, Maestro `fold_persist`) — НЕ выполнены: эмулятор в сессии не поднимался; закрыты кодом/тестами/деплоем. |
| 2026-11-27 | **Круг 3 — live-гейт + review-хвосты** (основная сессия): эмулятор `andromacs_test` поднят; новый Maestro-флоу `.maestro/fold_persist.yaml` + фикстуры `fold-persist.org`/`fold-persist-fresh.org` (открыть→развернуть узел поверх STARTUP→HOME(ON_STOP flush)→stopApp(kill)→launchApp→reopen: свёртка сохранена и победила STARTUP; нет записи→STARTUP). **Maestro AC-6 00/30/35/40/80/fold_persist — 6/6 PASS**; `.el` на устройстве `(("fold-persist.org" (12 1)))`, журнал source=persisted при reopen. Instrumented `FoldingPersistenceInstrumentedTest` **5/0** (реальный Dispatchers.IO: round-trip/new-store, GC по реальному mirror-layout через mirrorLiveKeys, AC-3 пустой список пишется, FR-6 all-dead→delete, битый→пусто) + `OutlineScreenTest` **72/0**. JVM: `:app` **987/0**, `:core:parser` **409/0** (FoldingStatePersistenceTest 20/0); outline-классы VM 90 + store 9 + mirror-keys 3. Review-хвосты: flush на applicationScope (`flushAsync`, переживает clear VM), граница дебаунса 999/1000 тест, source-журнал registry/persisted/startup, AC-3/FR-3 VM-кейсы, шапка OutlineScreenTest «not executed» убрана. S-046 → `implemented`. Регрессии нет: 35→50 (общий demo.org) PASS — narrowing/focus раскрывает цель независимо от свёртки. |
| 2026-11-27 | **Круг 1** (основная сессия, без субагентов): чистый компонент `FoldingStatePersistence` в `:core:parser` (read/write ограниченного elisp-подмножества: алис путей → пары `(startLine level)`, version-заголовок 1, кривой список у ключа → ключ пропускается (FR-7), битый/версия≠1/несбалансировано → пустая карта без исключений; `write` пустой карты → пустой список (FR-6); экранирование `\\`/`\"` в ключах) + `FoldingStatePersistenceTest` (20 тестов, TC-1/round-trip/FR-4: осмысленный пустой список). `:core:parser:test` зелёный. Сигнатура `FoldingState` не тронута (запрет). Круг 2 (следующий): `FoldingStateStore` в `:app` (дебаунс + flushOnStop + GC по `MirrorStore.listRelativeFiles`), трёхуровневый `base` в `OutlineViewModel.load()`, мутации → `scheduleWrite`, `DisposableEffect` ON_STOP в `OutlineScreen`, wiring в `AppContainer`, VM-тесты TC-3, instrumented reopen-after-kill, Maestro `fold_persist`. |