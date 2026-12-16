# Независимое ревью гейт-пакета T-389 (полный гейт M87, S-066)

- **Дата:** 2026-12-16
- **Ревьюер:** независимый, свежий контекст (R-REVIEW-IND, docs/15-agent-workflow.md
  § «Роли и исполнение»); историю реализации и объяснения автора не читал,
  у автора не запрашивал.
- **Диапазон:** `7ddf0c80..HEAD` (HEAD = `e2e5a604`). Коммиты диапазона по reflog:
  `480a4d66` (docs: старт T-389), `23437c1b` (test-infra: EXPECTED_TOTAL 767,
  +2 device-теста T-399), `c4c1110f` (docs: урок EXPECTED_TOTAL), **`c28ecceb`
  (production-фикс)**, `9e6ef666` (test-infra: EXPECTED_TOTAL 768, +1 device-тест
  фикс-круга), `e2e5a604` (docs: урок). Production-дельта гейта — один фикс-круг
  `c28ecceb` + тест-инфра.
- **Метод:** статический анализ кода и артефактов. Сборки/тесты не запускались;
  код не правился. Shell в сессии ревьюера недоступен — `git show` не вызывался:
  состав диапазона восстановлен по `.git/logs/HEAD` (все коммиты локальной
  сессии, HEAD совпадает с концом reflog), строки кода даны по текущему дереву
  (= HEAD, диффик фикса реконструирован по текущему состоянию + RED/GREEN-логам
  + диагностике падения). Артефакты гейта (`build/T-389-*`, `build/connected-shard/…`,
  `build/visual-sanity/…`) сверены выборочно.

## Вход

| # | Материал | Что использовано |
|---|---|---|
| 1 | `docs/tasks/T-389-m87-full-gate-dogfood.md` | «Обязательные проверки», AC-1…AC-4, запреты |
| 2 | `docs/specs/S-066-editor-only-org-buffer.md` §9/§10 | AC-1…AC-7 целевого M87, этапные ворота |
| 3 | `docs/adr/0027-editor-only-visible-projection.md` §1/§4/§5/§6 | источник истины, composition-инварианты, координатная безопасность, selection/chunked scrolling |
| 4 | `.git/logs/HEAD` | состав диапазона `7ddf0c80..HEAD`, время коммитов |
| 5 | `build/T-389-*.log`, `build/connected-shard/20261216-{103404,115348,120806}/`, `build/visual-sanity/20261216-1246{05,31}/` | факты гейта |
| 6 | `.maestro/out/20261216-104711-shard-2-of-2/104_project_replace.log`, `.maestro/out/20261216-112536-shard-{1,2}-of-2/*.log`, `build/T-389-fail-screen.xml`, `build/T-389-fail-diag.log` | RED-доказательство и диагностика дефекта 104 |
| 7 | `docs/testing-flaky.md` п.34/п.51/п.54 | правила environmental-вердиктов |
| 8 | текущие файлы HEAD (read-only) | `EditorScreen.kt` (ветка whole-file :2943+, сетка :3182+, consumer :1726+, `caretScrollTarget` :1702+), `EditorViewModel.kt` (издатели `EditorSelectionRequest`, `applyJump` :1505+, `revealNavigationTarget` :1529+), `ProjectReplaceSession.kt`, `EditorFolding.kt`, `StartupFolding.kt`, `EditorScreenStateTest.kt` (:590+), `scripts/connected-shard.sh` (:248) |

Не читалось (запрещено): `docs/HANDOFF.md`, `docs/STATE.md`, `docs/BACKLOG.md`,
`docs/lessons.md`, другие task-файлы, прочие отчёты `docs/reviews/`.

---

## 1. Итоговый вердикт

**PASS** — **0 blocker / 0 major / 4 minor + 2 ожидаемых пункта закрытия.**

Фикс `c28ecceb` корректен и полон для заявленного класса (whole-file selection
request → детерминированный довод каретки до вьюпорта), конфликтов с
windowed-путём не внесён, RED→GREEN доказан (Maestro 104: FAIL×2 в
параллельных прогонах на коде без фикса → PASS в финальном параллельном
прогоне с фиксом; device-оракул стабилен 3/3 на фиксе). Гейт полон против
каждой строки «Обязательных проверок» контракта; оба environmental-падения
(п.54 Agenda deadline, п.34 99_occur) — по правилам реестра, с зелёными
rerun-артефактами; оснований считать их регрессами нет. Деплой и dogfood
AC-4 — ожидаемые шаги ПОСЛЕ этого ревью (порядок самого контракта, строки
29→30); п.54-эскалация «третьего события» и закрытие task-файла — обязательные
пункты при закрытии гейта (minor M-1).

