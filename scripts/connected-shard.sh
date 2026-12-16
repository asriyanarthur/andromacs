#!/usr/bin/env bash
# =============================================================================
# scripts/connected-shard.sh — полный connected-сьют на ДВУХ эмуляторах (T-341).
#
# Шардинг AndroidJUnitRunner (numShards=2, shardIndex=0/1): каждый эмулятор
# прогоняет свою половину классов; сумма шардов = полный сьют. Сборка и
# установка — один раз, инструментация — параллельно через `am instrument`
# (без двух конкурирующих Gradle-билдов).
#
# Запуск:
#   scripts/connected-shard.sh                 # холодный старт обоих AVD
#   scripts/connected-shard.sh --warm          # переиспользовать запущенные
#   scripts/connected-shard.sh --no-build      # не пересобирать APK
#   AVD2=andromacs_test2 scripts/connected-shard.sh
#
# RAM (16 ГБ): второй AVD — 1536M. Скрипт печатает memory_pressure до/во время/
# после; free <15% — предупреждение (политика AGENTS.md: остановить и доложить).
# Официальные замеры — в тихом контуре (docs/testing-timings.md, условие «фон»).
# =============================================================================
set -uo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$DIR/.." && pwd)"
# shellcheck source=env.sh
. "$DIR/env.sh"

AVD1="${AVD:-andromacs_test}"
AVD2="${AVD2:-andromacs_test2}"
BUILD=1
WARM=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --no-build) BUILD=0; shift ;;
    --warm) WARM=1; shift ;;
    *) echo "Неизвестный аргумент: $1"; exit 2 ;;
  esac
done

OUT_DIR="$REPO_ROOT/build/connected-shard/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT_DIR"
log()  { printf '\033[1;34m[shard]\033[0m %s\n' "$*"; }
ok()   { printf '\033[1;32m[shard]\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31m[shard]\033[0m %s\n' "$*"; }

ram_report() {
  local pct
  pct="$(memory_pressure -Q 2>/dev/null | awk '/free percentage/{print $NF}' | tr -d '%')"
  log "RAM free: ${pct:-?}% ($1)"
  if [[ -n "${pct:-}" && "$pct" -lt 15 ]]; then
    fail "RAM free ${pct}% < 15% — по политике AGENTS.md прогоны останавливаются вне очереди; доложите владельцу"
    return 1
  fi
  return 0
}

# --- Сборка -------------------------------------------------------------------
APP_APK="$REPO_ROOT/app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk"
if [[ "$BUILD" == "1" ]]; then
  log "Сборка app + androidTest APK…"
  (cd "$REPO_ROOT" && ./gradlew --console=plain :app:assembleDebug :app:assembleDebugAndroidTest) \
    > "$OUT_DIR/build.log" 2>&1 || { fail "Сборка упала: $OUT_DIR/build.log"; tail -15 "$OUT_DIR/build.log"; exit 1; }
fi
TEST_APK="$(ls "$REPO_ROOT"/app/build/outputs/apk/androidTest/debug/*.apk 2>/dev/null | head -n1)"
[[ -f "$APP_APK" && -n "$TEST_APK" && -f "$TEST_APK" ]] || { fail "Нет APK (app: $APP_APK, test: $TEST_APK)"; exit 2; }

# --- Устройства ---------------------------------------------------------------
# m-4 (ревью P-007): RAM <15% ДО старта — стоп (контракт T-341 AC-1).
ram_report "до старта" || exit 1
start_avd() {
  local avd="$1"
  if [[ "$WARM" == "0" ]]; then
    AVD="$avd" "$DIR/avd.sh" stop >/dev/null 2>&1
  fi
  AVD="$avd" "$DIR/avd.sh" start 2>>"$OUT_DIR/avd.log"
}
D1="$(start_avd "$AVD1")" || { fail "AVD $AVD1 не поднялся: $OUT_DIR/avd.log"; exit 1; }
D2="$(start_avd "$AVD2")" || { fail "AVD $AVD2 не поднялся: $OUT_DIR/avd.log"; exit 1; }
[[ "$D1" != "$D2" ]] || { fail "Оба AVD дали одно устройство ($D1) — шардинг невозможен"; exit 1; }
log "Устройства: $D1 ($AVD1), $D2 ($AVD2)"

