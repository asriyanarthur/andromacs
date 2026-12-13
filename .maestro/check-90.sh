#!/usr/bin/env bash
# =============================================================================
# Пост-проверки флоу .maestro/90_editor_large_typing.yaml (T-161 §7.3).
#
# Вызывается из run.sh после прогона флоу 90 (и при `--only 90`), устройство
# уже подключено. Проверяет обещания S-029 на живом устройстве:
#   1. файл на устройстве отличается от исходной фикстуры ТОЛЬКО маркером
#      (размер + побайтовое сравнение префикса и хвоста), дубликата нет;
#   2. crash-буфер logcat без TransactionTooLargeException / FATAL для app;
#   3. `dumpsys activity lastanr` не упоминает пакет (старая запись, не
#      изменившаяся с начала прогона — снимок run.sh `lastanr.before` — не
#      красит гейт);
#   4. процесс жив (pidof);
#   5. в журнале есть perf.editor.window и ui.editor.save.
# Каждая проверка печатает PASS/FAIL; exit 1, если есть хоть один FAIL.
#
# Аргументы: <device> [seed_dir] [out_dir]; без out_dir артефакты — в
# build/check-90/ репозитория (каталог игнорируется git).
# Информационная строка PSS (не PASS/FAIL) — для отчёта гейта.
#
# Рутинных скриншотов не делает (правило T-116).
# =============================================================================
set -uo pipefail

DEVICE="${1:?не передан device (adb -s)}"
SEED_DIR="${2:-org-e2e}"

DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$DIR/.." && pwd)"
# Без третьего аргумента артефакты кладутся в build/ (игнорируется git), а не в
# текущий каталог: standalone-запуск из корня репозитория оставлял там
# незакоммиченные check-90.anr.after / check-90.logcat / large-edit.pulled.org.
OUT_DIR="${3:-$REPO_ROOT/build/check-90}"
mkdir -p "$OUT_DIR" || {
  echo "[check-90] FAIL не создать каталог артефактов $OUT_DIR" >&2
  exit 1
}

