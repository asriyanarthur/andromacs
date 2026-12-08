#!/usr/bin/env bash
# =============================================================================
# scripts/avd.sh — эмулятор тестового контура (T-337).
#
#   scripts/avd.sh start [--window]   холодный старт AVD (по умолчанию
#                                     andromacs_test) и ожидание загрузки;
#                                     печатает id устройства (emulator-5554).
#                                     По умолчанию БЕЗ окна: на headless-эмуляторе
#                                     instrumented-тесты идут в ~5 раз быстрее,
#                                     чем с окном (замеры — docs/testing-timings.md).
#                                     Если устройство уже запущено — переиспользуется
#                                     (для холодного старта: stop, затем start).
#   scripts/avd.sh animations-off     идемпотентно: системные анимации AVD
#                                     выключены (window/transition/animator = 0).
#   scripts/avd.sh status             устройство, uptime гостя, scale-анимаций.
#   scripts/avd.sh stop               остановить эмулятор (adb emu kill).
#
# Окружение: AVD — имя AVD (по умолчанию andromacs_test). JDK/SDK/adb —
# scripts/env.sh (общий автодетект).
# =============================================================================
set -uo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=env.sh
. "$DIR/env.sh"

AVD="${AVD:-andromacs_test}"
BOOT_TIMEOUT=300
# Куда пишет журнал сам emulator (при старте из этого скрипта).
EMULATOR_LOG="${EMULATOR_LOG:-${TMPDIR:-/tmp}/andromacs-emulator.log}"
EMULATOR_LOG="${EMULATOR_LOG//\/\//}"
# Сколько секунд ждать между попытками adb connect после старта.
POLL=3

log()  { printf '[avd] %s\n' "$*"; }
fail() { printf '[avd] %s\n' "$*" >&2; exit 1; }

# --- device -------------------------------------------------------------------
# Печатает id первого загруженного устройства (пусто, если нет).
find_device() {
    local d
    for d in $(adb devices 2>/dev/null | awk '$2=="device"{print $1}'); do
        if [ "$(adb -s "$d" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
            printf '%s' "$d"
            return 0
        fi
    done
    return 1
}

cmd_start() {
    local window=0 d
    [ "${1:-}" = "--window" ] && window=1
    command -v emulator >/dev/null 2>&1 || fail "Не найден emulator"
    if d="$(find_device)"; then
        log "Устройство уже запущено: $d (переиспользуется; холодный старт — 'avd.sh stop' затем 'start')"
        printf '%s\n' "$d"
        return 0
    fi
    local -a flags=(-avd "$AVD" -no-snapshot -no-audio -no-boot-anim -gpu swiftshader_indirect)
    [ "$window" = "1" ] || flags+=(-no-window)
    log "Холодный старт ${AVD} (${flags[*]}), журнал: $EMULATOR_LOG"
    nohup emulator "${flags[@]}" >"$EMULATOR_LOG" 2>&1 &
    local waited=0
    while [ "$waited" -lt "$BOOT_TIMEOUT" ]; do
        sleep "$POLL"
        waited=$((waited + POLL))
        if d="$(find_device)"; then
            log "Устройство готово: $d (~${waited} с)"
            cmd_animations_off "$d"
            printf '%s\n' "$d"
            return 0
        fi
    done
    fail "Эмулятор не загрузился за ${BOOT_TIMEOUT} с"
}

cmd_animations_off() {
    local d="${1:-}" key
    [ -n "$d" ] || d="$(find_device)" || fail "Нет загруженного устройства"
    for key in window_animation_scale transition_animation_scale animator_duration_scale; do
        adb -s "$d" shell "settings put global $key 0" >/dev/null 2>&1 || fail "Не удалось: settings put global $key"
    done
    local scales
    scales="$(adb -s "$d" shell 'settings get global window_animation_scale; settings get global transition_animation_scale; settings get global animator_duration_scale' | tr -d '\r' | tr '\n' ' ')"
    case "$scales" in
        "0 0 0 ") log "Анимации выключены (window/transition/animator = 0 0 0)" ;;
        *) fail "Анимации не выключены: $scales" ;;
    esac
}

cmd_status() {
    local d
    if ! d="$(find_device)"; then
        log "Эмулятор не запущен"
        return 1
    fi
    log "Устройство: $d, uptime гостя: $(adb -s "$d" shell uptime | tr -d '\r' | sed 's/^ *up *//; s/,.*//')"
    adb -s "$d" shell 'settings get global window_animation_scale; settings get global transition_animation_scale; settings get global animator_duration_scale' | tr -d '\r' | tr '\n' ' '
    printf '\n'
}

cmd_stop() {
    local d
    if ! d="$(find_device)"; then
        d="$(adb devices 2>/dev/null | awk '$2=="device"{print $1}' | head -n1)"
        [ -n "$d" ] || { log "Эмулятор не запущен"; return 0; }
    fi
    adb -s "$d" emu kill >/dev/null 2>&1
    local n=0
    while pgrep -f 'qemu-system' >/dev/null 2>&1 && [ "$n" -lt 20 ]; do
        sleep 1
        n=$((n + 1))
    done
    log "Эмулятор остановлен ($d)"
}

case "${1:-}" in
    start) shift; cmd_start "$@" ;;
    animations-off) cmd_animations_off ;;
    status) cmd_status ;;
    stop) cmd_stop ;;
    *)
        sed -n '2,20p' "$0" | sed 's/^# \{0,1\}//'
        exit 2
        ;;
esac