### Счётчики

| Класс | Число |
|---|---|
| Blocker | 0 |
| Major | 0 |
| Minor | 4 (M-1…M-4) |
| Ожидаемые шаги закрытия | 2 (деплой+реестр; dogfood AC-4) |

---

## 2. Фикс `c28ecceb` — корректность и полнота

**Класс дефекта:** whole-file selection request не двигал вьюпорт к карете.
Прод: whole-file ветка selection-синка (`EditorScreen.kt:2943-2965`) не взводила
сетку caret-follow T-376 — вьюпорт полагался на собственный bring-into-view
фокущенного поля, который не гарантирован (бар подтверждения project-replace
забирает фокус; занятый кадр проигрывает гонку). Симптом в гейте: Maestro 104
на третьем файле обхода — карета на матче (панель «Файл 3/3 · строка 14»,
статус «68%»), вьюпорт у начала файла, текст матча вне экрана весь бюджет
ассерта.

Механика фикса по текущему коду:

- **(a) взводится только НОВЫМ запросом — подтверждено.**
  `EditorScreen.kt:2948` `newRequest = selectionRequest?.takeIf { it.token != appliedSelectionToken }`,
  `:2963` `pendingCaretVisible = newRequest != null`. Пересинк с тем же токеном
  (ключи эффекта `buffer/windowState/narrowing/selectionRequest/foldingVersion/lineHeightPx/fieldComposing`,
  `:2934-2942`) сетку НЕ взводит: сетку зажигает только свежий токен запроса.
- **(b) не конфликтует с windowed-путём — подтверждено.** Присваивание стоит в
  early-return ветке `if (!windowed)` (:2943→2965); windowed-ветка не тронута —
  её собственное взведение сетки `:3114`
  (`pendingCaretVisible || requestIsNew || (windowShifted && !scrollDrivenShift) || …`)
  сохранено; эффект якоря контр-скролла остался windowed-only
  (`:3125-3129` `if (!windowed) { pendingScrollAnchor = null; return }`);
  общий консьюмер скроллов один (`scrollCommands`, `:1726-1741`), сетка шлёт
  команду в ту же очередь single-flight (ADR-0027 §6). Windowed-сьюты зелёные
  в финальном connected: `EditorWindowedScrollTest`, `EditorWindowedNarrowedTest`,
  `EditorMultiCursorWindowedTest`.
- **(c) no-op при видимой карете — подтверждено.** `caretScrollTarget`
  (`:1702-1717`): строка внутри вьюпорта → `current` без скролла; команда не
  посылается (`:3192-3196`), вызывается только `settleScroll()`.
- **(d) не ломает `caretFollowSuspended`/scroll-report — подтверждено.**
  Ветка whole-file сбрасывает scroll-report маркеры (:2954-2957, T-376:
  «scroll-report state belongs to the windowed path only» — предсуществующие
  строки) и `caretFollowSuspended=false` (:2950 — в whole-file нет
  scroll-driven сдвигов, suspend там не имеет смысла). Потребители
  settling-условий (`reportExhaustedScroll` :3827, коллектор :3862) —
  windowed-only, на whole-file не влияют.
- **(e) тест честный — подтверждено.**
  `EditorScreenStateTest.wholeFileSelectionRequest_scrollsTheViewportToTheTargetLine`
  (`:590-649`): документ 121 строка, цель на строке 61; запрос token 1 (0,0)
  паркует вьюпорт через саму сетку с ассертами предусловия (ось существует,
  `maxValue > 0`, `parkedPx == 0f`); запрос token 2 (offset цели) обязан
  проскроллить вниз (`after.value() > parkedPx`). Оракул — снапшот живого геттера
  `ScrollAxisRange.value()` (:636-637, комментарий честно объясняет, почему
  значение снапшотится). Композиция standalone (без projection-host) — тот же
  production-эффект синка.

### Класс «whole-file запрос × довод кареты» — все видимые формы класса

Издатели whole-file `EditorSelectionRequest` (весь реестр, `EditorViewModel.kt`)
и покрытие новых скроллов:

