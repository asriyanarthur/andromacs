# BACKLOG

Формат: задача → спецификация → milestone → статус.
Статусы: `in-progress`, `todo`, `blocked`. **Done-строки в таблицах запрещены**
(docs-lint, T-296): закрытая задача уходит в архив вместе с milestone.
Детали задач: [docs/tasks/](tasks/).

> В этом файле живут только **активные и запланированные** задачи. Закрытые
> milestone и процессные задачи — в едином архиве:
> [docs/history/milestones/](history/milestones/README.md) (один milestone —
> один файл; сводная таблица M0–M67 — там же).
> Milestone закрывается подтверждением владельца (AC) → раздел переносится в
> архив, в [STATE.md](STATE.md) остаётся строка сводной таблицы (правило —
> docs/15 п.7a).

## Активные задачи

### M87 — editor-only Org-буфер (P-012/S-066)

| Задача | Суть | Спека | Статус |
|---|---|---|---|
| [T-390](tasks/T-390-clamped-caret-input-dropped.md) | **Баг:** ввод на клампнутый caret в окне отбрасывается (решение владельца 2026-12-13 — пока как есть) | S-029/S-066/ADR-0027 | todo |
| [T-391](tasks/T-391-find-last-match-clamped-at-end.md) | **Баг:** последний матч поиска не поднимается на 10% от верха (S-043 FR-5, OQ-S066-3) | S-043/S-066 | todo |

> **T-394 закрыта 2026-12-17:** устойчивый memory-guard 400k/1MiB+ —
> 9 paired cycles, 10 PSS probes/stage, PSS 4×file и FAIL при median>budget
> с ≥8/9 over; heap 3×file/leak неизменны. Мутации RED, 5 isolated ×2/2,
> 2 connected 768/768, `check.sh` SUCCESS, R-REVIEW-IND PASS 0/0/0 —
> [task](tasks/T-394-memory-guard-400k-pss-noise.md),
> [ревью](reviews/T-394-memory-guard-review.md).

> **T-400 закрыта 2026-12-16** (команда владельца «продолжай разработку»):
> Agenda picker/IME restore (п.54, третье событие R-E2E). Root-cause
> стрессом ×30: `delay(120)` LaunchedEffect схлопывается виртуальным
> временем композиции — ретраи restore за ~26 мс, окно берёт фокус позже →
> IME навсегда скрыт. Фикс: restore-ретраи по реальному `view.postDelayed`
> с гейтом `hasWindowFocus()` + `DisposableEffect` (onDispose снимает
> колбэки) + оракул `awaitImeShown()`; 4 полных connected без падения
> класса (RUN1/RUN2 — 768/768 ×2; RUN3/RUN4 — только п.50 PSS-шум,
> A/B на `main`: красный-на-базе), `check.sh` SUCCESS, R-REVIEW-IND
> круг 2 PASS 0/0/0 ([отчёт](reviews/T-400-agenda-ime-restore-review.md)).
> П.54 закрыт; debug-деплой — [реестр](history/deployments.md) (верхняя
> строка); dogfood — [T-400](tasks/T-400-agenda-picker-ime-restore.md)
> § Dogfood, ожидает владельца.

> **T-392 закрыта 2026-12-16** (команда владельца «приступай к разработке
> т-392»): все 27 drawer-выборов Maestro переведены на канонический
> фильтр-блок с hideKeyboard; точечный батч 24/24, полный Maestro на двух
> AVD ×2 раунда 37/37 + 37/37, `check.sh` SUCCESS, R-REVIEW-IND PASS
> 0/0/4 ([отчёт](reviews/T-392-maestro-drawer-review.md)); п.37/43 реестра —
> устранены, обходы сняты; residual 104 → [п.55](testing-flaky.md) —
> [task](tasks/T-392-maestro-drawer-file-lookup.md).

### Сопровождение процесса

> **T-396 закрыта 2026-12-14** (ревью: круг 1 FAIL 0/3/2 → круг правок →
> круг 2 PASS 0/0/0): CI — второй гейт (concurrency, cargo-кэш, docs-lint
> в `check.sh`); commit-msg — Conventional Commits + task-guard +
> fixture-guard; ветки `task/T-xxx` для M/L; `task-close.sh`; START-HERE;
> minor после PASS — дефолт без круга; [ADR-0028](adr/0028-ci-second-gate-and-task-branches.md),
> [T-396](tasks/T-396-ci-gate-process-mechanization.md).

