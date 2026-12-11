# T-382: P-011 — real-render гейт мгновенного point, ревью и dogfood

> **ОТМЕНЕНО 2026-12-11.** Владелец выбрал полный отказ от Outline в
> [P-012](../proposals/P-012-unified-file-buffer.md). Ниже — исходный контракт
> только для истории; гейт не выполнять.

- **ID:** T-382
- **Статус:** `cancelled`
- **Milestone:** отменено вместе с P-011; реализация и гейт не начинались
- **Связь со спецификацией:** [P-011](../proposals/P-011-outline-immediate-point.md)
  (`cancelled`), [P-012](../proposals/P-012-unified-file-buffer.md) (editor-only),
  [T-381](T-381-outline-immediate-point.md) (`cancelled`).
- **Обоснование выбора движка:** не применимо — гейт отменён до реализации.

## Контекст

T-381 убирает ожидание `doubleTapTimeoutMillis` из обычного tap→point и даёт
Robolectric red→green-доказательство. До закрытия нужно проверить тот же контракт
на реальном Android renderer/ViewConfiguration, независимо посмотреть gesture-diff
и получить подтверждение владельца на `home.org`.

Открытие outline (~636 мс в исходном журнале) и пауза `agenda.row.open` не входят
в гейт. Здесь проверяется только тап по уже открытой строке outline.

## Цель

Подтвердить на кандидате T-381:

- point обновляется до double-tap timeout на реальном рендере;
- double/long/drag/pending и tap→RET не регрессируют;
- независимое ревью не находит открытых blocker/major;
- финальный чистый HEAD задеплоен и принят владельцем.

## Описание работы (контракт)

### 1. Real-render страж без wall-clock sleeps

Создать отдельный instrumented-класс `OutlineTapLatencyTest`, не разбавляя
канонический IME-ориентированный `OutlineScreenTest` (T-343):

- Минимальная проводка `AndromacsTheme + OutlineScreen` с Rust-парсером, как в
  `OutlineScreenTest`; документ минимум с двумя строками и известным raw-text.
- Дождаться начального render до отключения autoAdvance. Затем
  `mainClock.autoAdvance=false`, реальный `performTouchInput` по второй строке,
  один `advanceTimeByFrame`.
- До достижения `LocalViewConfiguration.doubleTapTimeoutMillis` проверить:
  вторая строка `Selected`, первая не selected; меню отсутствует; в тексте второй
  строки есть ожидаемый односимвольный point background-span.
- Не использовать `Thread.sleep`, `SystemClock`, `waitUntil(5_000)` или advance
  на 300+ мс перед главным assert. Эти приёмы воспроизводят старую паузу и
  делают тест бесполезным.
- Добавить компактный real-render smoke: double-tap открывает меню той же строки;
  long-press вызывает прежний narrowing callback без дополнительного tap→point
  (последующий clamp от пересборки buffer остаётся по S-061 §8); drag не меняет
  selected/point-span. Полный набор краев остаётся в Robolectric T-381.
- После теста восстановить `autoAdvance=true` и закрыть IME по существующему
  паттерну. Не оставлять `Log.i`, `AppLog` и screenshot-дампы на каждый тап.

Новый класс сначала запустить против старого gesture-кода только если это можно
сделать без смешивания с незакоммиченными исправлениями T-381 (например, отдельным
локальным revert/stash по канону red→green). Не ломать чистый HEAD ради повторного
красного прогона: базовое red→green-доказательство уже обязательно в T-381.

### 2. Независимое ревью пакета (R-REVIEW-IND)

После механической пре-проверки R-PRE-REV запустить reviewer со свежим контекстом.
Вход ревьюера — только:

1. P-011 + итоговая S-061;
2. контракты T-381/T-382;
3. `git diff` диапазона пакета (без истории объяснений автора).

Отчёт: `docs/reviews/P-011-outline-immediate-point-review.md`. Обязательный фокус:

- первый tap-up действительно не ждёт таймер;
- timestamps не смешиваются со stale semantics/accessibility событиями;
- серия single/double/triple и отмена через scroll/long-press;
- pending не выполняет команду дважды;
- long-press/drag не добавляют tap→point; drag не снимает mark, а после
  narrowing сохраняется существующий buffer clamp/mark reset;