| Форма (издатель) | Скролл к цели теперь | Покрытие |
|---|---|---|
| `applyJump` (occur/agenda/ссылка/find/project-replace/jumpToLine) :1505-1518 | да | **проверено**: Maestro 104 (project-replace), 99/101/111 (occur), 40/70; device-тест T-389; `EditorOccurNavigationProjectionTest`; M-x `beginning/end-of-buffer` (device, `EditorMxCommandsTest` T-399) |
| `publishTableCursor` (Tab в org-таблице, T-183) :2200-2205 | да | **проверено** частично: таблицы в existing-сьютах (`EditorScreenStateTest` зелёный в финале); отдельного «Tab → цель за экраном» нет |
| M-x edit :2420 / M-x insert :3732 | да | **проверено** косвенно (сьюты M-x зелёные) |
| yank-undo-region :2516 (только при изменении выборки) | да | **проверено** косвенно (`EditorNarrowedYankTest`, `EditorMarkKillRingTest`) |
| `kill-ring-save` (M-w, point → конец региона) :3620-3624 | да — **изменение видимого поведения**: регион за экраном + M-w теперь доводит вьюпорт до point (продуктовая конвенция «point на конце региона» от 2026-12-06; Emacs сам point на M-w не двигает) | **не проверено явно** (нет отдельного теста) |
| `publishRegion` (C-x C-x и др.) :3793-3799 | да | **проверено** косвенно (`EditorRegionMotionTest`, `EditorMarkKillRingTest`) |
| `publishSelection` :5329-5335 (общий) | да | **проверено** косвенно |
| undo/redo-путь (через общую публикацию; публикация региона при undo снята — :3802-3804 комментарий) | как у издателя | **проверено** косвенно (`EditorStateProjectionTest` undo-гварды зелёные) |
| запрос во время активной composition (whole-file ветка не имеет composing-guard — :2930 комментарий, предсуществующее решение T-387/T-398) | да | **не проверено явно** (нет теста «composition + внешний whole-file запрос») |

### Оценка риска «сетка дёргает вьюпорт там, где раньше ждали "не скроллить"»

Риск ограничен и корректен. Чистый user-скролл НЕ публикует запрос — сетка не
взводится, вьюпорт остаётся у пользователя. Запрос с тем же offset, но новым
токеном (повторный прыжок на место) теперь доскроллит карету — это
Emacs-семантика «после команды point виден» (`goto-line`/`occur-goto` и т.п.).
Взвод только новым токеном + no-op при видимой карете ограничивают размах.
Единственное видимое изменение за пределами прыжков — M-w с регионом за
экраном (см. таблицу, форма «kill-ring-save»): следует из уже принятой
конвенции приложения о point, не дефект фикса, но deserves явного теста
(minor M-3).

---

## 3. RED→GREEN доказательство

Таймлайн (локальное время 2026-12-16, из артефактов и reflog):

| Время | Прогон | Результат | Код |
|---|---|---|---|
| ~10:30 | `T-389-check.log` (check.sh, полный JVM) | SUCCESS | до фикса |
| 10:34 | `T-389-connected.log` → `connected-shard/20261216-103404` | **767/0** | до фикса |
| 10:47 | `T-389-maestro-shard1/shard2.log` (×2 параллельно) | шард1 19/0; шард2 **17/1: 104 FAIL №1** («Assertion is false: "(?s).*Обычные домашние заметки.*" is visible») | до фикса |
| 11:15 | `T-389-flow104-rerun.log` (`--only 00,104`, один эмулятор) | **104 PASS** | до фикса |
| 11:18 | `T-389-flow104-prefix.log` (`00,100,102,104`, один эмулятор) | **104 PASS** | до фикса |
| 11:25 | `T-389-maestro1/2-rerun.log` (×2 параллельно) | шард1 18/1 (**99_occur FAIL — класс п.34**); шард2 **17/1: 104 FAIL №2** (тот же ассерт) | до фикса |
| ~11:40 | `T-389-caret-red.log` (device-тест, промежуточная форма оракула) | FAILED «was 0.0, now 0.0» — скролла нет | до фикса |
| ~11:45-11:52 | `T-389-caret-green{,2,3}.log` (итерации оракула) | FAILED «was 1810.0, now 1810.0» — недетерминизм собственного follow поля; комментарий теста фиксирует это («two runs: the follow fired once, not once») | до фикса |
| ~11:53 | `T-389-caret-green4.log` (финальная форма оракула: парк token 1 → скролл token 2) | **PASS** | фикс в рабочем дереве |
| 11:53:46 | коммит `c28ecceb` | — | фикс + финальная форма теста |
| 11:53:48 | `T-389-connected-afterfix.log` → `20261216-115348` | **768/0** (страж полноты честно поймал 768≠767 — EXPECTED_TOTAL ещё не поднят) | фикс |
| 12:07 | коммиты `9e6ef666` (EXPECTED_TOTAL 768) + `e2e5a604` (урок) | — | — |
| 12:08 | `T-389-connected-final.log` → `20261216-120806` | **768, 1 фаза с падением (Agenda deadline — п.54, таргет-рерун зелёный)**, страж полноты молчит | фикс |
| 12:25 | `T-389-maestro1/2-final.log` (×2 параллельно) | **шард1 19/0 (99 PASS, check-90 PASS, PSS 113768); шард2 18/0 (104 PASS)** | фикс |
| 12:46 | `T-389-visual.log` → `visual-sanity/20261216-124631` | light/dark PNG + иерархии | фикс |

