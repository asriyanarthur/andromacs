#!/usr/bin/env bash
# =============================================================================
# scripts/avd.sh — эмулятор тестового контура (T-337).
#
#   scripts/avd.sh start [--window]   холодный старт AVD (по умолчанию
#                                     andromacs_test) и ожидание загрузки;
#                                     на stdout — только id устройства
#                                     (emulator-5554), диагностика — в stderr.
#                                     По умолчанию БЕЗ окна: на headless-эмуляторе
#                                     instrumented-тесты идут в ~5 раз быстрее,
#                                     чем с окном (замеры — docs/testing-timings.md).
#                                     GPU: ANDROMACS_GPU=host (дефолт,
#                                     Metal; T-340) | swiftshader_indirect.
#                                     Если устройство уже запущено —
#                                     переиспользуется (для холодного старта:
#                                     stop, затем start); анимации выключаются
#                                     в обоих случаях.
#   scripts/avd.sh animations-off [device]
#                                     идемпотентно: системные анимации AVD
#                                     выключены (window/transition/animator = 0).
#   scripts/avd.sh status             устройство, uptime гостя, scale-анимаций.
#   scripts/avd.sh stop               остановить эмулятор (adb emu kill).
#
# Устройство выбирается в порядке: переменная ANDROID_SERIAL (если задана и
# загружена), затем первый загруженный emulator-*, затем другое загруженное
# устройство. Для прогонов на конкретном устройстве передавайте его явно:
# `scripts/avd.sh animations-off <id>`.
#
# Окружение: AVD — имя AVD (по умолчанию andromacs_test); JDK/SDK/adb —
# scripts/env.sh (общий автодетект).
# =============================================================================
set -uo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=env.sh
. "$DIR/env.sh"

AVD="${AVD:-andromacs_test}"
# GPU-режим эмулятора (T-340, P-007 B1): host — GPU хоста (Metal на Apple
# Silicon, ДЕФОЛТ с 2026-12-09: замеры −33–35% на connected, 0 новых флейков);
# swiftshader_indirect — программный рендер (фолбэк; канон T-337 до T-340).
# Замеры и условия — docs/testing-timings.md; предупреждение эмулятора
# «Hardware rendering for OpenGL is deprecated on macOS» — при графических
# флейках вернуться на swiftshader_indirect.
GPU="${ANDROMACS_GPU:-host}"
case "$GPU" in
    swiftshader_indirect|host) ;;
    *) fail "ANDROMACS_GPU: допустимы swiftshader_indirect|host (получено '$GPU')" ;;
esac
BOOT_TIMEOUT=300
# Сколько секунд ждать между опросами adb после старта.
POLL=3
# Куда пишет журнал сам emulator (при старте из этого скрипта).
_tmp_dir="${TMPDIR:-/tmp}"
EMULATOR_LOG="${EMULATOR_LOG:-${_tmp_dir%/}/andromacs-emulator.log}"
unset _tmp_dir

# Диагностика — в stderr: stdout команды start занимает id устройства.
log()  { printf '[avd] %s\n' "$*" >&2; }
fail() { printf '[avd] %s\n' "$*" >&2; exit 1; }

usage() {
    sed -n '3,23p' "$0" | sed 's/^# \{0,1\}//'
}

# --- device -------------------------------------------------------------------
# true, если устройство [1] (обязательный аргумент) загружено.
is_booted() {
    [ "$(adb -s "$1" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]
}

# Печатает id загруженного устройства (см. порядок выбора в шапке); иначе false.
find_device() {
    local d first_pass
    if [ -n "${ANDROID_SERIAL:-}" ] && is_booted "${ANDROID_SERIAL}"; then
        printf '%s' "${ANDROID_SERIAL}"
        return 0
    fi
    for first_pass in 1 0; do
        for d in $(adb devices 2>/dev/null | awk '$2=="device"{print $1}'); do
            case "$d" in
                emulator-*) [ "$first_pass" = "1" ] || continue ;;
                *) [ "$first_pass" = "0" ] || continue ;;
            esac
            if is_booted "$d"; then
                printf '%s' "$d"
                return 0
            fi
        done
    done
    return 1
}