# Real Unexpected Keyboard tests are mandatory on BOTH shards. Use only the
# pinned official 2.2.1 release (the same digest recorded by T-385); on a fresh
# AVD an absent package otherwise turns into five misleading mid-suite failures.
ensure_unexpected_keyboard() {
  local d="$1" id="juloo.keyboard2/.Keyboard2"
  local apk="${UNEXPECTED_KEYBOARD_APK:-$REPO_ROOT/build/test-provisioning/unexpected-keyboard-2.2.1.apk}"
  local expected="14296902591e5e3c8f9040b3fc8a309d0071cd0fa4085c159f1187a48722881d"
  local actual="" installedPath attempt
  installedPath="$(adb -s "$d" shell pm path juloo.keyboard2 2>/dev/null | tr -d '\r' | head -n1 | sed 's/^package://')"
  if [[ -n "$installedPath" ]]; then
    # Existing packages are verified too, not trusted by package name alone.
    adb -s "$d" pull "$installedPath" "$OUT_DIR/ime-$d.apk" > "$OUT_DIR/ime-install-$d.log" 2>&1 \
      || { fail "Не удалось прочитать Unexpected Keyboard APK с $d"; exit 1; }
    actual="$(shasum -a 256 "$OUT_DIR/ime-$d.apk" | awk '{print $1}')"
  fi
  if [[ "$actual" != "$expected" ]]; then
    [[ -f "$apk" ]] || { fail "На $d Unexpected Keyboard отсутствует/не pinned; нужен официальный APK 2.2.1 в $apk или UNEXPECTED_KEYBOARD_APK"; exit 1; }
    actual="$(shasum -a 256 "$apk" | awk '{print $1}')"
    [[ "$actual" == "$expected" ]] || { fail "Unexpected Keyboard APK: sha256 $actual ≠ $expected"; exit 1; }
    adb -s "$d" install -r -d "$apk" >> "$OUT_DIR/ime-install-$d.log" 2>&1 \
      || { fail "Установка Unexpected Keyboard на $d упала"; exit 1; }
    for attempt in $(seq 1 30); do
      adb -s "$d" shell pm path juloo.keyboard2 2>/dev/null | grep -q '^package:' && break
      sleep 2
    done
  fi
  adb -s "$d" shell pm path juloo.keyboard2 2>/dev/null | grep -q '^package:' \
    || { fail "Unexpected Keyboard на $d не завершил package commit за 60 с"; exit 1; }
  adb -s "$d" shell ime enable "$id" >> "$OUT_DIR/ime-install-$d.log" 2>&1 \
    || { fail "Не удалось включить Unexpected Keyboard на $d"; exit 1; }
  adb -s "$d" shell ime list -s | tr -d '\r' | grep -Fxq "$id" \
    || { fail "Unexpected Keyboard не опубликован IME-manager на $d"; exit 1; }
}
for d in "$D1" "$D2"; do ensure_unexpected_keyboard "$d"; done
ok "Real-IME prerequisites готовы на обоих устройствах"

# --- Установка ----------------------------------------------------------------
for d in "$D1" "$D2"; do
  adb -s "$d" install -r -d "$APP_APK" > "$OUT_DIR/install-$d.log" 2>&1 \
    || { fail "Установка app на $d упала"; exit 1; }
  adb -s "$d" install -r -d "$TEST_APK" >> "$OUT_DIR/install-$d.log" 2>&1 \
    || { fail "Установка test на $d упала"; exit 1; }
  # T-387 AC-6: paired memory tests read the same fixture on whichever shard
  # receives them; a cold second AVD must not depend on a manual push to 5554.
  adb -s "$d" push "$REPO_ROOT/test-fixtures/org/large-400k.org" \
    /data/local/tmp/andromacs-t385-large-400k.org >> "$OUT_DIR/install-$d.log" 2>&1 \
    || { fail "Установка memory fixture на $d упала"; exit 1; }
done
ok "APK и memory fixture установлены на оба устройства"

# T-369 (testing-flaky п.38): визуальные классы (OccurVisualTest, MxVisualTest)
# публикуют снимки в Pictures/ через MediaStore — на живущем AVD копии
# накапливаются («t239-light-dialog (N).png»), и при 32 одноимённых файлах
# MediaStore отказывает «Failed to build unique file». Приложение не может
# удалить файлы прошлой установки (владелец сброшен при uninstall) — чистим
# через shell: на устройстве остаётся комплект последнего прогона.
for d in "$D1" "$D2"; do
  adb -s "$d" shell "content delete --uri content://media/external/images/media --where \"_display_name LIKE 't239-%' OR _display_name LIKE 't240-%' OR _display_name LIKE 't242-%' OR _display_name LIKE 't243-%'\"" \
    > "$OUT_DIR/cleanup-$d.log" 2>&1 || log "Чистка снимков визуальных тестов на $d не удалась (продолжаем)"