- lambda captures/рекомпозиция не читают stale `onPendingTap`, `entry`, `tapPos`;
- тест доказывает время до timeout и не проходит старый код случайно.

Blocker/major исправить до закрытия, добавить тест-репродьюсер и точечно повторить
затронутые проверки. Minor либо исправить в scope, либо явно отложить с причиной;
blocker/major откладывать нельзя.

### 3. Финальный точечный гейт

Прогнать на финальном HEAD:

- новый `OutlineTapLatencyTest` + существующий `OutlineScreenTest`;
- профильный `OutlineScreenRobolectricTest` и `check.sh`;
- неизменённые Maestro-флоу `00,35,39,39a,98,fold_persist,30c,50,108` как
  пользовательские пути tap→RET, pending, folding, keyboard и truncate-lines;
- если review-fix менял общий modifier/внешний вид — повторить visual sanity
  light/dark; test/docs-only правки не требуют повторного visual прогона.

Полный connected/полный Maestro, check-90 и перф открытия файла не запускать без
команды владельца «регресс»: продуктовый diff ограничен одной строкой ввода и
пакет находится вне milestone. Это не отменяет обязательные затронутые проверки.

### 4. Финальный деплой и подтверждение

После зелёного HEAD и ревью собрать debug-APK на чистом дереве, скопировать по
R-DEPLOY, сверить sha256 и добавить запись в deployments.md. Владельцу выдать
Dogfood-чек-лист ниже. После «принимаю» закрыть T-381/T-382 и P-011, обновить
живые docs; до этого R-DEBT для пакета = 1, следующий зависимый пакет не стартовать.

## Acceptance criteria

- **AC-1 (real render).** `OutlineTapLatencyTest` доказывает правильный selected +
  символьный point-span после tap-up и одного кадра, до системного double-tap
  timeout. Нет sleeps/300-ms advance перед assert.
- **AC-2 (gesture smoke).** На Android renderer double/long/drag сохраняют
  контракт P-011; профильные Robolectric/connected/Maestro и check.sh зелёные.
- **AC-3 (review).** Отчёт независимого ревью создан; открытых blocker/major нет;
  каждая исправленная находка имеет тест-репродьюсер и точечный rerun.
- **AC-4 (чистый кандидат).** Нет постоянного debug-логирования/новых зависимостей;
  изменения остаются в scope P-011. Деплой сделан с чистого HEAD, sha256 и размер
  записаны в реестр.
- **AC-5 (dogfood).** Владелец подтвердил пункты ниже; P-011/T-381/T-382 закрыты,
  STATE/BACKLOG/HANDOFF/CHANGELOG обновлены. R-DEBT снова 0.

## Definition of done

- AC-1…AC-5 выполнены; ревью и результаты проверок связаны с этим task-файлом.
- Обновлены: STATE.md, BACKLOG.md, P-011, T-381/T-382, CHANGELOG.md, HANDOFF.md;
  исторические обзоры T-352/T-378 не переписываются.
- Финальный debug-деплой выполнен по R-DEPLOY; release не собирается.
- В истории обеих задач указаны круги и модель; при N>1 — причина каждого круга.
  Дополнительно в итоге пакета: находки review по severity (R-MODEL).

## Dogfood-чек-лист

1. `home.org`: сделать серию одиночных тапов по разным строкам и местам текста →
   подсветка point появляется сразу за пальцем, прежней задержки нет. (AC-1/5)
2. Тапнуть другую строку и сразу нажать аппаратный `RET` → меню открывается для
   только что тапнутой строки, а не предыдущего point. (AC-2/5)
3. Двойной тап → меню; два медленных тапа → только point; долгий тап → narrowing.
   (AC-2/5)
4. Прокрутить список и длинную строку при truncate-lines → point не прыгает;
   `C-SPC` + скролл регион сохраняет, последующий тап снимает его сразу. (AC-2/5)
5. Выполнить pending `org-id-get-create` на тестовой строке → команда по-прежнему
   ждёт тап и выполняется один раз; случайного point/меню нет. (AC-2/5)