require_device() {
    local d
    d="$(find_device)" || fail "Нет загруженного устройства (scripts/avd.sh start)"
    printf '%s' "$d"
}

# Устройство с именем AVD $1 (T-341: два эмулятора — start/stop должны знать,
# какой именно AVD обслуживают; `adb emu avd name` — канон определения).
device_for_avd() {
    local want="$1" d name
    for d in $(adb devices 2>/dev/null | awk '$2=="device"{print $1}'); do
        case "$d" in emulator-*) ;; *) continue ;; esac
        name="$(adb -s "$d" emu avd name 2>/dev/null | head -n1 | tr -d '\r')"
        if [ "$name" = "$want" ]; then
            printf '%s' "$d"
            return 0
        fi
    done
    return 1
}

cmd_start() {
    local window=0 d
    case "${1:-}" in
        "") ;;
        --window) window=1 ;;
        *) log "Неизвестный аргумент: $1"; usage >&2; exit 2 ;;
    esac
    command -v emulator >/dev/null 2>&1 || fail "Не найден emulator"
    if d="$(device_for_avd "$AVD")"; then
        log "Устройство уже запущено: $d (переиспользуется; холодный старт — 'avd.sh stop' затем 'start')"
        cmd_animations_off "$d"
        printf '%s\n' "$d"
        return 0
    fi
    local -a flags
    flags=(-avd "$AVD" -no-snapshot -no-audio -no-boot-anim -gpu "$GPU")
    [ "$window" = "1" ] || flags+=(-no-window)
    log "Холодный старт ${AVD} (${flags[*]}), журнал: $EMULATOR_LOG"
    nohup emulator "${flags[@]}" >"$EMULATOR_LOG" 2>&1 &
    local waited=0
    while [ "$waited" -lt "$BOOT_TIMEOUT" ]; do
        sleep "$POLL"
        waited=$((waited + POLL))
        if d="$(device_for_avd "$AVD")" && is_booted "$d"; then
            log "Устройство готово: $d (~${waited} с)"
            cmd_animations_off "$d"
            printf '%s\n' "$d"
            return 0
        fi
    done
    fail "Эмулятор не загрузился за ${BOOT_TIMEOUT} с (журнал: $EMULATOR_LOG)"
}

cmd_animations_off() {
    local d="${1:-}" key scales
    [ -n "$d" ] || d="$(require_device)"
    for key in window_animation_scale transition_animation_scale animator_duration_scale; do
        adb -s "$d" shell "settings put global $key 0" >/dev/null 2>&1 \
            || fail "Не удалось: settings put global $key на $d"
    done
    scales="$(adb -s "$d" shell 'settings get global window_animation_scale; settings get global transition_animation_scale; settings get global animator_duration_scale' | tr -d '\r' | tr '\n' ' ')"
    case "$scales" in
        "0 0 0 ") log "Анимации выключены ($d): window/transition/animator = 0 0 0" ;;
        *) fail "Анимации не выключены на $d: $scales" ;;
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
    local d n=0
    # T-341: останавливаем именно AVD $AVD — при двух эмуляторах чужой
    # трогать нельзя; не запущен — честный no-op.
    if ! d="$(device_for_avd "$AVD")"; then
        log "Эмулятор $AVD не запущен"
        return 0
    fi
    adb -s "$d" emu kill >/dev/null 2>&1
    # Ждём остановки именно этого устройства (при двух эмуляторах pgrep по
    # всем qemu-system не дождался бы остановки нужного).
    while adb devices 2>/dev/null | grep -q "^$d[[:space:]]" && [ "$n" -lt 20 ]; do
        sleep 1
        n=$((n + 1))
    done
    if adb devices 2>/dev/null | grep -q "^$d[[:space:]]"; then
        log "Эмулятор $d не остановился за 20 с (проверьте: adb devices)"
        return 1
    fi
    log "Эмулятор остановлен ($d)"
}

case "${1:-}" in
    start) shift; cmd_start "$@" ;;
    animations-off) shift; cmd_animations_off "$@" ;;
    status) cmd_status ;;
    stop) cmd_stop ;;
    *)
        usage >&2
        exit 2
        ;;
esac
