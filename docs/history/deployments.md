# Реестр деплоев — единственный источник фактов о сборках в папке тестирования

> Правило: docs/15 п.7б / R-DEPLOY. Строку пишет **primary** после деплоя
> (до 2026-11-25 — по отчёту deployer'а). STATE.md, шапки спек и CHANGELOG
> на реестр **ссылаются**, а не копируют коммиты/хеши/размеры.
>
> Папка тестирования: `/Users/asriyanarthur/all/projects/2021-01-01 progs/`
> Имя файла фиксировано: `andromacs-app-debug-arm64-v8a.apk` (перезаписывается).
> Выпускается только debug (release не подписан). sha256 — первые 16 символов
> (полные — в task-файлах гейтов).

| Дата | Milestone / задача | Коммит | Размер (Б) | sha256 | Примечание |
|---|---|---|---|---|---|
| 2026-12-02 | T-265 (S-044 FR-R4) — query-replace из outline | `0a3eb6b` | 48 356 106 | `365b2522552bd4dc…` | Буферная пара в M-x outline (29/19/7): открывает редактор того же файла на верхней видимой строке + одноразовый автодиалог literal/regex; outline не мутируется; JVM + connected OutlineScreen/EditorScreen 135/0, Maestro 00,106 PASS, visual light+dark; AC-5 ожидает dogfood |
| 2026-12-02 | M59 dogfood-фикс (T-276) — clocktable: CLOCK-строки приложения | `59437e3` | 48 356 106 | `72c39ab78837a5cc…` | `ClockEngine` пишет полное закрытие `--[YYYY-MM-DD Day HH:MM]`; `clock/table` нормализует старые компактные `--HH:MM` в temp-копиях (зеркало read-only); образец владельца — `0:10` вместо `0:00`; core editor 352/0, core emacs 157/0, app 1019/0, selftest 248/0, Maestro 00,105 PASS |
| 2026-12-02 | M64 (T-275) — дефолт agenda «Даты» как org-agenda | `1fd6082` | 48 356 106 | `7ce44ec424773e9f…` | Повестка при открытии — «Даты»: неделя датами + просрочка в дне сегодня (Emacs-раскладка), «Без даты» в «Неделе»/«Списке»; JVM 1019/0, AgendaScreenTest 59/0, Maestro 00,70,75,80,85 5/5, visual light+dark; AC «принимаю» 2026-12-02 |
| 2026-12-02 | M63 (T-274) — удаление KeyBar | `c437905` | 48 356 106 | `c0c9137c896f01b6…` | Панель над клавиатурой (Esc/Ctrl/Alt/Shift/Tab + стрелки `← ↑ ↓ →`) удалена полностью по запросу владельца; аппаратные Emacs-клавиши и курсор-блок остаются; EditorScreenTest 56/0, visual light+dark с открытой IME; AC ожидает dogfood |
| 2026-12-02 | M62 dogfood-фиксы (T-272/T-273) | `b69cf3a` | 48 658 203 | `6302de859e418d7b…` | C-n/C-p по экранным строкам (visual-line паритет Emacs, OQ-S047-3 закрыт) + фикс прыжка через строку на eol/пустой строке; синхронное применение selection (hardening T-272); EditorScreenTest 58/0, Maestro 00,106,97,102,103 5/5; AC M62 ожидает dogfood |
| 2026-12-02 | M62 финал (гейт T-270 + T-271) | `6bce73a` | 48 654 404 | `ea37520ade83892e…` | Финальный артефакт M62 на чистом дереве (код = 109be01, тест-онли/докс-коммит поверх): Emacs-клавиши + курсор-блок; гейт: JVM 2225/0, connected 66/0, Maestro 00,97,102,103,104,106,90 — 7/7, check-90 FAIL=0, visual light+dark; S-047 implemented, AC ожидает dogfood |
| 2026-12-02 | M62 (T-269) — курсор-блок + тумблер | `109be01` | 48 654 404 | `b88fa2fb97707833…` | Курсор-блок как в Emacs (полупрозрачный primary под текстом, ширина ячейки у \n/пустых строк), тумблер «Курсор блоком (как в Emacs)» в настройках (default ON); включает Emacs-клавиши T-268; 66/0 instrumented (EditorScreen+Settings), visual light+dark с IME; гейт T-270 подтверждает артефакт |
| 2026-12-01 | M62 (T-266…T-268) — Emacs-клавиши редактора | `4cecbf2` | 48 593 889 | `ac7fe36af802657f…` | C-f/C-b/C-n/C-p/C-a/C-e/M-f/M-b/C-v/M-v/M-</M-> через KeyBar (залипший Ctrl/Alt + буква) и аппаратную клавиатуру; C-s/C-r — панель поиска, C-g — отмена; текст/undo/dirty не трогаются, окно следует за point; EmacsMotionTest 26/0, MovePointTest 12/0, EmacsKeysTest 10/0, EditorScreenTest 52/0, Maestro 00,106 2/2; курсор-блок — следующий этап T-269 |
| 2026-11-27 | T-264 круг 3 (S-046 folding-персистентность .el) — live-гейт закрыт | `bbfa314` | 48 298 824 | `c27ec66457ec224f…` | GC-ключи root-relative, dirty-флаг, FR-7 журнал, flush на applicationScope (flushAsync), source=registry/persisted/startup; **live-гейт на эмуляторе: Maestro fold_persist + AC-6 00/30/35/40/80 6/6, instrumented FoldingPersistence 5/0 (реальный IO) + OutlineScreen 72/0**; JVM :app 987/0 + parser 409/0, docs-lint SUCCESS; APK на чистом дереве (запечён bbfa314 без dirty); S-046 implemented |
| 2026-11-24 | M60 dogfood-фиксы (T-262+T-263) | `a8be7cb` | 48 343 273 | `3003838343256e5f…` | Поиск: КАЖДЫЙ матч на 10% видимой области (включая конец списка/документа и открытую клавиатуру — imePadding+adjustResize); agenda компактнее (padding 2dp, lineHeight ×1.2, XS ~43 строки/экран); 970/0, connected 147/0+115/0, Maestro 3/3+4/4 |
| 2026-11-24 | Финал пакета S-043 (M55…M59, гейт T-259/T-261) | `6ca3927` | 48 057 006 | `db0148f4b43d693d…` | Полный пакет: быстрая agenda (нативный дефолт/индекс моста v7/коалесинг), agenda UX (жесты/‹ ›/3 режима/теги) + иконка андроид, шрифт XS/S/M/L, landscape-drawer, widen-якорь, поиск M-x/10%/Back/regexp/editor-find, полный M-x + org-time-stamp, replace буфера/проекта, org-clocktable (*Clocktable*); гейт: JVM 2125/0, connected 325/0, selftest 241/0, Maestro 39/39, check-90 PASS |
| 2026-11-24 | M58 (T-256+T-257) | `60b6d77` | 48 281 786 | `33142f8fabb99e27…` | Replace: query-replace буфера (y/n/!/q, undo по шагам, флоу 103) + project-replace по зеркалу (dry-run, CAS-конфликты, стоп сохраняет, флоу 104); JVM 2078/0, connected 180/0+46/0 |
| 2026-11-24 | M57 (T-251…T-255) | `d184825` | 48 031 394 | `e4e00fc1845a9943…` | Шрифт XS/S/M/L; landscape-drawer modal; widen-якорь фокуса; поиск M-x/10%/Back/regexp/editor-find (флоу 102); полный M-x + панель outline иконки + org-time-stamp; app 884/0, instrumented 107/0, Maestro 14/14 |
| 2026-11-24 | M56 (T-249+T-250) | `4f36941` | 48 259 446 | `891469fecf0ea1c1…` | Agenda UX: тап—открыть без сужения/долгий—меню, нижняя панель ‹ › + 3 режима вида (Неделя/Список/Даты), теги-чипы; иконка андроид #3DDC84 на #7F5AB6; app 840/0, AgendaScreenTest 59/0, Maestro 00,70,75,80,85 — 5/0 (30 флоу ☰→свайп — полный сьют на финальном гейте) |
| 2026-11-23 | M55 финал (T-247+T-248) | `fcc5fc3` | 48 025 354 | `0638e3da5993cacd…` | Коалесинг стартовых refresh: залп 3→1+обоснованный trailing, 0 failure, отмена→outcome=coalesced (окно 200 мс, leading+single-flight); гейт T-248: app 821/0, emacs 143/0, logging 27/0, parser 377/0, io 253/0, AgendaScreenTest 55/0, selftest 204/0, Maestro 00,70,75,80,85 — 5/0 |
| 2026-11-23 | M55 dogfood (T-245+T-246) | `56d3fd5` | 48 025 354 | `28f6227c48f175e6…` | Быстрая agenda: дефолтный вид всегда нативный (~30 мс, Emacs только org-query, метка «нативная»); agenda/build моста из in-memory индекса (версия 6, тёплый ~67 мс); app 816/0, emacs 143/0, AgendaScreenTest 55/0, selftest 204/0, Maestro 00,70,75,80,85 — 5/0 |
| 2026-11-23 | M54 dogfood-3 (T-244) | `5291698` | 48 025 354 | `4f59e496f39cfec2…` | Атомарное открытие outline из agenda: один кадр (сужение+STARTUP сразу), WhileSubscribed rows (fan-out retained-VM устранён), one-shot скролл; эмиссии narrow/flatten 20→7 на сценарий; app 814/0, OutlineScreenTest 60/0, Maestro 00,30,35,36,99 — 5/0 |
| 2026-11-23 | M54 dogfood-2 (T-243) | `b15deb6` | 48 025 354 | `3082d5bb8c1a6b4e…` | Поиск внутри *Occur* через правую панель: «Найти» (isearch-forward) в QUICK_OCCUR/forOccur (3→4), inplace-панель внизу по тексту совпадений (подсветка поверх occur, счётчик/‹ ›/скролл/✕); app 810/0, OccurScreenTest 29/0, флоу 101 PASS |
| 2026-11-23 | M54 dogfood-фиксы (T-242) | `a2923e4` | 48 025 354 | `41f92ea1d89c1094…` | Паритет *Occur* с обычным буфером (FAB M-x 3 команды, левая/правая панели, жесты, replace при переключении); фильтр панели фильтрует обе секции; прыжок из occur без narrowing, «Назад» в один шаг; app 810/0, io 253/0, instrumented 57/0, флоу 99/100/37 PASS |
| 2026-11-23 | M54 dogfood (T-237…T-241) | `5836325` | 48 025 354 | `09c5154aa09dd440…` | M-x occur (экран *Occur*: regex-скан буфера включая dirty-правки, narrowing учитывается, прыжок к строке/заголовку, баннер устаревания) + буферы в левой панели (MRU, маркеры `*`/`.`, ✕ kill с диалогом, переключение сохраняет свёртку/скролл/правки, панель в редакторе, «Назад» без выброса); палитры 22/12/3; флоу 99/100; гейт: JVM 377/310/798, instrumented 198/0, Maestro 8/8 |
| 2026-11-23 | M52 доп. (T-236) | `051e0d5` | 48 013 994 | `e564eca17cf07118…` | org-id-get-create (outline 18/редактор 8): UUID только при отсутствии :ID:; ключ ID без учёта регистра (семантика Emacs); включает M52 (id-ссылки) + M53 (M-x редактора); флоу 98 |
| 2026-11-23 | M53 dogfood (T-235) | `564c5ce` | 48 012 290 | `dde78914370000e3…` | M-x в редакторе: FAB над KeyBar (видна при IME), палитра 7 команд (org-todo/schedule/deadline на заголовке под курсором, save-buffer/undo/undo-redo/widen); фикс краша ↑/↓ на конце текста; включает M52 (id-ссылки); флоу 97 |
| 2026-11-22 | M52 dogfood (T-234) | `3fd14b0` | 48 010 574 | `aee1949af5b3a386…` | Резолв `[[id:…]]`-ссылок через индекс Room v4: тап в outline (заголовок/тело) → переход/прокрутка к цели, «не найден» — диалог; без Emacs; флоу 96 |
| 2026-11-22 | M51 dogfood (T-096, весь «хвост») | `a118c09` | 48 010 582 | `85eccf74fb2ee7c3…` | Emacs-export html/txt (M-x org-export, SAF-выдача); сборка содержит весь S-016: org-query/outline-query + capture + refile + export; гейт T-097 |
| 2026-11-22 | M51 dogfood (T-095) | `22641c4` | 48 002 602 | `dddb933793769219…` | Emacs-refile: режим «(Emacs)» в переносе, предпросмотр двух файлов, паритет org-refile (уровни/позиция/tag-align), CAS обоих, rollback; включает T-094 capture |
| 2026-11-22 | M51 dogfood (T-094) | `f393430` | 47 994 886 | `e4a5e82b3444a5c3…` | Emacs-capture: режим «Emacs-шаблон» (capture/render, паритет позиции/уровней с org-capture, CAS, предпросмотр); включает read-only batch T-091/T-092 |
| 2026-11-22 | M51 read-only batch (T-091+T-092) | `1bc853f` | 47 986 142 | `03505f145fcc105a…` | диагностика вызовов движка (perf.emacs.call/error.emacs.*) + outline-query паритет S-016 (метка «(Emacs)», FR-9, сброс); selftest моста 44/44 |
| 2026-11-22 | M50 dogfood (T-232) | `fcdf0f3` | 47 986 070 | `52bc1d46c0e862a7…` | TODO-семантика из #+TODO: файла (done/workflow/цикл), настройка — fallback; per-row isDone, Room v3; включает M48 (FAB) + M49 (STARTUP) |
| 2026-11-21 | M49 dogfood (T-231) | `0eaf117` | 47 985 542 | `3165b01a198ecc3a…` | #+STARTUP: начальная свёртка outline (overview/show2…5levels), reveal фокуса/скролла, фильтр разворачивает; включает M48 (FAB M-x) |
| 2026-11-20 | M48 dogfood (T-230) | `ca1d0a2` | 47 985 542 | `e7989e9fbac81114…` | FAB «M-x» в правом нижнем углу вместо полосы-ручки «⌃»; тап открывает палитру (outline/agenda); modeline и панель «Найти» не перекрыты |
| 2026-11-17 | M47 dogfood (T-229) | `cb94895` | 47 985 570 | `035e797e96f4dfd8…` | палитра M-x сразу на всю высоту (skipPartiallyExpanded), список над клавиатурой (weight вместо 360 dp) |
| 2026-11-17 | M47 dogfood (T-228) | `022d14e` | 47 985 570 | `a0394ad9478722f7…` | быстрое меню левого свайпа — правая панель (RightDrawerHost), «Назад» закрывает первой; взамен bottom-sheet T-227 |
| 2026-11-17 | M47 (S-038 поправка, T-227) | `89522de` | 47 984 738 | `05ac069b507906a0…` | M-x жестами: полоса-ручка + свайп вверх (outline/agenda), палитра agenda (org-capture), левый свайп → меню «Найти», правый → drawer |
| 2026-11-16 | M46 + dogfood T-222…T-224 | `098a9ce` | 47 984 690 | `3216d628…` | полноэкранная agenda, правая панель, время; dark-текст, свайпы обеих панелей, запрос закрывает панель, back-undo |
| 2026-11-16 | M45 (S-038) | `2e5d338` | 47 981 762 | `b488b6cd…` | M-x-палитра, org-schedule/deadline, поиск внизу; на этой сборке — эталонный замер владельца `home.org` |
| 2026-11-15 | M44 (S-037) | `fe03c38` | 47 970 195 | `17a74d1b…` | откат выделения, TODO/DONE-цикл, inplace-поиск |
| 2026-11-15 | M43 (S-036) | `a0a490b` | 47 968 043 | `9f30afb9…` | outline без шеврона, свёртка по Tab |
| 2026-11-15 | M41, ревизия Roboto Mono (S-034) | `265dc6a` | 68 416 261 | `5a651abe…` | замена JetBrains Mono → Roboto Mono |
| 2026-11-15 | M41 (S-034) | `26ff1cb` | 68 416 273 | `20c87b82…` | встроенный JetBrains Mono |
| 2026-11-15 | M40 (S-033) | `ce90178` | 68 415 949 | `441207d7…25e095d5` | outline как редактор + org-таблицы |
| 2026-11-15 | T-176, база M37–M39 | `8645848` | 68 415 949 | `bf1cae1f…341dddde` | общий гейт M37–M39 |

Примечания:
- **M42 не деплоился** (git-история проверялась владельцем на сборке M41-эпохи;
  AC-8 подтверждён 2026-11-16).
- Скачок размера 68,4 → 47,9 МБ между записями M41 и M43 — не эффект M43
  (diff M43 — только kt/xml/yaml/md); записи M41-эпохи фиксировали иной
  состав упаковки, подтверждено Maestro 19/19 (детали — [M43](milestones/M43.md)).
- Более ранние деплои (M0–M36) в реестр не переносились: факты — в
  [едином архиве milestone](milestones/README.md).
- Промежуточные dogfood-сборки M46 (`2014d8d` T-222, `955a800` T-223)
  ставились на эмулятор в быстром режиме; итоговая копия в папке
  тестирования — `098a9ce` (строка 1).