> **T-397 закрыта 2026-12-14** (решение владельца «лицензию берём
> предложенную»): лицензия проекта — **GPL-3.0-or-later**, `LICENSE` —
> канонический GPLv3, ADR-0029/DECISIONS/README/CHANGELOG обновлены;
> [T-397](tasks/T-397-license-gpl3-or-later.md).

> **P-012/S-066 — ЗАКРЫТ 2026-12-16 (M87, dogfood гейта «подтверждаю»):**
> [editor-only](proposals/P-012-unified-file-buffer.md) — один редактируемый
> Org-буфер; folding, narrowing и структурные команды прямо в редакторе;
> Outline удалён первым implementation-этапом без fallback; локальные правки
> dirty + общий undo + явный save, как в Emacs. Полный путь T-383…T-389
> (+T-393/T-395/T-398/T-399) — [архив](history/milestones/M87.md); гейт:
> connected 768/768, Maestro 37/37, ревью гейт-пакета PASS 0/0/4.
>
> **P-011/T-381/T-382 `cancelled`:** оптимизация тапа удаляемого Outline не
> реализуется; кода, тестов, ревью и деплоя не было. T-380/P-010 закрыты —
> указатель в «Закрытые пакеты».

> Задачи созданы 2026-12-10 по команде владельца «распиши задачи»;
> **старт реализации — команда владельца 2026-12-10 «приступай к реализации,
> в любом удобном порядке»** (порядок M85→M86 — предложение primary).
> M85 (multiple-cursors): [P-009](proposals/P-009-multiple-cursors.md)
> accepted, спека S-064/ADR-0025 accepted, OQ-058 закрыт. M86 (occur-edit):
> спека S-065/ADR-0026 accepted 2026-12-10 («ок по постановке»); ревью
> постановок обеих спеки закрыты правками contracts. Отложенные:
> OQ-S062-2, m-1/m-2(б)/T-2 ревью M84.
> **M85 закрыт 2026-12-10** (multiple-cursors, T-361…T-365 + T-370/T-371/T-372)
> — [архив M85](history/milestones/M85.md).

- **M86 ЗАКРЫТ 2026-12-11** (dogfood п.1–7 + нюансы, «принимаю догфуд»):
  occur-edit S-065/ADR-0026, T-366…T-369; гейт connected 541/541, Maestro
  46/46 флоу, ревью 2 круга 0/2/12 → 0/1/5, деплой `857a735` —
  [архив M86](history/milestones/M86.md). Отложенные находки — OQ-S065-4…7;
  наблюдение D-1 (фокус поля) и скролл-«преграда» → [T-376](tasks/T-376-chunked-scroll-windowed-editor.md)
  (todo).
- **T-368 закрыт 2026-12-11** (`d00779e`, 1 круг) — occur-edit apply:
  резолв цели в момент apply (буфер редактора / файл), stale-токены,
  all-or-nothing guard, одна undo-запись пакета, перескан после отказа,
  M-x-квартет + паритет-страж; JVM +56, OccurScreenTest 66/66, регресс
  Occur+editor 191/191 — [T-368](tasks/T-368-occur-edit-apply.md);
  далее T-369 (гейт M86: Maestro-флоу, полный гейт, ревью, деплой, dogfood).
- **T-375 ЗАКРЫТА 2026-12-11** (`d3c7ef0`, 1 круг) — иконка icon3 (робот
  Android с emacs-значком) + имя «Andromacs» с заглавной; **AC-4 подтверждён
  2026-12-11** («принимаю догфуд») — [T-375](tasks/T-375-app-icon-v3-andromacs-label.md)
  (заменяет иконку T-374 `412fcd0`).

- **T-367 закрыт 2026-12-10** (1 круг, `11c8ac5`) — occur-edit клавиши/UI/ввод:
  режим OCCUR_EDIT, self-insert (hook + целый коммит), OccurEditState в VM,
  modeline/dirty, lifecycle; 60/60 instrumented, мутационный контроль 3/3,
  visual light/dark + F-9, Maestro 00/99/101 — [T-367](tasks/T-367-occur-edit-keys-ui.md);
  apply — T-368 (закрыт).