6. Проверить тёмную тему, свёрнутую строку с «…» и folding через Tab/меню →
   point виден в правильном месте, прежние действия работают. (AC-2/4/5)

## Необходимые тесты и команды

```bash
. scripts/env.sh
./gradlew :app:testDebugUnitTest \
  --tests 'com.example.andromacs.feature.outline.OutlineScreenRobolectricTest'
./gradlew :app:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.example.andromacs.feature.outline.OutlineTapLatencyTest,com.example.andromacs.feature.outline.OutlineScreenTest
./scripts/check.sh
.maestro/run.sh --only 00,35,39,39a,98,fold_persist,30c,50,108
```

- Эмулятор — `scripts/avd.sh start`, ровно один для одиночных прогонов или
  `ANDROID_SERIAL`; не запускать visual sanity во время connected-батча.
- Если review-fix затронул только один класс/флоу, применять R-RERUN: сначала
  точечный класс/флоу + `00`, затем один финальный перечисленный набор.
- Не пополнять `docs/testing-timings.md`; результаты product latency-стража —
  пас/фейл и краткое доказательство в этом task-файле, не реестр времён моделей.

## Риски

- **Robolectric и Android различаются по ViewConfiguration/кадрам.** Митигация:
  отдельный real-render класс и чтение системного timeout, без hardcode 300.
- **Тест зелёный из-за автоматического продвижения часов.** Митигация:
  autoAdvance=false и один кадр; независимый reviewer проверяет сам тест.
- **Review-fix расширяет diff на общий gesture слой.** Митигация: остановиться и
  уточнить контракт; не распространять изменения на другие экраны автоматически.
- **Dogfood воспринимается иначе эмуляторной проверки.** Митигация: финальный
  APK владельцу обязателен, закрытие только после явного подтверждения.

## Зависимости

- От: T-381 (зелёный кандидат, первый деплой, S-061 NFR-3/TC-7).
- На: закрытие P-011; следующий зависимый пакет только после подтверждения.

## Оценка сложности

S–M — один новый instrumented-класс, независимое ревью, точечный гейт и деплой;
возможный второй круг зависит от находок gesture-ревью.

## Затронутые файлы

Планируются:

- `app/src/androidTest/java/com/example/andromacs/feature/outline/OutlineTapLatencyTest.kt` (новый)
- `docs/reviews/P-011-outline-immediate-point-review.md` (отчёт reviewer)
- `docs/proposals/P-011-outline-immediate-point.md`
- `docs/tasks/T-381-outline-immediate-point.md`
- `docs/tasks/T-382-outline-point-latency-gate.md`
- стандартные живые docs/CHANGELOG/deployments для гейта и закрытия.

Только для исправления подтверждённых review-дефектов в рамках P-011:

- `app/src/main/java/com/example/andromacs/feature/outline/OutlineScreen.kt`
- `app/src/testDebug/java/com/example/andromacs/feature/outline/OutlineScreenRobolectricTest.kt`

Новые общие modifiers, другие экраны, `.maestro/*`, ресурсы, фикстуры, Rust/Emacs
и спеки, кроме уже принятой S-061, не менять без новой задачи.

## Запреты

- Не закрывать пакет только по Robolectric или только по субъективному dogfood.
- Не передавать reviewer авторскую историю вместо спеки/контракта/diff.
- Не оставлять blocker/major на «потом»; не маскировать красный тест паузами.
- Не добавлять продуктовую телеметрию каждого тапа и не хранить screenshots/logcat
  в репозитории.
- Не запускать release и полный регресс без команды владельца.

## Точка возобновления

- **2026-12-11 — отменено:** T-381 не реализовывался, поэтому real-render гейт
  потерял объект проверки. Instrumented-файл, ревью, сборка и деплой не создавались.
  Не возобновлять без нового явного решения владельца о сохранении Outline.

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-11 | Создан гейт P-011 по команде владельца «распиши задачи»; реализация и проверки не начаты |
| 2026-12-11 | Отменён владельцем вместе с P-011/T-381 из-за полного отказа от Outline в P-012 |
