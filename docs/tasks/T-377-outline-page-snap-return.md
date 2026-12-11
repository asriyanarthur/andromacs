# T-377: Outline C-v «прыгает и обратно возвращается» — stale-layout доводка страницы

- **ID:** T-377
- **Статус:** `done` — 2026-12-11: фикс подтверждён владельцем («теперь
  C-v/M-v работает хорошо»); создано по dogfood-логу владельца
  (сборка `23d5120`, журнал 08:36:25–08:36:43: серия `ui.outline.key
  command=scroll-up-command source=ime`, включая burst «дважды подряд»)
- **Milestone:** вне milestone (дефект dogfood T-376-сессии; механизм outline
  предсуществующий, S-058 FR-3 / T-311 / T-352, T-376 не менял)
- **Связь со спецификацией:** [S-058](../specs/S-058-emacs-keys-all-modes.md)
  FR-3 (C-v/M-v — страница списка, point прижимается к видимой строке)
- **Обоснование выбора движка:** `не применимо` — UI-скролл списка (R-ENGINE).

## Контекст

Симптом владельца: одиночный C-v в outline иногда «прыгает и обратно
возвращается»; продвинуться дальше помогает только два нажатия подряд.
В логе текущей сессии редактор открыт 7 с без клавиш; все C-v —
`ui.outline.key source=ime` (outline, суженное поддерево после focus line 13).

Root-cause (анализ кода + тайминги лога): `LazyListState.animateScrollPage`
после `animateScrollBy` вызывает `snapPageEdge`, который читает
`listState.layoutInfo` СРАЗУ. Под нагрузкой (IME/рекомпозиции на устройстве)
проекция отстаёт на кадр: `first.offset` — строка ПРЕДЫДУЩЕЙ страницы,
`cut = viewportStartOffset - first.offset` ≈ высоте страницы → «доводка»
`animateScrollBy(-cut)` откатывает окно на страницу назад («прыгает и
обратно возвращается»). Второе нажатие подряд отменяет snap-back-анимацию
(mutes scroll) → окно остаётся впереди («только дважды подряд помогает»).
`pageCursor` затем читает ту же отстающую проекцию для клампа point.

## Описание работы

1. `PageScroll.kt` (`LazyListState.snapPageEdge` / `animateScrollPage`):
   ждать свежий кадр (`withFrameNanos`) перед чтением `layoutInfo`; guard
   `cut < first.size` (легитимный срез всегда меньше высоты первой видимой
   строки; stale-проекция даёт cut ≥ страницы → доводку пропускаем).
   `animateScrollPage` гарантирует свежую проекцию на выходе (кадр после
   доводки) — `pageCursor` клампит point по актуальным видимым строкам.
2. Регресс-тест (Robolectric outline): серия одиночных C-v с settle —
   `firstVisibleItemIndex` строго растёт на каждом нажатии (без откатов);
   burst из 4 нажатий без settle → net-продвижение > 0, без возврата ниже
   старта. Существующий `ctrlV_scrollsAPage_…` без ослаблений.

## Acceptance criteria

- AC-1: одиночный C-v после settle продвигает окно строго вперёд (тест);
  доводка не может откатить окно больше чем на срезанную строку (guard).
- AC-2: burst нажатий не откатывает окно ниже позиции до серии (тест).
- AC-3: существующие page-тесты outline/повестки/occur зелёные без ослаблений.

## Definition of done

- Тесты зелёные; `check.sh` SUCCESS; затронутые Maestro-флоу точечно.
- Обновлены: STATE/BACKLOG/этот файл/CHANGELOG; деплой с dogfood-пунктом
  «одиночный C-v в outline листает без возврата» (R-DEPLOY).
- Круги/модель — в истории (R-MODEL).

## Затронутые файлы

- `app/src/main/java/com/example/andromacs/ui/keys/PageScroll.kt`
- `app/src/testDebug/.../OutlineScreenRobolectricTest.kt` (тест)
- docs (этот файл, STATE, BACKLOG, CHANGELOG).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создано по dogfood-логу владельца (C-v outline jump-return); root-cause: stale-layoutInfo в snapPageEdge |
| 2026-12-11 | Круг 1 (primary qwen4-max): фикс withFrameNanos + guard cut < first.size; регресс-тест Robolectric (одиночные строго вперёд + burst); outline 89/89 |