done

# --- Инструментация (параллельно) ----------------------------------------------
TEST_PKG="com.example.andromacs.test"
RUNNER="androidx.test.runner.AndroidJUnitRunner"
# Real IME/a11y must not share its instrumentation process with the rest of the
# suite: UiAutomation can leave a SnapshotStateObserver read on the test thread,
# which otherwise crashes a later Activity on main (T-387, testing-flaky п.48).
# These are the same tests with the same numShards/shardIndex, in a second
# process — no skipped or duplicated methods.
REAL_IME_CLASSES="com.example.andromacs.feature.editor.EditorStateProjectionImeTest,com.example.andromacs.feature.editor.spike.RealImeProjectionSpikeTest,com.example.andromacs.feature.editor.spike.StateRealImeProjectionSpikeTest"
run_shard() {
  local d="$1" idx="$2"
  adb -s "$d" shell am instrument -w -e numShards 2 -e shardIndex "$idx" \
    -e notClass "$REAL_IME_CLASSES" \
    "$TEST_PKG/$RUNNER" > "$OUT_DIR/shard$idx.log" 2>&1
  echo $? > "$OUT_DIR/shard$idx.rc"
  log "Шард $idx: основной процесс завершён, старт отдельного real-IME процесса"
  adb -s "$d" shell am instrument -w -e numShards 2 -e shardIndex "$idx" \
    -e class "$REAL_IME_CLASSES" \
    "$TEST_PKG/$RUNNER" > "$OUT_DIR/shard$idx-ime.log" 2>&1
  echo $? > "$OUT_DIR/shard$idx-ime.rc"
}
log "Старт шардов (numShards=2; main + отдельный real-IME процесс)…"
run_shard "$D1" 0 &
P1=$!
run_shard "$D2" 1 &
P2=$!
ram_report "инструментация идёт"
wait "$P1" "$P2"
ram_report "после"

# --- Разбор результатов --------------------------------------------------------
# Формат `am instrument -w` (без -r): по классу строка «Class:....», в конце
# «OK (N tests)» либо «FAILURES!!! Tests run: N, Failures: M».
TOTAL=0
FAILED=0
for idx in 0 1; do
  for phase in main ime; do
    if [[ "$phase" == "main" ]]; then L="$OUT_DIR/shard$idx.log"; else L="$OUT_DIR/shard$idx-ime.log"; fi
    if grep -q 'FAILURES!!!' "$L"; then
      N="$(grep -o 'Tests run: [0-9]*' "$L" | tail -n1 | grep -o '[0-9]*')"
      F="$(grep -o 'Failures: [0-9]*' "$L" | tail -n1 | grep -o '[0-9]*')"
      TOTAL=$((TOTAL + ${N:-0}))
      fail "Шард $idx/$phase: ${N:-?} тестов, падений: ${F:-?} (лог: $L)"
      grep -A3 'Error in' "$L" | head -12
      FAILED=$((FAILED + 1))
    elif grep -qE '^OK \([0-9]+ tests?\)' "$L"; then
      N="$(grep -oE '^OK \([0-9]+ tests?\)' "$L" | grep -o '[0-9]*')"
      TOTAL=$((TOTAL + N))
      ok "Шард $idx/$phase: $N тестов, зелёный ($(grep '^Time:' "$L" | tail -n1))"
    else
      fail "Шард $idx/$phase: нет итоговой строки — инструментация не завершилась (лог: $L)"
      tail -5 "$L"
      FAILED=$((FAILED + 1))
    fi
  done