Оценка честности цепочки:

- **RED продуктовый и воспроизводим в условиях дефекта**: 104 падает в
  параллельном прогоне 2/2 (10:47, 11:25) на коде без фикса и проходит 2/2 на
  одном тихом эмуляторе (11:15, 11:18) — в точности картина «собственный follow
  поля недетерминирован», из которой исходил автор. Диагностика честная:
  `T-389-fail-screen.xml` — панель «Файл 3/3: startup-overview.org · строка 14 ·
  Заменено: 2», статус «startup-overview.org (Org) 68%», поле показывает
  начало файла; журнал `T-389-fail-diag.log` подтверждает переход на третий файл
  в 11:29:39 (второй заход с «заметки») и остановку перед подтверждением.
- **GREEN продуктовый**: 104 PASS в финальном параллельном прогоне на
  закоммиченном фиксе; полный connected 768/0 (afterfix) и 768/1-env (final).
- **Оракул стабилен 3/3 на фиксе**: focused-прогон (`caret-green4`) + оба полных
  connected (afterfix 768/0, final 768 с единственным env-падением Agenda) —
  три прогона финальной формы теста, все зелёные. RED финальной формы на коде
  без фикса детерминированно не снять (дефект и есть недетерминизм follow),
  поэтому RED доказан промежуточной формой (`caret-red`, «was 0.0, now 0.0»)
  плюс продуктовым 104×2 — корректная стратегия; история green1-3 в логах
  честно показывает итерацию оракула, а не подгонку (утверждения менялись в
  сторону УСИЛЕНИЯ предусловий: парк вьюпорта через саму сетку).

Замечание к диагностике — minor M-4: в снятом uiautomator-срезе текст поля
(`editor-text`) не содержит тела цели («Обычные домашние заметки.») — проекция
на момент среза выглядит нераскрытой (7 видимых строк overview: TITLE/STARTUP/
три верхних заголовка + тело листового «Идеи»), т.е. целевая строка на момент
среза не была даже скомпонована, тогда как фикс — чисто вьюпортный (скролл
нельзя «проскроллить к нескомпонованной строке»). Формальная механика падения
(гонка adoption/reveal под нагрузкой двух эмуляторов) по артефактам не
восстанавливается до конца: часть доказательства — поведенческая (RED×2
parallel / PASS×2 single до фикса, PASS после). Рекомендация в M-4 — закрыть
механику явным инструментированным репро сценария 104 (бар-тап забирает
фокус → whole-file запрос → ассерт composed-текста и позиции скролла), это же
укрепит класс против будущих правок reveal/sync-слоя.

---

## 4. Полнота гейта против «Обязательных проверок» контракта

