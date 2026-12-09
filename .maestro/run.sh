#!/usr/bin/env bash
# =============================================================================
# E2E-прогон andromacs на эмуляторе через Maestro (S-013, ADR-0013).
#
# Что делает:
#   1. собирает debug-APK `andromacs-app-debug-arm64-v8a.apk` (ABI arm64-v8a);
#   2. поднимает эмулятор (если устройство уже есть — использует его);
#   3. кладёт фикстуры в /sdcard/Documents/org-e2e (папка для SAF-пикера),
#      подставляя в них динамические даты (`__TODAY__`/`__TODAY_DOW__`, T-220);
#   4. ставит APK и прогоняет .maestro/*.yaml по порядку;
#   5. гасит эмулятор и adb-сервер (если поднимал сам).
#
# Требования: JDK 17, Android SDK (platform-tools + emulator + system image
# arm64-v8a), AVD, maestro CLI (brew install mobile-dev-inc/tap/maestro).
#
# Запуск:
#   .maestro/run.sh                       # все флоу, свой эмулятор
#   .maestro/run.sh --device emulator-5554
#   .maestro/run.sh --only 10,20          # только указанные флоу (ТОЧНОЕ совпадение:
#                                         #   имя без .yaml или номер до первого '_';
#                                         #   `--only 30` НЕ берёт 30a, `--only 39`
#                                         #   НЕ берёт 39a/39b)
#   .maestro/run.sh --keep-emulator       # не гасить эмулятор в конце
#   .maestro/run.sh --window              # поднять эмулятор С окном (по умолчанию
#                                         #   headless: без окна прогоны быстрее,
#                                         #   T-337; на уже запущенном устройстве
#                                         #   флаг ничего не меняет)
#   .maestro/run.sh --no-build            # не пересобирать APK
#   .maestro/run.sh --no-per-flow-reseed  # без reseed фикстур перед каждым флоу
#   .maestro/run.sh --shard 1/2           # шардинг флоу на N устройств (T-341):
#                                         # экземпляр i прогоняет 00 первым
#                                         # (если есть в списке) + свою долю
#                                         # остальных флоу (round-robin);
#                                         # устройство — --device/ANDROID_SERIAL;
#                                         # 90+check-90 и пост-проверка 50
#                                         # остаются на устройстве своего шарда
#
# Reseed (T-215): перед КАЖДЫМ флоу, кроме первого, seed-папка возвращается к
# исходному состоянию (fixtures + perf; large-edit.org не трогается — см.
# seed_device()), чтобы флоу не зависели от мутаций предыдущих. `pm clear`
# при этом остаётся ОДНОКРАТНЫМ: выбор папки и настройки живут весь сьют.
# =============================================================================
set -uo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$DIR/.." && pwd)"

# Окружение (T-296): общий автодетект JDK/SDK/adb — scripts/env.sh
# (явно заданные JAVA_HOME/ANDROID_HOME сохраняются, если рабочие).
# shellcheck source=../scripts/env.sh
. "$REPO_ROOT/scripts/env.sh"
export MAESTRO_CLI_NO_ANALYTICS=true

APP_ID="com.example.andromacs"
AVD="${AVD:-andromacs_test}"
SEED_DIR="${SEED_DIR:-org-e2e}"
DEVICE=""
ONLY=""
KEEP_EMULATOR=0
BUILD=1
PER_FLOW_RESEED=1
SHARD=""
# Эмулятор поднимается без окна (T-337): с окном тот же прогон идёт в ~5 раз
# медленнее (docs/testing-timings.md). --window возвращает окно.
WINDOW=0

OUT_DIR="$DIR/out/$(date +%Y%m%d-%H%M%S)"
mkdir -p "$OUT_DIR"

log()  { printf '\033[1;34m[e2e]\033[0m %s\n' "$*"; }
ok()   { printf '\033[1;32m[e2e]\033[0m %s\n' "$*"; }
fail() { printf '\033[1;31m[e2e]\033[0m %s\n' "$*"; }

while [[ $# -gt 0 ]]; do
  case "$1" in
    --device) DEVICE="$2"; shift 2 ;;
    --avd) AVD="$2"; shift 2 ;;
    --only) ONLY="$2"; shift 2 ;;
    --keep-emulator) KEEP_EMULATOR=1; shift ;;
    --window) WINDOW=1; shift ;;
    --no-build) BUILD=0; shift ;;
    --no-per-flow-reseed) PER_FLOW_RESEED=0; shift ;;
    --shard) SHARD="$2"; shift 2 ;;
    *) echo "Неизвестный аргумент: $1"; exit 2 ;;
  esac