APP_ID="com.example.andromacs"
MARKER="T161-MARKER-LARGE-E2E"
MARKER_LEN=${#MARKER}

ORIG="$REPO_ROOT/test-fixtures/org/large-400k.org"
DEV_FILE="/sdcard/Documents/$SEED_DIR/large-edit.org"
PULLED="$OUT_DIR/large-edit.pulled.org"

FAILED=0
pass() { printf '\033[1;32m[check-90]\033[0m PASS %s\n' "$*"; }
bad()  { printf '\033[1;31m[check-90]\033[0m FAIL %s\n' "$*"; FAILED=$((FAILED + 1)); }
info() { printf '\033[1;34m[check-90]\033[0m %s\n' "$*"; }
info "артефакты: $OUT_DIR"

# --- 0. Исходник на хосте -----------------------------------------------------
if [[ ! -f "$ORIG" ]]; then
  bad "нет исходной фикстуры $ORIG"
  printf '\n[check-90] FAIL=%d\n' "$FAILED"
  exit 1
fi
ORIG_SIZE=$(wc -c < "$ORIG" | tr -d ' ')

# --- 1. Файл на устройстве -----------------------------------------------------
if adb -s "$DEVICE" pull "$DEV_FILE" "$PULLED" > "$OUT_DIR/check-90.pull.log" 2>&1; then
  pass "large-edit.org получен с устройства"
else
  bad "не удалось забрать $DEV_FILE (см. $OUT_DIR/check-90.pull.log)"
  printf '\n[check-90] FAIL=%d\n' "$FAILED"
  exit 1
fi

# Дубликат «large-edit (1).org» — провайдер DocumentsUI не заменил документ.
if adb -s "$DEVICE" shell ls "/sdcard/Documents/$SEED_DIR/" 2>/dev/null \
     | tr -d '\r' | grep -qx "large-edit (1).org"; then
  bad "появился дубликат «large-edit (1).org» — сохранение не заменило исходный файл"
else
  pass "дубликата «large-edit (1).org» нет"
fi

# Размер: ровно исходник + маркер.
DEV_SIZE=$(wc -c < "$PULLED" | tr -d ' ')
if [[ "$DEV_SIZE" -eq $((ORIG_SIZE + MARKER_LEN)) ]]; then
  pass "размер файла = исходный + маркер ($ORIG_SIZE + $MARKER_LEN = $DEV_SIZE Б)"
else
  bad "размер файла $DEV_SIZE Б, ожидался $((ORIG_SIZE + MARKER_LEN)) Б (исходник $ORIG_SIZE + маркер $MARKER_LEN)"
fi

# Маркер встречается ровно один раз.
MARKER_COUNT=$(LC_ALL=C grep -abo -- "$MARKER" "$PULLED" 2>/dev/null | wc -l | tr -d ' ')
MARKER_OFFSET=$(LC_ALL=C grep -abo -- "$MARKER" "$PULLED" 2>/dev/null | head -n1 | cut -d: -f1)
if [[ "$MARKER_COUNT" == "1" ]]; then
  pass "маркер найден ровно один раз (offset=$MARKER_OFFSET)"
else
  bad "маркер найден $MARKER_COUNT раз (ожидался 1)"
fi

# Побайтово: префикс до маркера и хвост после него совпадают с исходником.
if [[ "$MARKER_COUNT" == "1" && -n "$MARKER_OFFSET" ]]; then
  if head -c "$MARKER_OFFSET" "$PULLED" | cmp -s - <(head -c "$MARKER_OFFSET" "$ORIG") &&
     tail -c +$((MARKER_OFFSET + MARKER_LEN + 1)) "$PULLED" \
       | cmp -s - <(tail -c +$((MARKER_OFFSET + 1)) "$ORIG"); then
    pass "файл отличается от исходного только маркером (байт-в-байт)"
  else
    bad "содержимое вне маркера отличается от исходного (байт-в-байт)"
  fi
else
  bad "побайтовая сверка невозможна: маркер не найден однозначно"
fi

# --- 2. Crash-буфер ------------------------------------------------------------
adb -s "$DEVICE" logcat -d -b crash > "$OUT_DIR/check-90.crash.log" 2>/dev/null
CRASH="$(cat "$OUT_DIR/check-90.crash.log")"
if printf '%s' "$CRASH" | grep -q "TransactionTooLargeException"; then
  bad "в crash-буфере TransactionTooLargeException"
elif printf '%s' "$CRASH" | grep -q "FATAL EXCEPTION" &&
     printf '%s' "$CRASH" | grep -q "$APP_ID"; then
  bad "в crash-буфере FATAL EXCEPTION для $APP_ID"
else
  pass "crash-буфер без TransactionTooLargeException/FATAL для $APP_ID"
fi

# --- 3. Последний ANR ----------------------------------------------------------
ANR_FILE="$OUT_DIR/check-90.anr.after"
adb -s "$DEVICE" shell dumpsys activity lastanr 2>/dev/null | tr -d '\r' > "$ANR_FILE"
ANR="$(cat "$ANR_FILE")"
if printf '%s' "$ANR" | grep -q "$APP_ID"; then
  # Запись lastanr переживает прогоны: старый ANR не должен красить гейт.
  if [[ -f "$OUT_DIR/lastanr.before" ]] && cmp -s "$OUT_DIR/lastanr.before" "$ANR_FILE"; then
    pass "dumpsys activity lastanr упоминает $APP_ID, но запись не менялась с начала прогона (старый ANR)"
  else
    bad "dumpsys activity lastanr упоминает $APP_ID (см. $ANR_FILE)"
  fi
else
  pass "dumpsys activity lastanr не упоминает $APP_ID"
fi

# --- 4. Процесс жив ------------------------------------------------------------
PID="$(adb -s "$DEVICE" shell pidof "$APP_ID" 2>/dev/null | tr -d '\r')"
if [[ -n "$PID" ]]; then
  pass "процесс $APP_ID жив (pid=$PID)"
else
  bad "процесс $APP_ID не найден (pidof пуст)"
fi

# --- 5. Журнал -----------------------------------------------------------------
# Источник — снапшот $OUT_DIR/flow90.logcat, снятый run.sh сразу после флоу 90
# (T-187): читаемое окно logcat обрезается на старте каждого следующего флоу,
# поэтому живой `logcat -d` после сьюта событий 90 не содержит. Fallback на
# живой logcat — ручной запуск check-90.sh без run.sh (снапшота нет).
SNAPSHOT="$OUT_DIR/flow90.logcat"
if [[ -s "$SNAPSHOT" ]]; then
  JOURNAL="$SNAPSHOT"
  JOURNAL_SRC="snapshot"
else
  JOURNAL="$OUT_DIR/check-90.logcat"
  adb -s "$DEVICE" logcat -d -s AndromacsEvent AndromacsPerf AndromacsCount \
    > "$JOURNAL" 2>/dev/null
  JOURNAL_SRC="live"
fi
info "журнал: источник $JOURNAL_SRC ($JOURNAL)"
if grep -q "perf.editor.window" "$JOURNAL"; then
  pass "в журнале есть perf.editor.window"
else
  bad "в журнале нет perf.editor.window"
fi
if grep -q "ui.editor.save" "$JOURNAL"; then
  pass "в журнале есть ui.editor.save"
else
  bad "в журнале нет ui.editor.save"
fi

# --- Информационно: PSS редактора ---------------------------------------------
PSS_LINE="$(adb -s "$DEVICE" shell dumpsys meminfo "$APP_ID" 2>/dev/null \
  | tr -d '\r' | grep -E "TOTAL PSS|TOTAL:" | head -n1)"
[[ -n "$PSS_LINE" ]] && info "PSS (для отчёта гейта, не PASS/FAIL): $PSS_LINE"

printf '\n[check-90] FAIL=%d\n' "$FAILED"
[[ "$FAILED" -eq 0 ]]
