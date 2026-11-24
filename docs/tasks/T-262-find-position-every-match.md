# T-262: Поиск — КАЖДЫЙ матч на 10% от верха (не только первый) (M60)

- **ID:** T-262
- **Статус:** `todo`
- **Milestone / связь:** M60 dogfood / S-043 FR-5 ред. (пункт 5, dogfood
  владельца 2026-11-24)
- **Исполнитель:** executor (S: ≤3 файла + тесты, жёсткий контракт)
- **Движок:** `не применимо` (UI-скролл).

## Цель

Dogfood владельца: «10% верха работает только при первом вхождении,
остальные матчи по кнопкам непонятно где». Каждый переход ‹ › (и смена
матча любым путём) ВСЕГДА ставит строку матча на ~10% высоты viewport
сверху.

## Root-cause (разведка primary)

`OutlineScreen.kt:1420-1428` и `OccurScreen.kt:~245-251`:
`listState.scrollToItem(rowIndex, -viewport*0.1)` — Compose
`scrollToItem` применяет offset только когда строка НЕ видна; уже
видимая строка остаётся на месте (минимальное движение). Первый матч
обычно вне экрана → позиционируется; соседние следующие — уже видны →
не двигаются. Editor (`EditorScreen.kt:~1189-1211`) использует
абсолютный `scrollState.scrollTo(targetPx)` — там позиционирование
каждого матча работает (проверить, не трогать если ок).

## Файлы

- `app/.../feature/outline/OutlineScreen.kt`,
  `app/.../feature/occur/OccurScreen.kt` — принудительное
  позиционирование: если целевая строка видна в
  `listState.layoutInfo.visibleItemsInfo` → `scrollBy { item.offset -
  targetGap }` (targetGap = viewport*0.1); иначе `scrollToItem(index,
  -targetGap)`. Вынести общий helper (напр. в ui/ или feature-пакет)
  чтобы не дублировать; LaunchedEffect(currentIndex, matches) сохраняется.
- JVM/Robolectric-тест helper если чисто вынесен; instrumented
  OutlineScreenTest/OccurScreenTest — тест «второй/третий матч тоже на
  10%» (bounds строки ≈ viewport*0.1 после next).
- Запрещено: editor-find (абсолютный скролл уже работает — проверить и
  зафиксировать), семантику поиска/BackRouting, main-код других экранов.

## AC

- AC-1: в outline и occur КАЖДЫЙ матч (первый, следующий, предыдущий,
  wrap) позиционируется на ~10% от верха (instrumented bounds-тест).
- AC-2: editor-find проверен — каждый матч на 10% (если уже так —
  зафиксировать в отчёте, не менять).
- AC-3: затронутые тесты зелёные; Maestro --only 00,38,101 PASS;
  visual sanity (скриншот 2-3 матча на одной высоте).

## Проверки

```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:testDebugUnitTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineScreenTest,com.example.andromacs.feature.occur.OccurScreenTest
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --only 00,38,101 --keep-emulator
```

Эмулятор тёплый, не гасить. Параллельно T-263 (AgendaScreen — файлы не
пересекаются); install/pm clear конфликт — environmental, повтор.

## Запреты

- Не коммитить; STATE/BACKLOG/CHANGELOG — primary; демоны не гасить.
- В отчёте: memory_pressure -Q (free %).

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): dogfood владельца, root-cause scrollToItem |
