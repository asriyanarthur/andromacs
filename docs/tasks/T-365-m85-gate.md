# T-365: гейт M85 — multiple-cursors (Maestro, перф, ревью, деплой, dogfood)

- **ID:** T-365
- **Статус:** `done` (2026-12-10; гейт зелёный, деплой, dogfood п.1–7
  подтверждён владельцем — M85 закрыт, [архив](../history/milestones/M85.md)
  с отчётом пакета R-MODEL; дефекты dogfood T-370/T-371/T-372 закрыты)
- **Milestone:** M85 (закрывающая)
- **Связь со спецификацией:** [S-064](../specs/S-064-multiple-cursors.md)
  AC-1…AC-7 (канон — [P-009 §7](../proposals/P-009-multiple-cursors.md))
- **Обоснование выбора движка:** `не применимо` — гейт/деплой;
  Org-семантика не затрагивается (R-ENGINE).

## Контекст

Финальная задача пакета M85 (T-361…T-364). Полный регресс-гейт — один раз
на пакет (docs/15 § «Режимы разработки» п.5); деплой после коммита (R-DEPLOY);
независимое ревью пакета (R-REVIEW-IND) до закрытия; подтверждение владельца
по dogfood-чек-листу закрывает M85 (R-DEBT).

## Описание работы

1. Новый Maestro-флоу mc — **№110** (`110_mc_mark_lines.yaml`, следующий
   свободный после 109): M-x-вход маркировки mxOnly-командой
   `mc/mark-previous-lines` (тап по описанию палитры — урок HANDOFF),
   `inputText`-набор «XX» (fan-out на обе позиции), проверка текста,
   `RET`-выход + контрольный набор «Y» только в master; трассировка
   по шагам (R-TRACE); одноразовый прогон автором `--only 00,110` до гейта.
2. Полный гейт: `scripts/check.sh` → `scripts/connected-shard.sh`
   (EXPECTED_TOTAL обновить под новые тесты) → полный Maestro шардингом ×2
   (`.maestro/run.sh --shard`) → check-90 → перф-замер: набор со 100
   курсорами на `large-400k.org` (оконный режим), базы docs/11 до/после →
   visual light/dark (`scripts/visual-sanity.sh`).
3. Независимое ревью пакета (R-REVIEW-IND): ревьюер со свежим контекстом,
   вход — S-064 + контракты T-361…T-364 + diff диапазона; отчёт в
   `docs/reviews/`; blocker/major исправлены до закрытия.
   **Диапазон — `7b56dee..167d885`** (весь код M85: T-362+T-363+T-364);
   указанный в HANDOFF `f370617..167d885` исключал коммиты T-362/T-363 —
   взят полный диапазон контракта («контракты T-361…T-364»). Ревьюеру
   переданы только контрактные разделы task-файлов (без отчётов автора).
