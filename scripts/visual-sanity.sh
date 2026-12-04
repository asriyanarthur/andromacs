#!/usr/bin/env bash
# =============================================================================
# scripts/visual-sanity.sh — сбор артефактов visual sanity (T-296).
#
# Механизирует сбор для docs/15 § «Режимы разработки» п.2:
#   1. ставит debug-APK на устройство/эмулятор и ждёт РЕАЛЬНОГО завершения
#      установки (testing-flaky п.15: install Success ≠ commit пакета);
#   2. запускает приложение;
#   3. скриншот + uiautomator dump в light и dark (системный uimode);
#   4. складывает артефакты в out-каталог и печатает сводку.
#
# АНАЛИЗ артефактов — за primary: прочитать PNG (фон/читаемость), проверить
# bounds новых контролов ниже статус-бара по hierarchy XML, тапнуть новые
# кнопки. Скрипт только собирает.
#
# НЕ запускать во время connected-батча: uiautomator dump ломает
# input-состояние последующих классов (testing-flaky п.19).
# Если тема приложения не следует системной — переключить тему в настройках
# приложения и повторить сбор (--no-dark для светлого прогона).
#
# Запуск:
#   scripts/visual-sanity.sh                     # первое устройство, APK по умолчанию
#   scripts/visual-sanity.sh --device emulator-5554
#   scripts/visual-sanity.sh --apk path/to.apk --out dir [--clear] [--no-dark]
#
# Требует: поднятый эмулятор/устройство (тёплый контур — RAM-политика), adb.
# =============================================================================
set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
# shellcheck source=env.sh
. "$REPO_ROOT/scripts/env.sh"

APP_ID="com.example.andromacs"
APK="$REPO_ROOT/app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk"
DEVICE=""
OUT=""
NO_DARK=0
CLEAR=0

log()  { printf '\033[1;34m[visual]\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31m[visual]\033[0m %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device) DEVICE="$2"; shift 2 ;;
    --apk) APK="$2"; shift 2 ;;
    --out) OUT="$2"; shift 2 ;;
    --no-dark) NO_DARK=1; shift ;;
    --clear) CLEAR=1; shift ;;
    *) echo "Неизвестный аргумент: $1"; exit 2 ;;
  esac
done

command -v adb >/dev/null 2>&1 || fail "adb не найден (scripts/env.sh не обнаружил SDK)"
[[ -f "$APK" ]] || fail "Нет APK: $APK — сначала ./gradlew :app:assembleDebug"

if [[ -z "$DEVICE" ]]; then
  DEVICE="$(adb devices | awk '$2=="device"{print $1}' | head -n1)"
fi
[[ -n "$DEVICE" ]] || fail "Нет устройства — подними эмулятор (тёплый контур, RAM-политика AGENTS.md)"
adb -s "$DEVICE" shell true >/dev/null 2>&1 || fail "Устройство $DEVICE не отвечает"

adb -s "$DEVICE" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb -s "$DEVICE" shell wm dismiss-keyguard >/dev/null 2>&1

