# T-259: Финальный гейт пакета S-043 (M55…M59) + деплой + отчёт владельцу

- **ID:** T-259
- **Статус:** `done` (2026-11-24: гейт зелёный после T-261; деплой —
  [реестр](../history/deployments.md); AC-5 отчёт владельцу — финальный)
- **Milestone / связь:** пакет S-042/S-043/S-044/S-045 (M55…M59)
- **Исполнитель:** tester (проверки) + deployer (APK); реестр/отчёт — primary
- **Движок:** `не применимо` (гейт/деплой).

## Цель

Финальная проверка пакета перед APK владельцу («как всё закончишь и
протестируешь — выложи apk»). В отличие от точечных гейтов milestone —
ПОЛНЫЕ наборы: за пакет изменены 30+ Maestro-флоу (T-249/T-255),
BackRouting, M-x-реестр, тема/шрифты — точечных прогонов недостаточно.
Перф — фиксировать (docs/11 § «Долг»), НЕ блокировать гейт (решение
владельца: функционал в приоритете).

## AC

- AC-1: полный JVM-гейт зелёный (`./scripts/check.sh` — JVM всех модулей
  + lint + assembleDebug; числа в отчёте).
- AC-2: полный connected-сьют зелёный (`:app:connectedDebugAndroidTest`
  без фильтра класса; число тестов в отчёте).
- AC-3: полный Maestro-сьют зелёный (`.maestro/run.sh --device
  emulator-5554 --keep-emulator`, ВСЕ флоу включая 102/103/104/105;
  PASS/FAIL по каждому, environmental-падения — повтор и пометка
  testing-flaky).
- AC-4: selftest моста зелёный (версия 7 после T-258); check-90 —
  informational (число в отчёт, не блокирует).
- AC-5: деплой после коммитов (чистое дерево → честный GIT_COMMIT);
  shasum совпадает; строка реестра — primary; финальный отчёт владельцу:
  состав пакета, принятые решения primary, долг перф (docs/11), долг
  подтверждения R-DEBT (M55…M59 ожидают dogfood) + запрос «принимаю».

## Проверки

tester:
```bash
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./scripts/check.sh
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  ./gradlew :app:connectedDebugAndroidTest
ANDROID_HOME="$HOME/Library/Android/sdk" ./scripts/emacs-bridge-selftest.sh --serial emulator-5554
JAVA_HOME=/opt/homebrew/opt/openjdk@17 ANDROID_HOME="$HOME/Library/Android/sdk" \
  .maestro/run.sh --device emulator-5554 --keep-emulator
```
deployer (после коммитов primary): стандартная процедура (assembleDebug →
cp в "/Users/asriyanarthur/all/projects/2021-01-01 progs/" → shasum →
отчёт).

## Запреты

- tester/deployer код/docs НЕ правят; release НЕ собирать; демоны/эмулятор
  не гасить (конец рабочего блока — отдельное решение primary).
- Перф-падения check-90/замеров — фиксировать, не чинить (NFR-3 S-043).
- В отчётах: memory_pressure -Q (free %).

## Результат гейта (tester 2026-11-24 + фиксы T-261)

| Набор | Факт | Итог |
|---|---|---|
| check.sh (JVM всех модулей + lint + assembleDebug) | core 1164 + app 961 = **2125/0** | PASS |
| connected полный (после T-261) | **325/0** (OccurVisualTest 10/0 + OccurScreenTest 30/0 перепрогон; остальные классы зелёные в полном батче) | PASS |
| selftest моста | **241/0**, версия 7 | PASS |
| Maestro полный (после T-261) | **39/39** (финальный сьют 32/7 + точечный перепрогон 8/8 — environmental driver-каскад/process-death, R-RERUN) | PASS |
| check-90 | PASS (informational, 409258 Б байт-в-байт) | PASS |

Первый прогон выявил два ТЕСТОВЫХ дефекта (не регресс продукта):
OccurVisualTest (hoist T-254) и 12+ флоу (drawer-состояние/первый свайп
после T-249) — закрыты T-261 (тест-онли). testing-flaky п.20.
`memory_pressure -Q`: free 59%. Эмулятор/демоны тёплые.

## История

| Дата | Что |
|---|---|
| 2026-11-24 | Создано (primary): финальный гейт пакета S-043 |
| 2026-11-24 | Гейт зелёный после T-261: JVM 2125/0, connected 325/0, selftest 241/0, Maestro 39/39, check-90 PASS |
