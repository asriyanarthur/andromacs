# T-389: Полный гейт и Dogfood M87

- **ID:** T-389
- **Статус:** `done` (гейт пройден, R-REVIEW-IND гейт-пакета PASS 0/0/4,
  dogfood владельца 2026-12-16 — «подтверждаю»; M87 закрыт)
- **Milestone:** M87 (S-066, этап 5)
- **Спека/ADR:** [S-066](../specs/S-066-editor-only-org-buffer.md) §9/§10,
  [ADR-0027](../adr/0027-editor-only-visible-projection.md)
- **Движок (R-ENGINE):** `не применимо` (гейт существующего нативного/Rust/Emacs пути).
- **Зависимости:** от T-386…T-388; закрывает M87 после владельческого «принимаю».

## Цель

Доказать продуктовые AC S-066 на editor-only дереве: единый редактируемый Org-буфер,
folding/sparse/narrowing/structural parity, безопасные IME/selection/bytes, большие
файлы, полный регресс и владельческий dogfood `home.org`.

## Обязательные проверки

- `scripts/check.sh`; полный JVM без обязательных SKIP.
- `scripts/connected-shard.sh` (EXPECTED_TOTAL обновить по raw @Test при добавленных
  тестах) и полный Maestro `.maestro/run.sh` шардингом ×2, включая 00/90 и новые flows.
- `.maestro/check-90.sh`; crash/ANR/binder checks.
- Все 122+ spike/profile guards, editor guards, real Gboard/UK/TalkBack/handwriting;
  обязательные T387/T388 named suites включая composing+MC→fold/narrow/sparse,
  canonical copy/kill и hidden subtree delete/move — без SKIP/NOT-RUN.
- 400 КиБ/≥1 МиБ latency + stage-paired heap/PSS protocol ADR-0027; полный source не в
  semantics/autofill; visual light/dark/narrow/IME и accessibility.
- `git diff`/production review, R-REVIEW-IND пакета; blocker/major закрыты до done.
- Debug build после коммита, cp в папку тестирования, sha256 и строка в deployments.md.

## Acceptance criteria

- **AC-1.** Все команды имеют фактические зелёные XML/log; environmental reruns
  оформлены по testing-flaky, обязательные NOT-RUN/SKIP отсутствуют.
- **AC-2.** S-066 AC-1…AC-6 подтверждены воспроизводимыми тестами/артефактами; нет
  Outline route/UI/keymap/pending-row/✎ и file-backed fallback поверх dirty buffer.
- **AC-3.** Реестр таймингов не ведётся; факты гейта живут только в этом task, деплой —
  только в реестре deployments. STATE/BACKLOG/HANDOFF обновлены.
- **AC-4.** Владелец выполняет Dogfood ниже на `home.org` и подтверждает пункты;
  только после этого M87 закрыт и BACKLOG очищен от done-строк.

## Dogfood-чек-лист (S-066 AC-7)

1. Открыть `home.org` → сразу Editor, чтение/навигация без Outline.
2. Tab/Shift+Tab и targeted reveal → folding работает, bytes/dirty/undo не меняются.
3. Перейти из Agenda/occur/ссылки к скрытой цели → reveal нужного места, единый point.
4. Внести обычную и structural правку → dirty + один undo; отмена восстанавливает текст.
5. Явно сохранить → содержимое/концы строк корректны; до save внешний файл не менялся.
6. Большой файл/прокрутка/IME → нет скрытого ввода, потери selection, краша или ANR.

## Запреты

Не ослаблять тесты/бюджеты ради зелёного гейта, не восстанавливать Outline/B/C, не
выпускать release APK, не закрывать M87 без независимого ревью и владельческого AC-7.

## Точка возобновления