done
log "Итог: $TOTAL тестов суммарно, фаз с падениями: $FAILED, артефакты: $OUT_DIR"
# m-3 (ревью P-007): точное ожидание вместо эвристики >400 (ловит и потери,
# и дубли). EXPECTED_TOTAL обновляется при изменении сьюта. 425 после T-349
# (SettingsScreenTest 12→10: настройки выключения движка удалены, S-063)
# (2026-12-09): 79 outline-тестов переехали на JVM (Robolectric), connected
# остался с двумя IME-смежными (было 506). T-352/T-353 выросли точечными
# прогонами, EXPECTED_TOTAL не обновлялся (425 устарел). T-354 (2026-12-09):
# сверка по @Test-аннотациям androidTest = 456 (245+211 шардов, 0 skip);
# +3 стража повестки (emptyRegion/burstReverseCopy/burstRet, ревью M83).
# T-355/T-356 (2026-12-10, M84): +9 AgendaScreenTest (s/d/C-u RET/M-x
# org-agenda-*) +2 AgendaCursorFocusTest (журнал-паритет) = 467.
# Ревью M84 (m-2/m-5): +2 AgendaScreenTest (empty/no-op журнал, RET-pending
# журнал) +1 AgendaCursorFocusTest (open паритет) = 470.
# T-365 (2026-12-10, M85): +10 instrumented mc (EditorMultiCursorTest 8 +
# EditorMultiCursorWindowedTest 2) = 480; фикс-круг ревью M85: +2
# (EditorMultiCursorTest: ctrl-коммит с регионом M-4, префикс коммитом M-5)
# +1 перф-проба EditorMultiCursorPerfTest (100 курсоров/400k, гейт T-365)
# = 486. Сверка по @Test: 486 raw = 486 прогон (покласово совпадает;
# RustParserInstrumentedTest — assumeTrue-skip без точки, но входит в
# OK-счёт). Прежняя «дельта 473/470» — артефакт сверки raw на коммите
# позже гейт-прогона M84, не потери шардов.
# T-367 (2026-12-10, M86 occur-edit): +17 = 504; дефекты dogfood M85
# T-370/T-371/T-372: +15 = 519 (HEAD после закрытия M85).
# T-373 (2026-12-10): +7 EditorNarrowedYankTest (репродьюсер + граничные
# кейсы EGV) +1 EditorScreenStateTest (partialEndOffset-ключ remember) = 527.
# T-368 (2026-12-11, M86 occur-edit apply): +6 OccurScreenTest (apply в файл/
# буфер, отказ по ревизии, отказ без источника, выход без dirty, M-x-квартет,
# M-x goto; seam-тест переписан) = 533. Сверка по raw @Test.
# T-369 (2026-12-11, гейт M86): +1 перф-проба OccurScreenTest
# (perfProbe_thousandRows_fiftyEdits_oneFileWrite) = 534.
# T-369 фикс-круг ревью M86: +4 OccurScreenTest (mark за текстом, point после
# abort, abort в полёте, спаны dirty-строки) = 538.
# T-369 круг 2 ревью M86: +3 OccurScreenTest (колонка точки после правки
# строки выше, C-f/C-b над emoji + DEL) = 541.
# T-385/T-387: raw @Test перед гейтом = 688; +18 итерации 3 (real IME 16,
# paired memory 2), остальное — State/legacy spike и editor guards. Итерация 4
# разделила restart positive control и selection storm в production/State-spike
# на независимые lifecycle-тесты: +2, без удаления assertions = 690.
# Круг 1 ревью T-387: +10 same-frame/deferred-selection/canonical-copy/cut guards
# (raw @Test: 700); JVM DeferredCommandTest в connected не входит.
# T-393: +2 EditorKeystrokeDiagnosticsTest (круг 1) и +6 EditorTypingPerfProbeTest
# (круг 2, перф-проба) = 708; гейт круга 2: 708/708, 0 фаз с падениями.
# T-393 круг ревью 1 (M-1): +2 EditorTypingPerfProbeTest (C-y на home-подобном
# и мелком файле) = 710.
# T-388 (2026-12-15): folding/sparse/structural/org-query/occur guards; полный
# двухшардовый прогон дал 757 (361+20 и 355+21), без пропавших/дублированных;
# ревью round 2 добавил +1 stale clipboard instrumented = 758; round 3 добавил
# +1 sparse point/Tab regression = 759; T-399 добавил +2 device M-x
# beginning/end-of-buffer = 767; T-389 fix-circle добавил +1 device
# whole-file selection-request scroll = 768.
EXPECTED_TOTAL="${EXPECTED_TOTAL:-768}"
if [[ "$TOTAL" -ne "$EXPECTED_TOTAL" ]]; then
  fail "Полнота сьюта: $TOTAL ≠ ожидаемых $EXPECTED_TOTAL (потери или дубли шардов)"
  exit 1
fi
[[ "$FAILED" -eq 0 ]] || exit 1
