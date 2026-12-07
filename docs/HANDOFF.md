# HANDOFF — точка возобновления (2026-12-08, после гейта M81 круг 2)

> Для продолжения в **чистом контексте**: прочитать этот файл, затем
> [STATE.md](STATE.md), [BACKLOG.md](BACKLOG.md) и task-файлы T-331/T-332.

## Где мы

- **M79 закрыт 2026-12-07** («ок» владельца по dogfood) — [архив
  M79](history/milestones/M79.md); **M80 открыт** — AC ожидает; дефект
  dogfood (описание не записано) — по слову владельца запросить и чинить.
- **M81: T-325…T-330 реализованы; гейт T-331 круг 2 завершён** (деплой
  `97f69bc`, реестр): ревью [M81-S-060](reviews/M81-S-060-input-layer-review.md)
  — 0 blocker/0 major/5 minor (D-1…D-4 закрыты); check.sh SUCCESS; полный
  connected 498 (1 env-флейк — EditorScreenTest IME-путь, **изолированно
  85/85 ×3**, п.23-пойзон); канонический Maestro **34/9, check-90 PASS**
  (с 28/15); перф в базах; visual сняты.
- **Остаток Maestro 9 = дрейв ДО-M70-флоу** (НЕ регрессии M81): повестка
  поднимает клавиатуру на входе (M70, S-053) — свайпы на 50% высоты уходят
  в IME, back-счётчики старых флоу сломаны конвенцией «IME гасится первым
  Back» (20/37/88/70/96/65b), состояние outline от порядка (38), палитра
  ниже fold (39c), движок-env (109). Назначения в
  [T-331 § История](tasks/T-331-m81-gate.md) — флоу-патчи следующим кругом
  по слову владельца.
- **IME-сага (уроки для любых будущих правок ввода)**:
  - Корень: перевязка KeyHostView после закрытия панели/палитры поднимает
    IME повторно; ранние hide отклоняются (`PHASE_CLIENT_VIEW_SERVED`) или
    отменяются insets-анимацией. Фикс: крючок
    `KeyHostView.onCreateInputConnection` (hide сразу после установления
    новой сессии; гейт `wantsSoftInput`).
  - НЕ заменять работающий IMM-hide на insets-композ-hide (регрессия
    20/88/90/98/102/106 — откаты в `97f69bc`).
  - Класс T-329: навигационный выход из host-экрана —
    `releaseFocusForNavigation` ДО смерти хоста (теперь в палитрах ВСЕХ
    экранов + AppRoot перед пушем редактора).
  - Maestro `hideKeyboard` = системный BACK: при скрытой IME выходит из
    приложения (флоу 100 → лаунчер). Реестр: testing-flaky п.25/26.
- **Ждёт dogfood:** сборка `97f69bc` (реестр) — чек-лист
  [T-331 § Dogfood](tasks/T-331-m81-gate.md) п.1–7 (повестка, read-only
  поверхности, редактор, хорды ЙЦУКЕН, журнал, kill-последнего-буфера).

## Порядок следующих шагов

1. **Dogfood M81** (чек-лист T-331 § Dogfood, 7 пунктов) — по слову
   владельца; одновременно dogfood M80 (дефект — запросить описание).
2. По слову владельца — флоу-патчи остатка 9 (T-331 § История, назначения)
   и закрытие M81; фазы B/C (S-061/S-062) — спеки после dogfood.

## Машинные заметки

- `. scripts/env.sh` перед Gradle (JDK/SDK/adb/эмулятор).
- JVM: `./gradlew :app:testDebugUnitTest :core:keys:test :core:editor:test`.
- Instrumented (R-INSTR), только затронутые классы:
  `./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<FQCN>`.
- **Флейк-реестр:** [testing-flaky.md](testing-flaky.md) — сверяться ДО
  расследования; новые п.25 (Maestro hideKeyboard=BACK) и п.26 (IME-хвост,
  PHASE-классы, уроки каналов гашения).
- **Полный сьют редко гоняется — при его запуске ждать IME-пойзон-флейков
  (п.23):** подозрительный класс перепроверять изолированно, не чинить
  вслепую.
- **Краш владельца без logcat:** просить `diagnostics-crash.log` ФАЙЛОМ.
- Деплой (R-DEPLOY): `:app:assembleDebug` → `cp` в
  `/Users/asriyanarthur/all/projects/2021-01-01 progs/` → sha256 → строка в
  [реестр](history/deployments.md). Сборка после коммита.
- ntfy-пуш и пути — машинная копия `~/.config/opencode/AGENTS.md`.