done

# --- Шардинг (T-341) ----------------------------------------------------------
SHARD_I=0
SHARD_N=1
if [[ -n "$SHARD" ]]; then
  if [[ ! "$SHARD" =~ ^([0-9]+)/([0-9]+)$ ]]; then
    fail "--shard: ожидается i/n (например 1/2), получено '$SHARD'"; exit 2
  fi
  SHARD_I="${BASH_REMATCH[1]}"
  SHARD_N="${BASH_REMATCH[2]}"
  if (( SHARD_N < 1 || SHARD_I < 1 || SHARD_I > SHARD_N )); then
    fail "--shard: i/n вне диапазона (1 ≤ i ≤ n): '$SHARD'"; exit 2
  fi
  # M-2 (ревью P-007): при n>1 устройство ТОЛЬКО явным --device —
  # ANDROID_SERIAL общий для обоих экземпляров, «первое загруженное» тоже:
  # два шарда на одном устройстве затирают seed/pm clear друг друга mid-flow.
  if (( SHARD_N > 1 )) && [[ -z "$DEVICE" ]]; then
    fail "--shard $SHARD требует явный --device <id> (общий ANDROID_SERIAL недопустим)"; exit 2
  fi
  # Свой каталог артефактов на шард (параллельные экземпляры не делят OUT_DIR).
  OUT_DIR="$OUT_DIR-shard-${SHARD_I}-of-${SHARD_N}"
  mkdir -p "$OUT_DIR"
fi
# m-2 (ревью P-007): валидация GPU как в avd.sh — иначе эмулятор не стартует
# и run.sh ждёт 300 с без внятной причины.
case "${ANDROMACS_GPU:-host}" in
  swiftshader_indirect|host) ;;
  *) fail "ANDROMACS_GPU: допустимы swiftshader_indirect|host (получено '${ANDROMACS_GPU}')"; exit 2 ;;
esac

# --- Проверки окружения -------------------------------------------------------
for tool in adb emulator maestro; do
  command -v "$tool" >/dev/null 2>&1 || { fail "Не найден $tool"; exit 2; }
done
[[ -x "$JAVA_HOME/bin/java" ]] || { fail "Нет JDK в $JAVA_HOME"; exit 2; }

# --- Сборка -------------------------------------------------------------------
if [[ "$BUILD" == "1" ]]; then
  log "Сборка :app:assembleDebug…"
  (cd "$REPO_ROOT" && ./gradlew --console=plain :app:assembleDebug) \
    > "$OUT_DIR/build.log" 2>&1 || { fail "Сборка упала, лог: $OUT_DIR/build.log"; tail -20 "$OUT_DIR/build.log"; exit 1; }
  ok "Сборка успешна"
fi

# Фиксированное имя APK (T-125): сборка, деплой и E2E — одно имя.
APK="$REPO_ROOT/app/build/outputs/apk/debug/andromacs-app-debug-arm64-v8a.apk"
[[ -f "$APK" ]] || { fail "Нет APK: $APK"; exit 2; }

