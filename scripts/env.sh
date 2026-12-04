# shellcheck shell=bash
# =============================================================================
# scripts/env.sh — общий автодетект окружения (T-296).
#
# Sourceable (НЕ исполняемый): `. scripts/env.sh` — из .maestro/run.sh,
# деплой-шага, ручных проверок. Экспортирует JAVA_HOME, ANDROID_HOME и PATH
# (java, adb, emulator, cargo). Явно заданные JAVA_HOME/ANDROID_HOME
# сохраняются, если рабочие.
#
# Best-effort: отсутствие компонента НЕ валит source — строгие проверки
# живут у вызывающего (check.sh / run.sh). Детект зеркалит scripts/check.sh
# (защита от macOS-стаба /usr/bin/java и т.п.).
#
# Машинные пути-исключения — ~/.config/opencode/AGENTS.md; дублировать
# export'ы в инструкциях больше не нужно (docs/15 § «Инфраструктура проверок»).
# =============================================================================

_andromacs_env_detect() {
    local root java_bin="" candidate sdk_dir="" d
    local -a sdk_candidates

    root="$(cd "$(dirname "${BASH_SOURCE[0]:-$0}")/.." && pwd)"

    # --- JDK: явный JAVA_HOME выигрывает; кандидат принимается только если
    # `java -version` реально работает (стаб /usr/bin/java существует и без JDK).
    for candidate in \
        "${JAVA_HOME:-}/bin/java" \
        "$(command -v java 2>/dev/null || true)" \
        /opt/homebrew/opt/openjdk@17/bin/java \
        /opt/homebrew/opt/openjdk@21/bin/java \
        /opt/homebrew/opt/openjdk/bin/java \
        /usr/local/opt/openjdk@17/bin/java \
        /usr/local/opt/openjdk/bin/java; do
        if [ -n "$candidate" ] && [ -x "$candidate" ] && "$candidate" -version >/dev/null 2>&1; then
            java_bin="$candidate"
            break
        fi
    done
    if [ -n "$java_bin" ]; then
        JAVA_HOME="$(cd "$(dirname "$java_bin")/.." && pwd)"
        export JAVA_HOME
        export PATH="$JAVA_HOME/bin:$PATH"
    fi

    # --- Android SDK: env → local.properties → типовые пути. Предпочтение —
    # каталогу с platforms (полный SDK), иначе первый существующий.
    sdk_candidates=()
    [ -n "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}" ] && sdk_candidates+=("${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}")
    if [ -f "$root/local.properties" ]; then
        d="$(grep -E '^sdk\.dir=' "$root/local.properties" | cut -d= -f2-)"
        [ -n "$d" ] && sdk_candidates+=("$d")
    fi
    sdk_candidates+=("$HOME/Library/Android/sdk" "/opt/homebrew/share/android-commandlinetools")
    for d in "${sdk_candidates[@]}"; do
        if [ -n "$d" ] && [ -d "$d/platforms" ]; then
            sdk_dir="$d"
            break
        fi
    done
    if [ -z "$sdk_dir" ]; then
        for d in "${sdk_candidates[@]}"; do
            if [ -n "$d" ] && [ -d "$d" ]; then
                sdk_dir="$d"
                break
            fi
        done
    fi
    if [ -n "$sdk_dir" ]; then
        ANDROID_HOME="$sdk_dir"
        export ANDROID_HOME
        export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
    fi

    # --- cargo (Rust-ядро): типовой путь rustup, если не в PATH.
    if ! command -v cargo >/dev/null 2>&1 && [ -x "$HOME/.cargo/bin/cargo" ]; then
        export PATH="$HOME/.cargo/bin:$PATH"
    fi
}

_andromacs_env_detect
unset -f _andromacs_env_detect