- **T-366 закрыт 2026-12-10** (1 круг) — occur-edit ядро:
  `OccurEditState`/`OccurEditApply.planApply`/`rescanMatches` (S-065
  FR-2/FR-5), 38 unit + мутационный контроль, check.sh SUCCESS —
  [T-366](tasks/T-366-occur-edit-core.md); далее T-367.

- **T-355/T-356 закрыты 2026-12-10** (`4a59106`, 2 круга) — keymap повестки
  `s`/`d`/RET/C-u RET + паритет M-x (S-062): [T-355](tasks/T-355-agenda-schedule-deadline.md),
  [T-356](tasks/T-356-agenda-ret-parity.md); ревью M84 0/2/10 — major закрыты
  ([отчёт](reviews/M84-S-062-review.md)).
- **T-359 закрыт 2026-12-10** (`cf02f34`, 2 круга) — дефект гейта: парсер
  терял второй planning-ключ строки (DEADLINE поверх SCHEDULED) —
  [задача](tasks/T-359-planning-line-multi-keyword.md).

> Пакет P-007 «ускорение тестов, этап 2» **закрыт 2026-12-09**: все задачи
> T-338…T-344 + дефект T-345; ревью 0 blocker/2 major/12 minor — M-1/M-2
> исправлены, финальный гейт Maestro 43/43 на HEAD ([отчёт](reviews/P-007-test-speedup-review.md),
> [тайминги](testing-timings.md)). Итог: JVM 44→26 с, connected ~5 мин
> (шардинг ×2, host-GPU −33%), Maestro ~19 мин (шардинг), Robolectric-пилот
> ×10–14. Follow-up: T-346 (m-5/m-7 ревью). m-12 (пересмотренные цели
> T-342) — **принято владельцем 2026-12-09 («принимаю цели»)**.
> **2026-12-09, решение владельца по пилоту T-343:** быстрый Robolectric-класс
> — канон (79), instrumented `OutlineScreenTest` сокращён до 2 IME-тестов,
> `@Ignore` нет; connected 506 → 427 (`connected-shard.sh`, docs/15).

- **T-353 закрыт 2026-12-09** — occur/clocktable/поиск на буферном контракте
  S-061 (point/mark/регион, тап→point, RET/двойной→открытие, M-w в общий
  kill-ring; версия — паритет T-316 без правок); ревью round 1 0/0/7 —
  D-1/D-2/D-5/D-6/D-7 исправлены кругом 2, D-3/D-4 отложены на dogfood M83;
  находки F-1/F-2/F-3 — вход T-354 — [задача](tasks/T-353-occur-clocktable-search-version.md).

- **T-351 закрыт 2026-12-09** — `ListBuffer` (символьные offset-ы буфера списка)
  с JVM-тестами и мутационным контролем — [задача](tasks/T-351-listbuffer-core.md).

- **M82 закрыт 2026-12-10** (dogfood п.1–7 все подтверждены): Emacs всегда
  включён + автоперезапуск (P-008, S-063, ADR-0024; T-346…T-350 + дефект
  гейта T-358); гейт/деплой `52e633f` — [архив M82](history/milestones/M82.md),
  [T-349](tasks/T-349-emacs-always-on-gate.md).

- **T-358 закрыт 2026-12-09** — fling списка файлов в панели при секции
  «Буферы» (вложенный scroll, предсуществующий дефект) —
  [задача](tasks/T-358-drawer-buffers-fling.md).

- **T-350 закрыт 2026-12-09** — чистка документации пакета: живые документы
  переписаны, 71 исторический файл помечен, комментарии в коде переведены на
  ADR-0024 — [задача](tasks/T-350-emacs-always-on-docs.md).

- **T-348 закрыт 2026-12-09** — автоперезапуск движка после смерти процесса
  (один заместитель, запуски в области приложения, лимит 5 с), статус настроек
  следит за движком; `ENGINE_REQUIRED` удалён —
  [задача](tasks/T-348-emacs-autorestart-settings.md).

- **T-347 закрыт 2026-12-09** — Emacs всегда включён: настройка выключения
  убрана из модели/фабрики/экрана, движок запускается сам —
  [задача](tasks/T-347-emacs-always-on-model-launch.md); гейт пакета — T-349.