| Строка контракта | Факт (артефакт) | Вердикт |
|---|---|---|
| `scripts/check.sh`; полный JVM без обязательных SKIP | `T-389-check.log` (до фикса) и `T-389-check-afterfix.log` (после) — оба SUCCESS (docs-lint SUCCESS 0 skip, cargo build/test OK, `:app:test` исполнен, lint, assemble); «полный свежий JVM» — два прогона по обе стороны фикса | ✅ |
| `connected-shard.sh` (EXPECTED_TOTAL по raw @Test) + полный Maestro ×2, включая 00/90 и новые flows | Финал `20261216-120806`: 369+20 (шард0) + 358+21 (шард1) = **768**, страж `EXPECTED_TOTAL=768` (`connected-shard.sh:248-250`) молчит — до фикса честно поймал 768≠767 и 767≠0; Maestro ×2 параллельно после фикса: 19 PASS/0 FAIL + 18 PASS/0 FAIL = 36 флоу + `00` в каждом, `90_editor_large_typing` в шарде 1, новые флоу 104/107/110/112/113 в прогонах | ✅ |
| `check-90.sh`; crash/ANR/binder checks | `T-389-maestro1-final.log` [check-90]: байт-в-байт large-edit (409237+21=409258, маркер один, offset=72), crash-буфер без TransactionTooLargeException/FATAL, `dumpsys activity lastanr` не упоминает приложение, процесс жив (pid=21807), **PSS 113768** | ✅ |
| Все 122+ spike/profile guards, editor guards, real Gboard/UK/TalkBack/handwriting; обязательные T387/T388 named suites (composing+MC→fold/narrow/sparse, canonical copy/kill, hidden subtree delete/move) — без SKIP/NOT-RUN | Финальный connected: spike-гварды ~103 в main-фазах + 41 в real-IME фазах (`EditorStateProjectionImeTest`, `RealImeProjectionSpikeTest`, `StateRealImeProjectionSpikeTest`) ≥122; `EditorFoldingProjectionTest`, `EditorSparseProjectionTest`, `EditorNarrowedYankTest`, `EditorWindowedNarrowedTest`, `EditorStructuralEditTest`, `EditorOrgQueryProjectionTest`, `EditorStateProjectionTest`, `EditorStateProjectionMemoryTest`, `EditorMultiCursor*`, `EditorTypingPerfProbeTest`, `EditorMultiCursorPerfTest`, `EditorTouchSelectionTest`, `EditorMarkKillRingTest` — все в финале и зелёные (единственный FAIL — Agenda env) | ✅ |
| 400 КиБ/≥1 МиБ latency + stage-paired heap/PSS (ADR-0027 §8); полный source не в semantics/autofill; visual light/dark/narrow/IME и accessibility | `EditorStateProjectionMemoryTest.state400k_stagePairedCycles…` (лейблы `400k` и `1MiB+`, фикстуры на оба устройства — строка «APK и memory fixture установлены» в логе) зелёный в обоих шард-фазах; latency-гварды (`StateVisibleProjectionSpikeTest` 400k warmed ≤300 мс, probes) зелёные; autofill/semantics-гварды — в spike/IME-классах (ADR-0027 §7); visual: `visual-sanity/20261216-124631` light/dark PNG + иерархии, ProgressBar нет ни в одной | ✅ с наблюдением M-2 (свежие narrow/IME PNG дня гейта не переснимались — см. ниже) |
| `git diff`/production review, R-REVIEW-IND пакета; blocker/major закрыты до done | Этот отчёт; production-дельта = `c28ecceb` (разобран §2); blocker/major — 0/0 | ✅ |
| Debug build после коммита, cp в папку тестирования, sha256 и строка в deployments.md | Ещё НЕ выполнено — по порядку самого контракта (строка 29 → ревью → строка 30 → деплой) шаг сразу после этого ревью | ⏳ ожидаемо |

Замечания:

- **M-2 (minor/observation).** «visual light/dark/narrow/IME» — в ДЕНЬ гейта
  сняты только light/dark домашнего экрана (`visual-sanity/20261216-124631`).
  Narrow/IME/a11y-визуали editor'а существуют в артефактах ранее по milestone'у
  (T-385 uk-compose PNG, T-387/T-388 editor light/dark + иерархии:
  `visual-sanity/T-387-*`), поведение narrow/IME покрыто связанными классами и
  флоу (50_narrow_edit, 107_narrow_reentry, real-IME фазы, TalkBack-гварды), а
  дельта гейта визуальных поверхностей не трогает. Считаю строку закрытой
  кумулятивно по milestone, но отмечаю: свежего editor-visual дня гейта нет —
  при желании переснять одним прогоном при закрытии (не блокирует).
- Дельта гейта содержит только `c28ecceb` (production) и тест-инфра
  (`23437c1b`, `9e6ef666` — счётчики сьюта; lessons/docs). Скрытых production
  правок в диапазоне нет: имена/темы всех 6 коммитов сверены с их содержимым по
  артефактам (страж полноты подтвердил счётчики: 765+2(T-399)+1(T-389)=768).
  Оговорка метода: без `git show` содержимое коммитов восстановлено по
  текущему дереву + логам; сохранённые patch-файлы ревью для T-389 отсутствуют
  (как у T-388/T-398) — риск «невидимой» правки вне заявленных файлов низкий
  (полные сьюты зелёные на HEAD), но методическая оговорка фиксируется.

### Таблица AC контракта T-389