# --- Устройство ---------------------------------------------------------------
STARTED_EMULATOR=0
# T-341: при двух эмуляторах устройство задаётся явно (--device или
# ANDROID_SERIAL); иначе — первое загруженное (как раньше).
[[ -z "$DEVICE" ]] && DEVICE="${ANDROID_SERIAL:-}"
if [[ -z "$DEVICE" ]]; then
  DEVICE="$(adb devices | awk '$2=="device"{print $1}' | head -n1)"
  if [[ -z "$DEVICE" ]]; then
    log "Запускаю эмулятор ${AVD}…"
    # GPU-режим — ANDROMACS_GPU (T-340): host (дефолт, Metal) | swiftshader_indirect.
    EMULATOR_ARGS=(-avd "$AVD" -no-snapshot -no-audio -no-boot-anim -gpu "${ANDROMACS_GPU:-host}")
    [[ "$WINDOW" == "1" ]] || EMULATOR_ARGS+=(-no-window)
    nohup emulator "${EMULATOR_ARGS[@]}" > "$OUT_DIR/emulator.log" 2>&1 &
    STARTED_EMULATOR=1
    for _ in $(seq 1 60); do
      sleep 5
      DEVICE="$(adb devices | awk '$2=="device"{print $1}' | head -n1)"
      [[ -n "$DEVICE" ]] && break
    done
    [[ -n "$DEVICE" ]] || { fail "Эмулятор не поднялся, лог: $OUT_DIR/emulator.log"; exit 1; }
    # Ждём полной загрузки, иначе пакеты ставятся в никуда.
    for _ in $(seq 1 60); do
      [[ "$(adb -s "$DEVICE" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] && break
      sleep 5
    done
  fi
fi
log "Устройство: $DEVICE"
ok "Устройство готово"
# Системные анимации AVD выключены (T-337): идемпотентная установка —
# состояние эмулятора не зависит от того, кто и как его поднимал.
if "$REPO_ROOT/scripts/avd.sh" animations-off "$DEVICE" >/dev/null 2>&1; then
  ok "Анимации эмулятора выключены ($DEVICE)"
else
  fail "Не удалось выключить анимации эмулятора на $DEVICE (продолжаем)"
fi

adb -s "$DEVICE" shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1
adb -s "$DEVICE" shell wm dismiss-keyguard >/dev/null 2>&1

# Чистый logcat: crash-буфер и журнал не должны содержать событий прошлых
# прогонов — пост-проверки T-161 §7.3 иначе ловят чужие FATAL/TransactionTooLarge.
adb -s "$DEVICE" logcat -c >/dev/null 2>&1 || true
adb -s "$DEVICE" logcat -b crash -c >/dev/null 2>&1 || true
# Размер main-буфера logcat (T-186). Правка раунда 2 (T-187): размер буфера
# проблему НЕ решает — вытеснения по объёму нет (в конце прогона readable
# 0.2–0.6 МиБ при темпе ~1.5–8 КБ/с). Фактический root-cause: читаемое окно
# журнала обрезается на СТАРТЕ каждого флоу (Maestro/logd продвигают
# read-head), поэтому `logcat -d` после сьюта физически не видит события
# флоу 90. Лечится снапшотом $OUT_DIR/flow90.logcat сразу после флоу 90
# (см. ветку `90_*` в цикле). `-G 16M` оставлен как безвредная страховка от
# шумных прогонов.
if ! adb -s "$DEVICE" logcat -G 16M >/dev/null 2>&1; then
  fail "Не удалось увеличить буфер logcat (продолжаем: check-90 может ложно падать)"
fi
# Снимок последнего ANR до прогона: check-90.sh отличает старый ANR
# (остаётся в dumpsys между прогонами) от нового во время флоу 90.
adb -s "$DEVICE" shell dumpsys activity lastanr 2>/dev/null | tr -d '\r' \
  > "$OUT_DIR/lastanr.before" || true

# --- Динамические даты фикстур (T-220, S-039) ---------------------------------
# Фикстуры статичны, а секциям TODAY/временной сетке нужны задачи «на сегодня».
# Перед push копируем fixtures/*.org в staging-каталог прогона и подставляем
# плейсхолдеры: `__TODAY__` → `YYYY-MM-DD`, `__TODAY_DOW__` → англ. 3-буквенный
# день недели (Org печатает `<2026-11-16 Mon>`; LC_ALL=C — стабильный `%a` на
# macOS, иначе русская локаль даёт «Пн»). Исходники в `.maestro/fixtures`
# остаются статичными — в git лежат плейсхолдеры. Staging — в $OUT_DIR (вне git,
# пересоздаётся на каждый seed, т.е. работает и в full, и в reseed).
FIXTURES_STAGE="$OUT_DIR/fixtures"
stage_fixtures() {
  local f tmp today dow
  today="$(LC_ALL=C date +%F)"
  dow="$(LC_ALL=C date +%a)"
  rm -rf "$FIXTURES_STAGE"
  mkdir -p "$FIXTURES_STAGE"
  cp -R "$DIR/fixtures/." "$FIXTURES_STAGE/" \
    || { fail "Не удалось скопировать фикстуры в staging"; exit 1; }
  # id-фикстуры (T-234): канон в test-fixtures/org (оттуда же читают JVM-тесты);
  # в staging копируются ради подстановки __TODAY__/__TODAY_DOW__ циклом ниже.
  cp "$REPO_ROOT/test-fixtures/org/id-source.org" "$REPO_ROOT/test-fixtures/org/id-target.org" \
    "$FIXTURES_STAGE/" \
    || { fail "Не удалось скопировать id-фикстуры в staging"; exit 1; }
  for f in "$FIXTURES_STAGE"/*.org; do
    [[ -e "$f" ]] || continue
    tmp="$f.tmp"
    # Без `sed -i`: портируемо между BSD/GNU, файл заменяется через mv.
    sed -e "s/__TODAY__/$today/g" -e "s/__TODAY_DOW__/$dow/g" "$f" > "$tmp" \
      && mv "$tmp" "$f"
  done
  log "Даты фикстур: __TODAY__=$today, __TODAY_DOW__=$dow"
}

# --- Фикстуры -----------------------------------------------------------------
# Сидинг seed-папки вынесен в функцию (T-215). $1 = full | reseed:
#   full   — seed-гигиена + push fixtures + push perf + large-edit.org —
#            initial-вызов перед установкой APK (и единственный при
#            --no-per-flow-reseed);
#   reseed — то же, БЕЗ large-edit.org: его единственный мутатор — флоу 90, а
#            пост-проверки .maestro/check-90.sh идут ПОСЛЕ всего сьюта и
#            ожидают MARKER, оставленный флоу 90 в large-edit.org. Возврат
#            файла к исходнику между флоу сломал бы check-90, поэтому в reseed
#            он не входит (изоляция флоу 90 не нужна — он единственный мутатор).
seed_device() {
  # Все внутренние переменные — local (T-215 фикс): иначе hygiene-цикл затирал
  # `name` вызывающего контекста (цикл флоу) — RAN_90/XML/MARKER-проверка 50
  # ломались после первого reseed.
  local mode="${1:-full}"
  local PERF_DIR SEED_ABS REMOVED rname keep k f PUSHED attempt LARGE_FIXTURE remote
  local -a KEEP_ORG

  # Динамические даты (T-220): pushим staging-копию фикстур с подставленными
  # __TODAY__/__TODAY_DOW__ — исходники остаются статичными.
  stage_fixtures

  log "Фикстуры → /sdcard/Documents/$SEED_DIR"
  adb -s "$DEVICE" shell mkdir -p "/sdcard/Documents/$SEED_DIR" >/dev/null 2>&1

  # Seed-гигиена (T-178): после ручных прогонов в seed-папке остаются
  # посторонние *.org (large-manual.org, longline.org, …) — в панели файлов
  # появляются лишние строки и demo.org уезжает за экран. Перед копированием
  # фикстур удаляем все *.org, кроме штатных: файлы из .maestro/fixtures/ + те,
  # что кладёт этот скрипт (перф-файлы, large-edit.org). Идемпотентно: rm -f по
  # несуществующему — не ошибка.
  PERF_DIR="$REPO_ROOT/test-fixtures/perf"
  SEED_ABS="/sdcard/Documents/$SEED_DIR"
  KEEP_ORG=()
  for f in "$DIR"/fixtures/*.org; do
    [[ -e "$f" ]] && KEEP_ORG+=("$(basename "$f")")
  done
  # id-фикстуры T-234 (канон test-fixtures/org, pushятся через staging).
  KEEP_ORG+=("id-source.org" "id-target.org")
  KEEP_ORG+=("large-edit.org")
  for f in "$PERF_DIR"/*.org; do
    [[ -e "$f" ]] && KEEP_ORG+=("$(basename "$f")")
  done
  REMOVED=0
  while IFS= read -r remote; do
    [[ -n "$remote" ]] || continue
    rname="${remote##*/}"
    keep=0
    for k in "${KEEP_ORG[@]}"; do
      [[ "$rname" == "$k" ]] && { keep=1; break; }
    done
    [[ "$keep" == "1" ]] && continue
    adb -s "$DEVICE" shell rm -f "$remote" >/dev/null 2>&1 || true
    REMOVED=$((REMOVED + 1))
  done < <(adb -s "$DEVICE" shell ls "$SEED_ABS" 2>/dev/null | tr -d '\r' | grep '\.org$' || true)
  [[ "$REMOVED" -gt 0 ]] && log "Seed-гигиена: удалено посторонних .org — $REMOVED"

  # Повтор при ошибке: сразу после старта эмулятора медиахранилище может быть
  # ещё не готов и adb отвечает «Operation not permitted».
  # T-342 (C4): push только ИЗМЕНЁННЫХ файлов — один md5-проход по устройству,
  # push диффа (большинство флоу не меняют большинство фикстур; home.org —
  # мегабайты). После push — touch всех *.org одним batch-командой: drawer
  # сортирует по mtime desc (T-246), diff-push без touch сломал бы тай-брейк
  # по имени. Full (initial seed) пушит всё как раньше.
  local -a PUSH_FILES PERF_PUSH
  local DEVICE_MD5 name local_md5
  PUSH_FILES=()
  PERF_PUSH=()
  DEVICE_MD5=""
  if [[ "$mode" != "full" ]]; then
    DEVICE_MD5="$(adb -s "$DEVICE" shell "cd '$SEED_ABS' && md5sum *.org 2>/dev/null" | tr -d '\r')"
  fi
  for f in "$FIXTURES_STAGE"/*.org; do
    [[ -e "$f" ]] || continue
    if [[ "$mode" == "full" ]]; then
      PUSH_FILES+=("$f")
    else
      name="$(basename "$f")"
      local_md5="$(md5 -q "$f")"
      grep -q "^$local_md5  $name\$" <<< "$DEVICE_MD5" || PUSH_FILES+=("$f")
    fi
  done
  PUSHED=0
  for attempt in 1 2 3 4 5; do
    if [[ ${#PUSH_FILES[@]} -eq 0 ]]; then PUSHED=1; break; fi
    if adb -s "$DEVICE" push "${PUSH_FILES[@]}" "/sdcard/Documents/$SEED_DIR/" \
         >> "$OUT_DIR/push.log" 2>&1; then
      PUSHED=1
      break
    fi
    log "Не удалось загрузить фикстуры (попытка $attempt), повтор через 5 с…"
    sleep 5
  done
  [[ "$PUSHED" == "1" ]] || { fail "Не удалось загрузить фикстуры"; exit 1; }

  # Реальный пользовательский файл для замеров производительности (не в git):
  # если он есть — кладём его рядом с фикстурами, чтобы флоу 40 открыл его.
  # T-342: тоже diff-push (home.org — самый большой файл seed'а).
  if [[ -d "$PERF_DIR" ]] && compgen -G "$PERF_DIR/*.org" > /dev/null; then
    for f in "$PERF_DIR"/*.org; do
      [[ -e "$f" ]] || continue
      if [[ "$mode" == "full" ]]; then
        PERF_PUSH+=("$f")
      else
        name="$(basename "$f")"
        local_md5="$(md5 -q "$f")"
        grep -q "^$local_md5  $name\$" <<< "$DEVICE_MD5" || PERF_PUSH+=("$f")
      fi
    done
    if [[ ${#PERF_PUSH[@]} -gt 0 ]]; then
      log "Перф-файл → /sdcard/Documents/$SEED_DIR (${#PERF_PUSH[@]} шт.)"
      adb -s "$DEVICE" push "${PERF_PUSH[@]}" "/sdcard/Documents/$SEED_DIR/" >> "$OUT_DIR/push.log" 2>&1 \
        || fail "Не удалось загрузить перф-файл (продолжаем без него)"
    fi
  fi
  # Единый mtime всех *.org (T-342, см. выше) — один batch-вызов.
  adb -s "$DEVICE" shell "cd '$SEED_ABS' && touch *.org" >/dev/null 2>&1 || true

  # large-edit.org — только в full (см. комментарий к функции).
  [[ "$mode" == "full" ]] || return 0

  # Финальный гейт оконного редактора (T-161): копия большой фикстуры под
  # отдельным именем large-edit.org. Исходник test-fixtures/org/large-400k.org
  # остаётся на хосте эталоном для побайтовой проверки после флоу 90
  # (.maestro/check-90.sh); флоу 90 правит только копию на устройстве.
  LARGE_FIXTURE="$REPO_ROOT/test-fixtures/org/large-400k.org"
  if [[ -f "$LARGE_FIXTURE" ]]; then
    log "Большая фикстура → /sdcard/Documents/$SEED_DIR/large-edit.org"
    adb -s "$DEVICE" push "$LARGE_FIXTURE" "/sdcard/Documents/$SEED_DIR/large-edit.org" \
      >> "$OUT_DIR/push.log" 2>&1 \
      || fail "Не удалось загрузить large-edit.org (флоу 90 упадёт)"
  else
    fail "Нет $LARGE_FIXTURE — флоу 90 упадёт"
  fi
}

# Initial-seed — полный набор, до установки APK и pm clear (как и раньше).
seed_device full

# --- Установка ---------------------------------------------------------------
log "Установка APK…"
adb -s "$DEVICE" install -r -d "$APK" > "$OUT_DIR/install.log" 2>&1 \
  || { fail "Установка APK упала, лог: $OUT_DIR/install.log"; exit 1; }
# Сбрасываем данные приложения: первый запуск всегда начинается с выбора папки
# (deterministic E2E), в журнале не остаётся событий прошлых прогонов.
adb -s "$DEVICE" shell pm clear "$APP_ID" > "$OUT_DIR/clear.log" 2>&1
ok "APK установлен, данные приложения сброшены"

# --- Флоу ---------------------------------------------------------------------
FLOWS=()
while IFS= read -r f; do FLOWS+=("$f"); done < <(ls -1 "$DIR"/*.yaml 2>/dev/null | sort)
if [[ -n "$ONLY" ]]; then
  SELECTED=()
  for n in ${ONLY//,/ }; do
    for f in "${FLOWS[@]}"; do
      b="$(basename "$f" .yaml)"
      # Точное совпадение (T-217): полное имя без `.yaml` ИЛИ номерный префикс до
      # первого `_`. Префиксный матч (`"$n"*`) давал дубли: `--only 30` выбирал и
      # 30_outline, и 30a_outline_body. Теперь `--only 30` → только 30_outline,
      # `--only 30a` → только 30a_outline_body, `--only 39,39a,39b` → три флоу.
      if [[ "$b" == "$n" || "${b%%_*}" == "$n" ]]; then
        SELECTED+=("$f")
      fi
    done
  done
  FLOWS=("${SELECTED[@]}")
fi
# --- Шардинг списка флоу (T-341) ----------------------------------------------
# 00 (выбор папки) — первым на КАЖДОМ устройстве: pm clear экземпляра стирает
# выбор, флоу не самодостаточны (R-RERUN). Остальные — round-robin по индексу;
# 90+check-90 и пост-проверка 50 исполняются тем экземпляром, чей шард их
# получил (устройства независимы: свой seed, свой pm clear).
if [[ -n "$SHARD" && "$SHARD_N" -gt 1 ]]; then
  SHARD_FLOWS=()
  HAS_00=0
  IDX=0
  for f in "${FLOWS[@]}"; do
    b="$(basename "$f" .yaml)"
    if [[ "$b" == 00_* ]]; then HAS_00=1; continue; fi
    if (( IDX % SHARD_N == SHARD_I - 1 )); then SHARD_FLOWS+=("$f"); fi
    IDX=$((IDX + 1))
  done
  FLOWS=()
  if [[ "$HAS_00" == "1" ]]; then
    for f in "$DIR"/00_*.yaml; do FLOWS+=("$f"); done
  fi
  FLOWS+=("${SHARD_FLOWS[@]}")
  log "Шард $SHARD_I/$SHARD_N: флоу ${#FLOWS[@]}"
fi
[[ ${#FLOWS[@]} -gt 0 ]] || { fail "Нет флоу для прогона"; exit 2; }

FAILED=0
PASSED=0
RAN_90=0
FLOW_IDX=0
for flow in "${FLOWS[@]}"; do
  name="$(basename "$flow" .yaml)"
  # Per-flow reseed (T-215): перед каждым флоу, КРОМЕ первого (перед ним только
  # что отработал initial-seed). sleep 2 — дать MediaProvider/FUSE и
  # ContentObserver увидеть восстановленные файлы до старта флоу.
  if [[ "$FLOW_IDX" -gt 0 && "$PER_FLOW_RESEED" == "1" ]]; then
    log "reseed фикстур перед флоу $name"
    seed_device reseed
    sleep 2
  fi
  FLOW_IDX=$((FLOW_IDX + 1))
  [[ "$name" == 90_* ]] && RAN_90=1
  log "Флоу: $name"
  if maestro --device "$DEVICE" test "$flow" \
       --format junit --output "$OUT_DIR/$name.xml" \
       --debug-output "$OUT_DIR/$name.debug.log" > "$OUT_DIR/$name.log" 2>&1; then
    ok "Флоу $name — PASS"
    PASSED=$((PASSED + 1))
  else
    fail "Флоу $name — FAIL (лог: $OUT_DIR/$name.log)"
    FAILED=$((FAILED + 1))
  fi

  # Снапшот журнала сразу после флоу 90 (T-187): читаемое окно logcat
  # обрезается на старте каждого следующего флоу, поэтому `logcat -d` после
  # сьюта событий флоу 90 уже не содержит. Теги — как в check-90.sh §5.
  if [[ "$name" == 90_* ]]; then
    adb -s "$DEVICE" logcat -d -s AndromacsEvent AndromacsPerf AndromacsCount \
      > "$OUT_DIR/flow90.logcat" 2>/dev/null || true
    log "Журнал флоу 90 → $OUT_DIR/flow90.logcat"
  fi

  # Содержимое сохранённого файла (T-105): правка в сужённом поддереве должна
  # попасть в ИСХОДНЫЙ файл, а рядом не должен появиться дубликат
  # «demo (1).org» (провайдер DocumentsUI не заменяет документ при rename).
  if [[ "$name" == 50_* ]]; then
    SEED_FILE="/sdcard/Documents/$SEED_DIR/demo.org"
    CONTENT="$(adb -s "$DEVICE" shell cat "$SEED_FILE" 2>/dev/null | tr -d '\r')"
    if printf '%s' "$CONTENT" | grep -q "MARKER"; then
      if adb -s "$DEVICE" shell ls "/sdcard/Documents/$SEED_DIR/" 2>/dev/null \
           | grep -q "demo (1).org"; then
        fail "Проверка файла: появился дубликат «demo (1).org» — сохранение не заменило исходный файл"
        FAILED=$((FAILED + 1))
      else
        ok "Проверка файла: demo.org обновлён, дубликата нет"
      fi
    else
      fail "Проверка файла: в demo.org нет правки (MARKER)"
      FAILED=$((FAILED + 1))
    fi
  fi
done

# --- Пост-проверки флоу 90 (T-161 §7.3) --------------------------------------
# Проверяем обещания S-029 после набора в большом файле: байтовая целостность
# файла (отличие только маркером), отсутствие краха/ANR, живой процесс и
# события в журнале. Вывод check-90.sh идёт в отчёт прогона (PASS/FAIL по
# каждой проверке) и дублируется в $OUT_DIR/check-90.log.
if [[ "$RAN_90" == "1" ]]; then
  log "Пост-проверки флоу 90 (T-161)…"
  "$DIR/check-90.sh" "$DEVICE" "$SEED_DIR" "$OUT_DIR" 2>&1 | tee "$OUT_DIR/check-90.log"
  CHECK_RC=${PIPESTATUS[0]}
  if [[ "$CHECK_RC" -eq 0 ]]; then
    ok "Пост-проверки флоу 90 — PASS"
  else
    fail "Пост-проверки флоу 90 — FAIL (лог: $OUT_DIR/check-90.log)"
    FAILED=$((FAILED + 1))
  fi
fi

# --- Артефакты ----------------------------------------------------------------
# Успешному прогону рутинные PNG не нужны: они расходуют время и диск, а при
# чтении агентом — дополнительные токены. При падении Maestro сам сохраняет
# снимок упавшего шага; last_screen.png оставляем как общий снимок финального
# состояния только для неуспешного прогона.
if [[ "$FAILED" -gt 0 ]]; then
  adb -s "$DEVICE" exec-out screencap -p > "$OUT_DIR/last_screen.png" 2>/dev/null
fi
adb -s "$DEVICE" logcat -d -s AndromacsEvent AndromacsPerf AndromacsCount \
  > "$OUT_DIR/diagnostics.logcat" 2>/dev/null

# --- Очистка ------------------------------------------------------------------
if [[ "$KEEP_EMULATOR" == "0" ]]; then
  if [[ "$STARTED_EMULATOR" == "1" ]]; then
    log "Гашу эмулятор…"
    adb -s "$DEVICE" emu kill >/dev/null 2>&1
  fi
  # m-1 (ревью P-007): adb-сервер общий — при шардинге первый завершившийся
  # экземпляр не должен рвать соединение соседнего шарда.
  if (( SHARD_N <= 1 )); then
    adb kill-server >/dev/null 2>&1
  fi
fi

echo
log "Итог: PASS=$PASSED FAIL=$FAILED, артефакты: $OUT_DIR"
[[ "$FAILED" -eq 0 ]] || exit 1