# Полная загрузка (если эмулятор только что поднят).
for _ in $(seq 1 24); do
  [[ "$(adb -s "$DEVICE" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] && break
  sleep 5
done

OUT="${OUT:-$REPO_ROOT/build/visual-sanity/$(date +%Y%m%d-%H%M%S)}"
mkdir -p "$OUT" || fail "Не создать out-каталог $OUT"
log "Устройство: $DEVICE; артефакты: $OUT"

# --- Установка с ожиданием реального commit (testing-flaky п.15) -------------
BEFORE="$(adb -s "$DEVICE" shell dumpsys package "$APP_ID" 2>/dev/null | grep lastUpdateTime | tr -d '\r')"
log "Установка APK…"
adb -s "$DEVICE" install -r -d "$APK" > "$OUT/install.log" 2>&1 \
  || fail "Установка упала, лог: $OUT/install.log"
COMMITTED=0
for _ in $(seq 1 30); do
  AFTER="$(adb -s "$DEVICE" shell dumpsys package "$APP_ID" 2>/dev/null | grep lastUpdateTime | tr -d '\r')"
  if [[ -n "$AFTER" && "$AFTER" != "$BEFORE" ]]; then
    COMMITTED=1
    break
  fi
  sleep 2
done
[[ "$COMMITTED" == "1" ]] || fail "install Success, но commit пакета не завершён за 60 с (testing-flaky п.15) — повторить"
sleep 2  # стабилизация после installPackagesLI
log "Установка завершена (commit подтверждён)"

if [[ "$CLEAR" == "1" ]]; then
  adb -s "$DEVICE" shell pm clear "$APP_ID" >/dev/null 2>&1
  log "Данные приложения сброшены (--clear)"
fi

# --- Запуск ------------------------------------------------------------------
# monkey на headless-AVD возвращает 251 («SYS_KEYS has no physical keys») —
# запускаем через am start с резолвом launcher-activity.
COMPONENT="$(adb -s "$DEVICE" shell cmd package resolve-activity --brief \
  -c android.intent.category.LAUNCHER "$APP_ID" 2>/dev/null | tr -d '\r' | tail -n1)"
[[ "$COMPONENT" == */* ]] || fail "Не удалось разрешить launcher-activity $APP_ID"
adb -s "$DEVICE" shell am start -n "$COMPONENT" >/dev/null 2>&1 \
  || fail "Не удалось запустить $APP_ID"

# --- Ожидание UI -------------------------------------------------------------
# Фиксированный sleep ловит splash/чёрный экран recreated-activity (проверено
# T-296). Ждём маркер домашнего экрана в hierarchy: «Agenda»/«Повестка» либо
# «Выбрать папку» (первый запуск). Маркер — не гарантия нужного экрана: скрипт
# снимает стартовое состояние, навигация — за primary.
wait_ui() {
  local attempt
  for attempt in $(seq 1 30); do
    if adb -s "$DEVICE" shell uiautomator dump /sdcard/visual-sanity-wait.xml >/dev/null 2>&1 \
       && adb -s "$DEVICE" pull /sdcard/visual-sanity-wait.xml "$OUT/.wait.xml" >/dev/null 2>&1; then
      if grep -qE 'text="(Agenda|Повестка|Выбрать папку)' "$OUT/.wait.xml"; then
        adb -s "$DEVICE" shell rm -f /sdcard/visual-sanity-wait.xml >/dev/null 2>&1
        return 0
      fi
    fi
    sleep 2
  done
  log "UI-маркер не дождались за 60 с — снимаю как есть (проверить снимки!)"
}

capture() {
  local mode="$1"
  adb -s "$DEVICE" exec-out screencap -p > "$OUT/$mode.png" 2>/dev/null \
    || fail "screencap ($mode) не удался"
  if adb -s "$DEVICE" shell uiautomator dump "/sdcard/visual-sanity-$mode.xml" >/dev/null 2>&1; then
    adb -s "$DEVICE" pull "/sdcard/visual-sanity-$mode.xml" "$OUT/hierarchy-$mode.xml" >/dev/null 2>&1
    adb -s "$DEVICE" shell rm -f "/sdcard/visual-sanity-$mode.xml" >/dev/null 2>&1
  else
    log "uiautomator dump ($mode) не удался — скриншот есть, hierarchy нет"
  fi
  log "Артефакты: $mode.png, hierarchy-$mode.xml"
}

wait_ui
capture light

NIGHT_BEFORE=""
if [[ "$NO_DARK" == "0" ]]; then
  NIGHT_BEFORE="$(adb -s "$DEVICE" shell cmd uimode night 2>/dev/null | tr -d '\r')"
  adb -s "$DEVICE" shell cmd uimode night yes >/dev/null 2>&1
  wait_ui  # activity пересоздаётся — снова ждём маркер, не sleep
  sleep 1
  capture dark
  # Возврат системного режима как был (yes/no/auto).
  case "$NIGHT_BEFORE" in
    *yes*) adb -s "$DEVICE" shell cmd uimode night yes >/dev/null 2>&1 ;;
    *auto*) adb -s "$DEVICE" shell cmd uimode night auto >/dev/null 2>&1 ;;
    *) adb -s "$DEVICE" shell cmd uimode night no >/dev/null 2>&1 ;;
  esac
fi

rm -f "$OUT/.wait.xml"
echo
log "Готово. Дальше — анализ за primary (docs/15 быстрый режим п.2):"
log "  прочитать PNG (фон/читаемость); bounds новых контролов ниже статус-бара — hierarchy-*.xml;"
log "  тап новых кнопок работает."
ls -la "$OUT"