| AC | Требование | Вердикт |
|---|---|---|
| AC-1 | Все команды имеют фактические зелёные XML/log; environmental reruns оформлены по testing-flaky; обязательные NOT-RUN/SKIP отсутствуют | **Выполнен с пунктом закрытия**: все прогоны — фактические логи/артефакты (§3), NOT-RUN/SKIP нет (фазы 0 skipped, docs-lint 0 skip, счёт 768 точен). Environmental: оба rerun выполнены по правилам и зелёные; НО повтор третьего события п.54 ещё не занесён в реестр и задача picker/IME restore не открыта — обязательный пункт закрытия (M-1) |
| AC-2 | S-066 AC-1…AC-6 подтверждены; нет Outline route/UI/keymap/pending-row/✎ и file-backed fallback поверх dirty buffer | **Выполнен**: покрытие по классам/флоу — folding/sparse/narrowing/reveal (`EditorFolding/SparseProjectionTest`, `EditorWindowedNarrowedTest`, 50/107, `revealNavigationTarget`-гварды occur-навигации), structural/undo/save (`EditorStructuralEditTest`, `EditorStateProjectionTest`), MC/поиск/replace/IME (`EditorMultiCursor*`, `EditorFindReplaceTest`, `ProjectReplaceUiTest`, real-IME фазы), большие файлы/бюджеты (§4 строка 5). Outline-остатков в `app/src/main` нет (grep: `Screen.Outline`/`OutlineScreen` отсутствуют; «pending-row» остался только у agenda S-051 — другой фичи; file-backed fallback поверх dirty закрыт в фикс-круге M86 `68883c61`) |
| AC-3 | Реестр таймингов не ведётся; факты гейта живут только в task; деплой — только в реестре deployments; STATE/BACKLOG/HANDOFF обновлены | **Ожидает закрытия**: деплой и запись фактов в task-файл — шаги после ревью (task в статусе in-progress — промежуточное состояние замороженного дерева корректно); STATE/BACKLOG/HANDOFF не проверялись (запрещённые входы ревью) |
| AC-4 | Dogfood владельца на `home.org` | **Ожидает владельца** — вне скоупа ревью по условиям задачи |

---

## 5. Environmental-вердикты

### 5.1 `AgendaScreenTest.deadline_keyD_keyboardReturnsAfterPickerConfirm` (финальный connected)

- Факт: `connected-shard/20261216-120806/shard1.log` — единственный FAIL финала:
  «T-360: после OK DEADLINE-picker клавиатура возвращается; mInputShown=false».
- Правило п.54 (testing-flaky): одиночный `mInputShown=false` после полного
  шард-прогона — сначала точечный R-RERUN на том же AVD; «повторы заносить
  сюда, следующее/третье событие — задача на picker/IME restore. Полный FAIL
  не выдаётся за PASS».
- Выполнено: таргет-рерун на том же AVD (`T-389-agenda-rerun.log`: 108 тестов
  `AgendaScreenTest` на andromacs_test2) — **BUILD SUCCESSFUL, 108/108**.
  Полный FAIL за PASS не выдан: финал честно зафиксировал «фаз с падениями: 1».
- Оснований считать регрессом НЕТ: тот же тест, тот же симптом, что в двух
  документированных случаях п.54; дельта гейта не трогает agenda/picker/IME
  restore; рерун зелёный на том же AVD.
- **НО: это ТРЕТЬЕ событие класса п.54** (schedule_keyS 2026-12-15, deadline_keyD
  2026-12-15, deadline_keyD 2026-12-16). Правило самого п.54 требует занести
  повтор в реестр и открыть задачу на picker/IME restore — на замороженном
  дереве этого нет → **M-1, обязательный пункт закрытия гейта** (docs-коммит:
  запись в п.54 + task на picker/IME restore). Продукту не мешает; ретраев- и
  R-RERUN-протокол соблюдён.

### 5.2 `99_occur` (промежуточный параллельный прогон 11:25, шард 1)

- Факт: «No visible element found: "demo\.org"» — дословно класс п.34
  («scrollUntilVisible … под нагрузкой двух эмуляторов … demo.org … при
  шардинге; точечный перепрогон зелёный»).
- До этого (10:47) 99 был PASS; финал (12:25) — PASS. Одноразовое падение
  промежуточного прогона, класс п.34, финал зелёный — легитимно; правило п.34
  («точечный перепрогон, результат гейта считать по сумме с пометкой»)
  перекрыто полным зелёным финальным ×2-прогоном. Оснований считать регрессом
  нет: дельта не трогает drawer/agenda-поверхности.

---

## 6. Находки

### 6.1 Minor

#### M-1. п.54: третье событие класса Agenda picker не занесено в реестр, задача picker/IME restore не открыта · minor (обязательный пункт закрытия)

**Где:** `docs/testing-flaky.md:622-633` (п.54); событие —
`build/connected-shard/20261216-120806/shard1.log` + `build/T-389-agenda-rerun.log`.