- **T-346 закрыт 2026-12-09** — git-слой: записи диагностики честно
  отражают отказ, осиротевшие замки восстанавливаются (follow-up ревью
  P-007); проверки зелёные, деплой — вместе с T-347 —
  [задача](tasks/T-346-git-perf-outcome-reflock.md).

- **T-337 закрыт 2026-12-08** — ускорение тестового контура: эмулятор
  проверок без окна (полный connected 60+ мин → 11,5 мин, Maestro 76 → 39 мин),
  тесты редактора разбиты на 6 зоновых классов — [задача](tasks/T-337-test-speedup.md),
  [ревью](reviews/T-337-test-speedup-review.md); наблюдения по продукту
  OQ-056/OQ-057 закрыты решением владельца «пусть так работает»
  ([реестр](OPEN-QUESTIONS.md)).

- **M80 закрыт 2026-12-08** («работает»/«подтверждаю»): mark/kill-ring S-059
  (T-314…T-324) + дефект dogfood T-335 — архив [M80](history/milestones/M80.md),
  гейт [T-336](tasks/T-336-m80-gate.md) (Maestro 35/8, check-90 PASS).

- **M81 закрыт 2026-12-08** (dogfood п.1–7 все подтверждены; дефекты п.3/п.4
  закрыты T-333/T-334) — архив [M81](history/milestones/M81.md), ревью —
  [отчёт](reviews/T-333-T-334-round3-review.md) (пакет:
  [M81-S-060](reviews/M81-S-060-input-layer-review.md)). Деплой —
  [реестр](history/deployments.md). Дрейв ДО-M70-флоу закрыт в
  [T-339](tasks/T-339-maestro-drift-flows.md) (Maestro 43/43); дальше —
  спеки фаз B/C (S-061/S-062) после P-008.

Пакет [P-008](proposals/P-008-emacs-always-on.md) «Emacs всегда включён» —
**закрыт 2026-12-10** (M82, dogfood п.1–7): спека
[S-063](specs/S-063-emacs-always-on.md), реализация
[ADR-0024](adr/0024-emacs-mandatory-and-always-on.md) — Emacs всегда включён.
Порядок работ (владелец, 2026-12-09: «порядок определи сам»;
выбрано primary): T-346 → P-008 → фазы B/C (M83 = S-061, M84 = S-062)
[P-006](proposals/P-006-everything-is-a-buffer.md). M83 закрыт 2026-12-10
(dogfood п.1–7); M84 (S-062) — старт по команде владельца (R-DEBT = 0).
M75 (T-303) закрыт 2026-12-05 («принимаю»);
M73 (S-054) и M74 (T-302) — [архив](history/milestones/README.md).

## Закрытые пакеты (указатели, без деталей)

- **T-385 / ADR-0027** (VisibleProjection State спайк и архитектура) — done 2026-12-12:
  GO R11 0/0/0, ADR R2 ACCEPT 0/0/0; [task](tasks/T-385-visible-projection-spike.md),
  [ADR](adr/0027-editor-only-visible-projection.md). Следующий этап — T-386.

- **T-380 / P-010** (outline без верхних панелей, нижняя status line с
  ⌨/✎/⤢, сужением/mark) — закрыто 2026-12-11 («принимаю»); независимое
  ревью PASS 0/0/0 — [T-380](tasks/T-380-outline-status-line.md),
  [ревью](reviews/T-380-review.md).
- **T-376** (chunked-scroll оконного редактора + рецентр widen + Emacs-narrowing
  для occur/прыжков, S-029/S-041) — закрыт 2026-12-11 по подтверждению владельца;
  auto-widen удалён, partial-EGV scan/rescan/edit покрыт, финальное ревью
  PASS 0/0/0 — [T-376](tasks/T-376-chunked-scroll-windowed-editor.md).
- **T-379** (C-v/M-v залипание в списках, S-058) — закрыт 2026-12-11
  («работает. закрывай.»): страница — прямой tween 100 мс без snap-back;
  debug снят при закрытии — [T-379](tasks/T-379-page-snap-stale-projection.md).
- **T-378** (outline: кнопка «⌨» + аппаратный Tab = org-cycle, S-036 §17) —
  закрыт 2026-12-11: «принимаю» + итоговая редакция по отменам владельца
  (шевроны/кнопка Tab/свайп-свёртка отменены) — [T-378](tasks/T-378-outline-fold-button-keyboard.md).