**Гейт пройден 2026-12-16, ждёт dogfood владельца (AC-4).** Полный прогон на
финальном дереве: `check.sh` SUCCESS ×2 (старт + после фикса); полный
connected (2 AVD) **768/768**, страж полноты зелёный (767 → 768: +1
device-тест фикс-круга); одна фаза с падением — известный environmental
**п.54** (Agenda deadline, третье событие → по R-E2E заведена
[T-400](T-400-agenda-picker-ime-restore.md), таргет-рерун **108/108 PASS**).
Полный Maestro шардингом ×2 параллельно: **37/37, 0 FAIL** — включая
**104_project_replace** (production-дефект гейта, см. ниже) и 99 (одноразовый
п.34-класс в промежуточном прогоне, финал зелёный). check-90 все PASS:
байт-в-байт целостность, crash-буфер без TransactionTooLarge/FATAL, lastanr
не упоминает приложение, процесс жив; PSS 113768. Visual light/dark осевшие
(`build/visual-sanity/20261216-124631/`).

**Production-дефект гейта (fix-круг `c28ecceb`):** `104_project_replace`
падал дважды в параллельных прогонах — третья загрузка обхода открывала курсор
на матче (статус 68%), но вьюпорт оставался у верха: whole-file ветка синка
`selectionRequest` разоружала app-сетку caret-follow (T-376) и полагалась на
bring-into-view сфокусированного поля — недетерминированную гонку
focus/layout (в тест-харнессе follow срабатывал через раз). Диагноз — по
uiautomator-срезу падения (`build/T-389-fail-screen.xml`: поле с текстом от
`#+TITLE`, бар «Файл 3/3 · строка 14»). Фикс: сетка взводится НОВЫМ
whole-file запросом и работает в обоих режимах; device-тест
`wholeFileSelectionRequest_scrollsTheViewportToTheTargetLine` (парк token-1 →
скролл token-2, оракул — снапшот живого ScrollAxisRange) стабилен 3/3.

**R-REVIEW-IND гейт-пакета — PASS 0/0/4**
([отчёт](../reviews/T-389-gate-review.md)): фикс корректен и полон, гейт полон
по контракту, environmental легитимны. M-1 закрыт (п.54 повтор + T-400).
Observation-minor (осознанные остатки, вне AC): M-2 — узкие narrow/IME-visual
дня гейта не пересняты (кумулятивно закрыты milestone'ом); M-3 — прямой тест
формы «M-w с регионом за экраном» (единственное расширение видимого поведения
фикса); M-4 — инструментированный гвард сценария «бар-тап → jump» для
механики RED-среза.

**Dogfood AC-4 — подтверждён владельцем 2026-12-16 («подтверждаю»): все
6 пунктов `home.org` приняты.** T-389 и M87 закрыты; APK —
[реестр](../history/deployments.md) (верхняя строка); архив —
[M87](../history/milestones/M87.md).

## История изменений

| Дата | Что изменилось |
|---|---|
| 2026-12-12 | Создан контракт после GO T-385; primary Kimi K3.1 Pro |
| 2026-12-16 | Старт по команде владельца «продолжи разработки» (после push main и dogfood T-398). Гейт: check.sh SUCCESS ×2; connected 765→768 со стражем полноты (две недоработки EXPECTED_TOTAL пойманы честно — урок в lessons); Maestro ×2 поймал production-дефект 104 (whole-file selection scroll) |
| 2026-12-16 | **Fix-круг `c28ecceb`:** whole-file сетка caret-follow (RED×2 параллельно → GREEN; device-тест 3/3). Полный повтор: connected 768/768 (п.54 environmental → таргет 108/108, третье событие → T-400 по R-E2E), Maestro **37/37**, check-90 все PASS, visual |
| 2026-12-16 | **R-REVIEW-IND гейт-пакета — PASS 0/0/4** ([отчёт](../reviews/T-389-gate-review.md)); M-1 закрыт (п.54 + T-400). Финальный APK задеплоен ([реестр](../history/deployments.md)). **Ждёт dogfood владельца (AC-4)** |
| 2026-12-16 | **Dogfood AC-4 подтверждён владельцем («подтверждаю»), все 6 пунктов — T-389 закрыта, M87 закрыт**; архив — [M87](../history/milestones/M87.md) |