**Обоснование:** правило п.54: «повторы заносить сюда, следующее/третье
событие — задача на picker/IME restore». Событие 2026-12-16 — третье по счёту
(schedule 12-15, deadline 12-15, deadline 12-16), рерун зелёный, но ни записи
в п.54, ни задачи в диапазоне `7ddf0c80..HEAD` нет. Нарушенный пункт: AC-1
контракта («environmental reruns оформлены по testing-flaky») — оформление
выполнено наполовину (rerun есть, реестр-эскалация нет).

**Тест-репродьюсер:** не нужен (событие воспроизведено самим гейтом;
подтверждение класса — зелёный таргет-рерун 108/108 на том же AVD).

**Фикс:** docs-коммит при закрытии гейта: (а) дописать в п.54 событие
2026-12-16 (`20261216-120806/shard1.log`, рерун `T-389-agenda-rerun.log`);
(б) открыть задачу «picker/IME restore» по правилу (третья буква правила —
обязательная эскалация, не опция).

#### M-2. Свежие narrow/IME-визуали editor'а в дне гейта не переснимались · minor (observation)

**Где:** `build/visual-sanity/20261216-124631/` (только домашний экран
light/dark); контракт: «visual light/dark/narrow/IME и accessibility».

**Обоснование:** покрытие narrow/IME/a11y на гейте — поведенческое (50/107
флоу, real-IME фазы, TalkBack-гварды) + кумулятивные визуали milestone'а
(T-385/T-387/T-388 артефакты). Дельта гейта визуальных поверхностей не
трогает, поэтому строка контракта считаю закрытой; отмечаю для протокола.

**Тест-репродьюсер:** не требуется; по желанию — один проход
`visual-sanity.sh` с открытым редактором (narrow+IME) при закрытии.

**Фикс:** опционально переснять при закрытии; минимально — упомянуть в
task-файле, что визуали editor'а — кумулятивные T-385…T-388.

#### M-3. M-w с регионом за экраном теперь доскроллит вьюпорт к point — нет явного теста формы · minor (observation по классу §2)

**Где:** `EditorViewModel.kt:3620-3624` (kill-ring-save публикует запрос с
point на конце региона) + `EditorScreen.kt:2963` (сетка взводится).

**Обоснование:** все whole-file издатели — point-moving команды, где
«point виден после команды» — правильная семантика; M-w — единственная
форма, где Emacs point НЕ двигает, а приложение двигает (принятая конвенция
2026-12-06, не дефект фикса). Изменение видимого поведения (вьюпорт уедет к
концу региона, если тот за экраном) — стоит зафиксировать тестом, чтобы
будущие правки сетки не «оптимизировали» его молча.

**Тест-репродьюсер** (instrumented, `EditorScreenStateTest`, по образцу
wholeFile-теста): документ 121 строка; token 1 паркует вьюпорт наверху;
вызов onKillRingSave-пути с регионом [offset линии 61, offset+10] →
`after.value() > parkedPx` (point на конце региона виден).

**Фикс:** тест (можно в следующем тестовом круге, не блокирует гейт: поведение
следует из конвенции point).

#### M-4. Механика RED-состояния 104 не восстановима по артефактам до конца: срез показывает несekomponированную цель, а фикс — чисто вьюпортный · minor (observation)

**Где:** `build/T-389-fail-screen.xml` (editor-text без тела цели на момент
среза, `scrollable=false`) vs `EditorScreen.kt:3182-3196` (сетка = только
скролл).

**Обоснование:** поведенческая причинность фиксa доказана (§3: 2×2 RED/PASS
до фикса, PASS после; оракул RED→GREEN), но формальная цепочка «reveal →
композиция → follow-гонка» под нагрузкой двух эмуляторов из снятых
артефактов не собирается: на срезе целевой строки нет даже в проекции, тогда
как скролл не может показать нескомпонованную строку. Гипотезы (полоса
композиции/усечение a11y-текста, гонка adoption под нагрузкой) не
проверяются статически. Это не ставит под сомнение сам фикс (его зона
ответственности — детерминированный довод кареты — покрыта оракулом и
продуктовым флоу), но диагностическая запись в тесте («viewport rested
elsewhere») описывает не всё, что видно на срезе.

**Тест-репродьюсер** (instrumented, по сценарию 104): standalone-композиция
EditorScreen с overview-фолдингом (STARTUP) и целевой строкой в свёрнутом
поддереве; кража фокуса чужой кнопкой (как бар) → whole-file запрос на offset
цели → ассерты: (а) `field.text` содержит строку цели (reveal принят), (б)
`verticalScrollAxis().value() > 0` (сетка довела). На фиксе — оба зелёные;
(а) закрепляет reveal-слой, (б) — сетку.