- **T-377** (outline C-v jump-return, stale-layout доводка страницы, S-058) —
  закрыт 2026-12-11: подтверждение владельца «теперь C-v/M-v работает
  хорошо» — [T-377](tasks/T-377-outline-page-snap-return.md).

- **S-064** (multiple-cursors: курсоры на строках/вхождениях, P-009), M85 —
  закрыт 2026-12-10 (dogfood п.1–7 подтверждён, «сработало, оба пункта»/«все
  работает»; дефекты dogfood → T-370/T-371/T-372); архив — [M85](history/milestones/M85.md).
- **S-062** (keymap повестки: командный паритет org-agenda, P-006 фаза C), M84 —
  закрыт 2026-12-10 (dogfood п.1–7 подтверждён, «все работает, закрывай задачу»;
  дефект dogfood п.1 → T-360); архив — [M84](history/milestones/M84.md).
- **S-061** (буферные списки: символьный point/mark на всех списковых
  поверхностях, P-006 фаза B), M83 — закрыт 2026-12-10 (dogfood п.1–7,
  «принимаю оба, закрывай»); архив — [M83](history/milestones/M83.md).
- **S-063** (Emacs всегда включён + автоперезапуск, P-008/ADR-0024), M82 —
  закрыт 2026-12-10 (dogfood п.1–7 все подтверждены); архив —
  [M82](history/milestones/M82.md).
- **S-058** (Emacs-клавиатура во всех режимах: слой, `M-x`, страницы,
  isearch, `M-s o`), M79 — закрыт 2026-12-07 («ок» владельца по dogfood);
  ревью — [отчёт](reviews/M79-M80-keys-isearch-review.md); архив —
  [M79](history/milestones/M79.md).
- **S-059** (mark/region, kill-ring, `M-w`/`C-y`/`M-y` по Emacs), M80 —
  закрыт 2026-12-08 («работает»/«подтверждаю»; дефект dogfood T-335, ревью
  4 круга 0/0); архив — [M80](history/milestones/M80.md).
- **S-049** (M-x 30/29/16/10/10), M66–M69 — закрыт 2026-12-03 («принимаю»).
- **S-054** (не наследуемые теги в org-запросах), M73 — закрыт 2026-12-05
  («принимаю»; ревью — [отчёт](reviews/S-054-review-tags-exclusion.md)).
- **M76** (повестка «Даты» как org-agenda, просрочка по планированию, курсор через сетку; T-304, T-305, T-307) — закрыт 2026-12-06 («подтверждаю»).
- **M75** (повестка: дата из тела задачи, T-303) — закрыт 2026-12-05 («принимаю»).
- **M74** (IME повестки и файловый drawer, T-302) — закрыт 2026-12-05 («принимаю»).
- **S-053** (редактируемая повестка), M70 — закрыт 2026-12-04 («принимаю»).
- **S-053 FR-11** (`RET`), M71 — закрыт 2026-12-04 («подтверждаю»).
- **S-053 FR-7** (журнал `source`), M72 — закрыт 2026-12-04.
- Сопровождение процесса T-215…T-295 — [архив](history/milestones/README.md);
  исторические решения владельца — [process-notes.md](history/process-notes.md).

## Правила ведения

- Новая задача → файл по [docs/tasks/TEMPLATE.md](tasks/TEMPLATE.md); для
  S-задач (≤ полдня, ≤3 файлов) — укороченная форма
  [docs/tasks/TEMPLATE-S.md](tasks/TEMPLATE-S.md). + строка в этом документе.
- Смена статуса → обновить здесь, в файле задачи и в STATE.md (в одном коммите).
- Задача без спецификации не планируется (SDD); исключение — тривиальные фиксы
  и сопровождение процесса (docs/15 п.1).
- Milestone закрыт (AC подтверждён владельцем) → раздел переносится в
  [docs/history/milestones/](history/milestones/README.md) (файл M<N>);
  done-строки из BACKLOG убираются (docs-lint).
- Деплой владельцу — с dogfood-чек-листом (R-DEPLOY, раздел «Dogfood» в
  task-файле); подтверждение AC — по пунктам чек-листа.
- Долг подтверждения: не более **двух** milestone с «AC ожидается»
  одновременно (docs/15, R-DEBT).