4. Деплой (R-DEPLOY): сборка ПОСЛЕ коммита (чистое дерево) → `cp` в
   `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → shasum → строка
   в `docs/history/deployments.md` → dogfood-чек-лист владельцу.
5. Закрытие: «принимаю» владельца по пунктам чек-листа → архив M85,
   STATE/BACKLOG, отчёт пакета (счётчики кругов/делегаций/находок, R-MODEL).

## Фикс-круг находок ревью (R-REVIEW-IND, отчёт M85-S-064-review.md)

Ревью 2026-12-10: **0 blocker / 7 major / 8 minor**. Major исправляются до
закрытия M85; круг входит в T-365 (паттерн M84: ревью → фиксы → гейт).
Репродьюсеры ревьюера — обязательные тесты круга (red до фикса, green после).

- **M-1** mark-all/mark-previous: непересекающиеся вхождения (канон
  search-forward/backward: шаг от конца совпадения; previous — конец ≤
  границы поиска); matches, пересекающие регион master/принятых fake,
  пропускаются (предусловие replaceRanges FR-2).
- **M-2** маркировка с тач-выделением: регион master учитывается
  (`mcMaster()`), point — cursor-сторона; первый C-> не дублирует вхождение.
- **M-3** страж `mcFanOutOverlaps`: zero-width вставка на начале/внутри
  региона — пересечение → фолбэк только master (M-4), не композит.
- **M-4** ctrl-коммит хорды при активном регионе: резолв ДО fan-out
  (single-char замена региона в окне Ctrl), вердикт OQ-S064-1 выполняется.
- **M-5** префиксы C-S-c/C-c потребляются коммитом и ВНЕ mc (FR-9 исключение).
- **M-6** `shiftMcBoundaries`: материализация фантомной строки на EOF
  (delta += 1 для правок с end == total при финальном newline); границы
  narrowing/edit-window расширяются.
- **M-7** `replaceRanges`: zero-width правка с пустой заменой — тождество
  (no-op guard); C-d на EOF в mc не вставляет newline.
- **m-1** DEL на EOF в mc удаляет финальный newline (паритет одиночного
  DEL); no-op fan-out не пишет undo-снапшот (guard по содержанию).
  Амандмент спеки: инвариант TC-2 — финальный newline сохраняется, только
  если правка его НЕ покрывает.
- **m-2** modeline показывает `mc:1`, пока режим активен (FR-5: N с master;
  авто-выхода при слиянии спека не предусматривает).
- **m-3** ОТКЛОНЕНО с обоснованием: канон Emacs `current-column` в
  point-max буфера с финальным newline = длина последней строки (фантомной
  строки в Emacs нет); колонка len+1 — дефект (закрыт гейт-дефектом D-1
  clamp'ом), колонка 0 из репродьюсера ревьюера канону не соответствует.
- **m-4** баннер: потреблённая VM-подсказка не показывается повторно после
  локальной (token-consume).
- **m-5** амандмент спеки FR-8: имя события `ui.editor.emacs_key` (формат
  S-047/T-267, контракт T-363 «без новых форматов»).
- **m-6** edit-lines с пустым результатом (регион на одной строке) —
  осмысленная подсказка, не «no more matches found.».
- **m-7** backward тач-выделение: mcMasterPoint — cursor-сторона
  (selection.start поля), паритет с mcPoint() экрана.
- **m-8** оконный/narrowed instrumented-страж: ассерты границ
  window/narrowing после line-count-меняющих правок + кейс правки на
  point-max (M-6).
- **D-1 (гейт-дефект, авторский прогон флоу 110):** колонка маркировки в
  point-max = len+1 (финальный \n считался символом строки) — clamp колонки
  к длине строки-якоря (`pointColumn`), тесты-репродьюсеры в
  MultiCursorMarkTest. Наблюдение: тот же off-by-one в вертикальном
  движении EmacsMotion (S-047, предсуществующий) — отдельная задача,
  сообщить владельцу; в гейте не правится.
- **D-3 (гейт-находка, харнесс):** двойной `hideKeyboard` в 100/39c
  несовместим с M81 rebind-raise IME после закрытия палитры: на ТИХОМ
  эмуляторе raise попадает в окно проверки Maestro («Couldn't hide»),
  под нагрузкой шардов — не успевал (прежние гейты шли шардами/фоном).
  Продуктовый agenda-путь M85 не менял (проверено по diff). Фикс харнесса:
  Back #2 — `pressKey: "BACK"` без ассерта IME; IME после закрытия палитры
  гасится открытием drawer (п.21) / повторным hideKeyboard при открытом
  IME. 100/39c PASS на тихом после фикса (`deaa4bd`).
- **D-2 (перф-сценарий, НЕ дефект продукта):** scratch-флоу zz_mc_perf
  строил регион plain DPAD_DOWN — Android-движение поля идёт через
  `onSelectionChanged` и снимает mark (S-059 deactivate-mark), регион не
  строился, edit-lines давал подсказку. Фокус-дефекта нет. Scratch удалён;
  перф-замер — instrumented-проба `EditorMultiCursorPerfTest` (KeyInput-
  инъекция C-SPC+C-n×99+C-S-c C-S-c, FR-10; 20 коммитов ×100 курсоров на
  ~400 КиБ оконном буфере + контрольные 10 коммитов одиночного курсора;
  PROBE-латентность в logcat → отчёт гейта/реестр таймингов).

## Самопроверка фикс-круга по находкам ревью (R-DISCIPLINE)

| Находка | Фикс (файл) | Проверка |
|---|---|---|
| M-1 | MultiCursorState: previous `lastIndexOf(before-len)`, mark-all шаг от конца + skip пересечений с master | MultiCursorMarkTest: 3 репродьюсера (red→green) |
| M-2 | VM mcMarkLikeThis/mcMarkAll/mcMarkLines/mcEditLines: `MasterCursor(p, mark ?: mcTouchMark())`; mcTouchMark = selectionEnd (anchor) | EditorViewModelMultiCursorTest: touch forward/backward (red→green) |
| M-3 | VM mcFanOutOverlaps: zero-width на начале региона = пересечение → фолбэк | VM-тест insert at fake region start (red→green) |
| M-4 | EditorKeys.replacedRegionChar + ctrl-блок экрана (резолв до fan-out), RET-регион | EditorKeysTest 2 теста; instrumented ctrlCommitWithActiveRegionMarksNextNotReplaces |
| M-5 | гейт потребления `|| resolution is Resolution.Prefix` (вне mc) | instrumented ctrlCommitPrefixEntersEditLinesOutsideMc |
| M-6 | shiftMcBoundaries: atEof-ветки (материализация/потребление фантомной строки) | VM-тест narrowing grows after insert at point-max (red→green) |
| M-7 | replaceRanges: filter zero-width empty правок (тождество) | EditorBufferReplaceRangesTest identity (red→green) |
| m-1 | replaceRanges: coversFinalNewline → newline следует тексту; applyMcEdit guard по содержанию | 2 core-теста + VM DEL-at-EOF/no-op-undo (red→green) |
| m-2 | modeline `mcCount > 0` (mc:1 пока режим активен) | instrumented-регресс mc-классов (modeline-ассерты) |
| m-3 | ОТКЛОНЕНО: Emacs current-column в point-max = len(last); D-1 clamp каноничен | обоснование в фикс-круге; MultiCursorMarkTest D-1 |
| m-4 | mcHintShownToken: потреблённый VM-hint не повторяется | код-ревью diff (instrumented-баннер сценарий не добавлен — minor, визуальная проверка на гейте) |
| m-5 | амандмент спеки FR-8 (emacs_key) | docs-lint |
| m-6 | mcEnterOrExtend emptyHint; edit-lines → «Mark a set of lines first» | код + VM-тесты edit-lines (существующие) |
| m-7 | onSelectionChanged: mcMasterPoint = selectionStart (cursor-сторона) | VM-тест backward touch (red→green) |
| m-8 | EditorMultiCursorWindowedTest: ассерт видимости хвоста после C-j на END сужения | connected 2/2 (мутационный контроль: без shiftMcBoundaries ассерт падает) |
| D-1 | pointColumn clamp (ядро) | MultiCursorMarkTest 2 репродьюсера + флоу 110 |

## Прогоны фикс-круга и перф (2026-12-10)

- JVM: :core:editor 428/0 (репродьюсеры M-1/M-7/m-1/D-1), :app +
  :core:keys зелёные (репродьюсеры M-2/M-3/M-6/m-1/m-7, replacedRegionChar).
- Connected точечно (R-INSTR): 8 классов редактора — 1 круг падения
  (M-4/M-5-тесты шли через performCyrillicChord — у редактора `view == null`,
  no-op; переведены на composeKeyInput CtrlLeft + performTextInput), затем
  EditorMultiCursorTest 10/10 + EditorMultiCursorWindowedTest 2/2 (m-8) +
  EditorMultiCursorPerfTest 1/1.
- **Перф-замер (тихий эмулятор, проба EditorMultiCursorPerfTest):** 100
  курсоров / ~407 КиБ / оконный режим: 20 IME-коммитов fan-out —
  **avg 298 мс, max 333 мс, sum 5671 мс**; контрольные 10 коммитов
  одиночного курсора на том же буфере — avg 241 мс, max 284 мс;
  **фактор 1.2**, ANR нет. База оконного набора T-161 ≈0.55 с/симв
  (Maestro IME-латентность) — не хуже; бюджет NFR §6 выполнен.
- Maestro 110 (TC-7): PASS авторским прогоном (2 круга: D-1-колонка →
  сценарий на внутренней позиции) и в шарде 2 гейта.
- **Гейт Maestro шардинг ×2** (45 флоу, 46 прогонов с 00 на каждом):
  42/46 PASS, check-90 FAIL=0 (шард 2), пост-проверки 90 PASS, PSS 116 МБ.
  4 падения — известные environmental-классы: 99/101 «No visible element
  demo.org» (testing-flaky п.34, fling drawer под нагрузкой двух эмуляторов),
  100/39c «Couldn't hide the keyboard» (п.25, BACK/IME-состояние под
  нагрузкой). Правило п.34/R-RERUN: точечный перепрогон на одном тихом
  эмуляторе (AVD2 остановлен), результат гейта — по сумме с пометкой.
  Ретрай: 99/101 PASS (п.34 подтверждён); 100/39c падают и на тихом →
  D-3 (харнесс), фикс паттерна → PASS. **Итог Maestro: 45/45 флоу.**
- **Visual (TC-8):** home light/dark (`build/visual-sanity/20261210-164229/`)
  и mc light/dark (`build/visual-sanity/mc-t365/`, adb-хорды C-2/C-n/C-S-c) —
  фон/читаемость блок-курсоров и `mc:2` подтверждены снимками.
- **Полный гейт:** check.sh SUCCESS; connected-shard 486/0 (страж PASS);
  Maestro 45/45 + check-90 FAIL=0 + пост-90 PASS; перф фактор 1.2; visual.
  Коммиты фикс-круга `40ca4ff`, харнесс `deaa4bd`. Далее: деплой (R-DEPLOY)
  и dogfood-чек-лист P-009 §7 владельцу.

## Acceptance criteria

- AC-1…AC-7 S-064/P-009 §7 подтверждены прогонами и владельцем.
- AC-8: полный гейт зелёный (check.sh, connected 100%, Maestro все флоу
  включая новый, check-90 PASS); перф-замер в реестре таймингов и отчёте.
- AC-9: ревью пакета проведено, blocker/major закрыты; деплой в реестре;
  дерево чистое, `BuildConfig.GIT_COMMIT` честный.

## Definition of done

AC выполнены; docs обновлены (STATE ≤80, BACKLOG без done-строк, архив M85,
CHANGELOG ≤3 строк); коммиты Conventional; handoff (R-HANDOFF).

## Dogfood-чек-лист

Канон — [P-009 §7](../proposals/P-009-multiple-cursors.md) (7 пунктов):
1. Регион `C-SPC`+движение → `C-S-c C-S-c` → курсоры на каждой строке;
   набор — текст на всех строках.
2. Слово выделено → `C->` ×2 → ещё два вхождения с регионом; набор заменяет
   все; `C-g` — регионы снялись, курсоры остались; `C-g` — курсоры ушли.
3. `C-c C-<` по выделенному слову — все вхождения; modeline `mc:N`.
4. `RET` — режим вышел без newline; повторный вход, `C-j` — newline на всех.
5. Без региона `C->` — курсор на следующей строке в той же колонке; набор
   на обеих строках.
6. Большой файл (>150 КиБ): курсоры вне окна получают правки; набор не
   тормозит.
7. Сохранение в mc-режиме — файл записан, режим жив; выход из буфера —
   курсоры сброшены.

### Результаты dogfood (владелец, 2026-12-10, UK)

- **п.1, 2, 5, 6 — подтверждены** («остальные пункты работают»).
- **п.3 — «не работает на Unexpected Keyboard»** (симптом «ничего не
  происходит», латиница) — расследование: hardware-путь mark-all покрыт
  instrumented (`markAll_newlineFansOut_…`); коммит-путь ЙЦУКЕН (окно Ctrl)
  добавлен репродьюсером `ctrlCommitPrefixMarkAllWithRegion` (зелёный,
  `e47414d`). Гипотеза — таймаут префикса 2 с / повторный C-c (журнал спайка
  T-361 показывал оба); владельцу выдана инструкция перепроверки (<2 с) и
  разъяснение ожидания (все вхождения, не одно). Ждём перепроверку/журнал.
- **п.4 — подтверждён владельцем 2026-12-10** («п.4 работает») после
  уточнённой инструкции (вход без региона, RET-выход без newline, повторный
  вход, C-j; нюанс transient-mark).
- **Дефект выделений с клавиатуры (2026-12-10, сборка eb7fe78):** «C-SPC →
  C-f застревает, C-n не работает в режиме выделения» →
  [T-371](T-371-region-motion-anchor.md): якорь движений от mark вместо
  курсора + потеря region-запроса в оконном пути + эхо IME; фикс `19d2a38`,
  деплой `862c265`. **Подтверждён владельцем 2026-12-10 («дефект t-371
  исправлен»)**. Перепроверки п.3/п.7 — в новой сессии (решение владельца).
- **п.7 — дефект ИНСТРУКЦИИ, не приложения:** `C-x C-s` в приложении НЕ
  был связан (S-047 §3 не-цель фаза 2, префикс `C-x` пуст); сохранение —
  кнопка top bar (`editor-save`) или M-x `save-buffer`; в mc-режиме save
  работает, режим жив (instrumented `markAll_newlineFansOut_andSaveKeepsMode`).
  Кнопка осталась активной, т.к. `C-x C-s` ничего не сохранил (буфер dirty).
  **Решение владельца 2026-12-10: «сделай чтобы они были взаимозаменяющими»**
  → [T-370](T-370-editor-save-key.md): биндинг `C-x C-s` = save-buffer
  (EDITOR+MC), тот же `onSave`, что кнопка/M-x.
- **ФИНАЛ (2026-12-10): п.3/п.7 подтверждены владельцем** («сработало, оба
  пункта»); замечание тач-выделения при mark → [T-372](T-372-touch-selection-mark.md)
  (закрыт `b4243ee`, подтверждён — «все работает»). **Dogfood п.1–7 закрыт,
  M85 закрыт** — [архив](../history/milestones/M85.md) (отчёт пакета R-MODEL).

## Необходимые тесты

Новый Maestro-флоу + полный гейт (п.2); точечные перезапуски после фиксов —
`--only 00,<затронутые>` (R-RERUN).

## Риски

- Флейки environment → `docs/testing-flaky.md` перед расследованием;
- Перф N курсоров → batch-API T-362, лимит 1000; замер до/после в отчёте.

## Зависимости

- От: T-361…T-364; на: закрытие M85, старт M86 (по решению владельца).

## Оценка сложности

M (1 день)

## Затронутые файлы

- `.maestro/<новый флоу>.yaml`, `scripts/connected-shard.sh` (EXPECTED_TOTAL),
  `docs/reviews/…`, `docs/history/deployments.md`, `docs/history/milestones/M85.md`,
  STATE/BACKLOG/CHANGELOG, этот файл.

## Точка возобновления

**Гейт зелёный, деплой выполнен 2026-12-10, ждём dogfood владельца**
(чек-лист § Dogfood = P-009 §7). Коммиты: фикс-круг `40ca4ff`, харнесс
`deaa4bd`, docs `55c728b`; деплой-реестр/handoff — отдельный docs-коммит.
Прогоны: check.sh SUCCESS; connected-shard 486/0; Maestro 45/45
(шарды 42/46 + ретраи 99/101 п.34 и 100/39c D-3); check-90 FAIL=0;
перф фактор 1.2; visual home+mc light/dark. После подтверждения:
архив M85, STATE/BACKLOG, отчёт пакета (R-MODEL: круги задач пакета —
T-362 1, T-363 1, T-364 1, T-365 2 (D-1-колонка флоу + D-3-харнесс);
делегаций R-DELEG 0, эскалаций R-ESC 0, ревью 1 (0/7/8)); затем M86.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-10 | Создан по команде владельца «распиши задачи» (P-009 accepted) |
| 2026-12-10 | Старт («продолжай разработку»): ревью M85 (0/7/8) → фикс-круг `40ca4ff` (репродьюсеры red→green, амандменты S-064); гейт: 486/0, Maestro 45/45 (110 новый, ретраи п.34/D-3), перф фактор 1.2, visual; деплой `55c728b`. Круги: 2 (D-1, D-3). Модель: primary (qwen4-max); ревью — субагент qwen4-max#high |