**Фикс:** добавить инструментированный гварь сценария (следующий тестовый
круг); прод-кода не требует.

### 6.2 Ожидаемые шаги закрытия (не находки)

1. **Деплой**: debug-сборка после коммита, cp в `/Users/asriyanarthur/all/small-proj/`,
   sha256, строка в `docs/history/deployments.md` — по контракту шаг СТРОГО
   после этого ревью; в замороженном дереве законно отсутствует. После деплоя
   обновить AC-1/AC-3 в task-файле.
2. **Dogfood AC-4** (S-066 AC-7): чек-лист `home.org` у владельца — вне скоупа
   ревью, отмечен «ожидает владельца». M87 закрывается только после него.

---

## 7. Выполненные проверки ревью (полный список)

Чтение/сверка артефактов (без запусков):

1. `docs/tasks/T-389-m87-full-gate-dogfood.md` — контракт, AC, запреты.
2. `.git/logs/HEAD` — состав и время коммитов `7ddf0c80..HEAD`.
3. `EditorScreen.kt` — whole-file ветка синка (:2934-2965), сетка (:3182-3196),
   консьюмер (:1726-1741), `caretScrollTarget` (:1702-1717), взведения/сбросы
   `pendingCaretVisible`/`caretFollowSuspended` (все 20 упоминаний), settling
   (:3827-3862).
4. `EditorViewModel.kt` — все 9 издателей whole-file `EditorSelectionRequest`;
   `applyJump`/`revealNavigationTarget`/`accessibleJumpLine`;
   `startQueryReplace` → `applyJump` (:2649-2686).
5. `ProjectReplaceSession.kt` — beginFile/publishMatch (навигация сессии без
   отдельного jump-канала).
6. `EditorFolding.kt` (`foldedInto`, reveal), `StartupFolding.kt` (overview =
   collapseAll родителей → лист «Идеи» всегда виден — объясняет срез M-4).
7. `EditorScreenStateTest.kt:590-649` — оракул фикс-круга.
8. `scripts/connected-shard.sh:248-250` — `EXPECTED_TOTAL=768`.
9. Логи гейта: `T-389-check.log`, `-check-afterfix.log`, `-connected.log`,
   `-connected-afterfix.log`, `-connected-final.log`, `-agenda-rerun.log`,
   `-maestro-shard1/2.log`, `-maestro1/2-rerun.log`, `-flow104-rerun.log`,
   `-flow104-prefix.log`, `-caret-red/green/green2/green3/green4.log`,
   `-maestro1/2-final.log`, `-visual.log`, `-fail-diag.log`,
   `-fail-screen.xml`; `connected-shard/20261216-120806/*` (shard0/shard1,
   ime-фазы, rc=0); `visual-sanity/20261216-124605/124631` (hierarchy без
   ProgressBar в обоих).
10. `.maestro/out/20261216-104711…/104_project_replace.log`,
    `20261216-112536…/104_project_replace.log`, `…/99_occur.log` — ассерты
    падений.
11. `docs/testing-flaky.md` п.34/п.51/п.54; S-066 §9/§10; ADR-0027 §1/§4/§5/§6.
12. Grep-проверка отсутствия Outline-остатков в `app/src/main`
    (`Screen.Outline`/`OutlineScreen`/`outlineKeymap`/файловый pending-row).

---

## 8. Ограничения метода

- Shell в сессии ревьюера закрыт: `git show/diff` не выполнялись; состав
  диапазона восстановлен по reflog, содержимое коммитов — по текущему дереву
  (HEAD) со сверкой на артефакты прогонов. Точечный diff `c28ecceb`
  реконструирован с высокой, но не абсолютной уверенностью: финальные
  полные сьюты (connected 768 ×2, Maestro ×2) зелёные на HEAD — риск
  невидимой правки вне заявленных файлов низкий.
- Тесты/сборка не запускались (по условиям задачи факты гейта принимались с
  выборочной сверкой логов — сверено выше).
- STATE/BACKLOG/HANDOFF/lessons и прочие task-файлы — запрещённые входы,
  не читались; соответствующие пункты AC-3 отмечены как проверяемые при
  закрытии.

## 9. Резюме для закрытия гейта

M87 может закрываться владельческим dogfood (AC-4) после того, как primary
при закрытии: (1) деплой + строка реестра + факты гейта в task-файл (AC-1/AC-3);
(2) п.54-эскалация M-1 (запись третьего события + задача picker/IME restore);
(3) по желанию — M-2 пересъём editor-visual и/или приёмка M-3/M-4 как
follow-up задач следующего круга. Blocker/major — нет.
