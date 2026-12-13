#!/usr/bin/env bash
#
# session-watch.sh — наблюдатель гибели основной сессии OpenCode
# (ретро 11–13.12; правило — docs/15 R-HANDOFF, запуск — машинное, AGENTS.md).
#
# Основная сессия может умереть по ошибке провайдера (outcome: failed), оставив
# незакоммичённое дерево, и сама владельцу об этом не сообщит: ntfy-пуш шлёт
# агент в конце хода, а мёртвый ход не кончается (T-386, круг 5: провал в 23:11,
# следующий коммит в 04:58). Скрипт опрашивает локальный сервис OpenCode без
# вызова модели и шлёт один пуш на каждую гибель основной сессии этого
# репозитория.
#
# Использование:
#   session-watch.sh              одно наблюдение (так его запускает launchd)
#   session-watch.sh --status     что видно и что в состоянии; ничего не отправляет
#   session-watch.sh --dry-run    одно наблюдение без отправки: печатает текст пуша,
#                                 состояние не меняет
#   session-watch.sh --test-push  проверка канала одним тестовым пушем
#   session-watch.sh --install | --uninstall | --is-installed
#                                 LaunchAgent local.andromacs.session-watch (раз в 5 минут)
#
# Правила наблюдения:
#   - в API ходим, только если сервис уже запущен: `opencode service status`
#     печатает URL запущенного сервиса и «stopped» (с кодом 0!) для
#     остановленного; `opencode api` при остановленном сервисе пытается его
#     ПОДНЯТЬ (проверено на opencode 2.5.1) — наблюдатель сервис не запускает;
#   - гибель — основная сессия (без parentID) этого репозитория с
#     outcome = failed, ход не идёт (idle не раньше busy); interrupted —
#     остановка рукой, не гибель;
#   - один пуш на (сессия, момент гибели); пока пуш не принят, попытка
#     повторяется на следующем запуске;
#   - первый запуск — базовая линия: уже умершие сессии запоминаются без пуша;
#   - список сессий идёт страницами по 100; глубже первой страницы скрипт идёт,
#     только догоняя после простоя (вся страница обновлялась позже прошлого
#     наблюдения), не больше 5 страниц за запуск.
#
# Каталог состояния и журнала: ~/.config/opencode/session-watch/ (машинное).
# Для тестов: SESSION_WATCH_STATE_DIR, SESSION_WATCH_INPUT (файл с готовым
# ответом /api/session — тогда сервис не опрашивается), SESSION_WATCH_NTFY.

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LABEL="local.andromacs.session-watch"
INTERVAL=300
PAGE=100

STATE_DIR="${SESSION_WATCH_STATE_DIR:-${HOME:-}/.config/opencode/session-watch}"
STATE_FILE="$STATE_DIR/state"
LOG_FILE="$STATE_DIR/watch.log"
NTFY="${SESSION_WATCH_NTFY:-${HOME:-}/.config/opencode/ntfy-attn.sh}"
PLIST="${HOME:-}/Library/LaunchAgents/$LABEL.plist"

# Состояние — текстовый файл: «last_check <ms>» и по строке «notified <id> <ms>».
BASELINE=1
SINCE=""
NOTIFIED=""

log() {
  # $1 — строка; журнал подрезается до 2000 строк, если вырос больше 1 МБ.
  mkdir -p "$STATE_DIR" 2>/dev/null || return 0
  printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$1" >> "$LOG_FILE" 2>/dev/null || return 0
  if [[ "$(wc -c < "$LOG_FILE" | tr -d ' ')" -gt 1048576 ]]; then
    tail -n 2000 "$LOG_FILE" > "$LOG_FILE.trim" 2>/dev/null && mv "$LOG_FILE.trim" "$LOG_FILE"
  fi
}

find_opencode() {
  # Путь к исполняемому файлу opencode либо пусто.
  local candidate
  for candidate in "${OPENCODE_BIN:-}" /opt/homebrew/bin/opencode /usr/local/bin/opencode \
                   "${HOME:-}/.opencode/bin/opencode" "${HOME:-}/.local/bin/opencode" \
                   "$(command -v opencode 2>/dev/null)"; do
    [[ -n "$candidate" && -x "$candidate" ]] && { printf '%s\n' "$candidate"; return 0; }
  done
  return 1
}

xml_escape() {
  # $1 — строка для текста plist.
  local s="$1"
  s="${s//&/&amp;}"; s="${s//</&lt;}"; s="${s//>/&gt;}"
  printf '%s' "$s"
}

service_url() {
  # URL запущенного сервиса, «stopped» для остановленного, пусто — нет ответа.
  "$OPENCODE" service status 2>/dev/null | tr -d '[:space:]'
}

now_ms() { python3 -c 'import time; print(int(time.time() * 1000))'; }

fmt_ms() {
  # $1 — время в мс; пусто для пустого ввода.
  [[ -n "${1:-}" ]] || { printf -- '—'; return 0; }
  python3 -c 'import sys, time; print(time.strftime("%Y-%m-%d %H:%M:%S", time.localtime(int(sys.argv[1]) / 1000)))' "$1"
}

load_state() {
  BASELINE=1; SINCE=""; NOTIFIED=""
  [[ -f "$STATE_FILE" ]] || return 0
  BASELINE=0
  local kind a b
  while read -r kind a b; do
    case "$kind" in
      last_check) SINCE="$a" ;;
      notified) NOTIFIED="${NOTIFIED}notified $a $b"$'\n' ;;
    esac
  done < "$STATE_FILE"
}

was_notified() {
  # $1 — id сессии, $2 — момент гибели (ms); код 0, если пуш по нему уже был.
  [[ -n "$NOTIFIED" ]] && printf '%s' "$NOTIFIED" | grep -Fqx "notified $1 $2"
}

save_state() {
  # $1 — момент наблюдения (ms); состояние заменяется целиком.
  mkdir -p "$STATE_DIR" || return 1
  {
    printf 'last_check %s\n' "$1"
    printf '%s' "$NOTIFIED"
  } > "$STATE_FILE.tmp" && mv "$STATE_FILE.tmp" "$STATE_FILE"
}

# Код разбора — в -c: stdin остаётся за ответом /api/session.
DECIDE_PY=''
read -r -d '' DECIDE_PY <<'PY' || true
import json
import subprocess
import sys

since, root, page, opencode = sys.argv[1], sys.argv[2].rstrip('/'), int(sys.argv[3]), sys.argv[4]
MAX_PAGES = 5


def ms(value):
    try:
        return int(value or 0)
    except (TypeError, ValueError):
        return 0


def deaths(doc):
    # (сессии страницы, гибели среди них) — по правилам наблюдения из шапки.
    items = doc.get('data', doc) if isinstance(doc, dict) else doc
    found = []
    for s in items:
        if s.get('parentID'):
            continue                     # дочерняя сессия субагента (reviewer/explore/architect)
        location = s.get('location')
        directory = (location.get('directory') or '').rstrip('/') if isinstance(location, dict) else ''
        if directory != root and not directory.startswith(root + '/'):
            continue                     # другой проект
        if s.get('outcome') != 'failed':
            continue
        time_ = s.get('time') or {}
        if ms(time_.get('busy')) > ms(time_.get('idle')):
            continue                     # в сессии снова идёт ход — она жива
        found.append((ms(time_.get('updated')), s.get('id') or '',
                      ' '.join((s.get('title') or '').split())[:60]))   # одна строка без табуляций
    return items, found


doc = json.load(sys.stdin)
found, scanned, pages = [], 0, 1
while True:
    items, page_deaths = deaths(doc)
    scanned += len(items)
    found += page_deaths
    cursor = doc.get('cursor', {}).get('next') if isinstance(doc, dict) else None
    oldest = min([ms(s.get('time', {}).get('updated')) for s in items] or [0])
    # Глубже — только пока наблюдатель догоняет: вся страница обновлялась после
    # прошлого наблюдения. Обычно хватает первой страницы.
    if not (opencode and since and cursor and len(items) >= page and pages < MAX_PAGES
            and oldest >= int(since)):
        break
    result = subprocess.run([opencode, 'api', 'get', '/api/session?limit=%d&cursor=%s' % (page, cursor)],
                            capture_output=True, text=True)
    try:
        doc = json.loads(result.stdout) if result.returncode == 0 and result.stdout.strip() else None
    except ValueError:
        doc = None
    if not isinstance(doc, dict):
        break                           # следующая страница недоступна — работаем с просмотренным
    pages += 1

for updated, sid, title in sorted(set(found)):
    print('NOTIFY\t%s\t%d\t%s' % (sid, updated, title))
print('SCANNED\t%d\t%d' % (scanned, pages))
PY

decide() {
  # stdin — первая страница /api/session; $1 — момент прошлого наблюдения (ms),
  # $2 — opencode для следующих страниц (пусто — дальше первой не ходить).
  # stdout — по строке на гибель «NOTIFY<tab>id<tab>ms<tab>title» и итог
  # «SCANNED<tab>сессий<tab>страниц».
  python3 -c "$DECIDE_PY" "$1" "$REPO_ROOT" "$PAGE" "$2"
}

death_reason() {
  # $1 — id сессии; тип ошибки из последнего сообщения сессии либо пусто.
  local messages
  messages="$("$OPENCODE" api get "/api/session/$1/message?limit=1" 2>/dev/null)" || return 0
  printf '%s' "$messages" | python3 -c '
import json, sys
try:
    doc = json.load(sys.stdin)
    items = doc.get("data") if isinstance(doc, dict) else doc
    error = (items[0].get("error") or {}) if items else {}
    sys.stdout.write((error.get("type") or "") + "\n")
except Exception:
    sys.stdout.write("\n")
' 2>/dev/null
}

push_text() {
  # $1 — причина, $2 — заголовок сессии, $3 — число незакоммиченных файлов.
  local tree
  if [[ "$3" == "0" ]]; then tree="дерево чистое"; else tree="незакоммичено файлов: $3"; fi
  printf 'сессия умерла%s: «%s»; %s — продолжить по HANDOFF' "${1:+ ($1)}" "$2" "$tree"
}

observe() {
  # $1 — 1 для dry-run: ничего не отправлять и состояние не менять. Код 0, если
  # наблюдение состоялось или сервис штатно не запущен.
  local dry="$1" json url now plan line tag sid updated title reason dirty msg paging
  local sids=() stamps=() titles=() i total=0 known=0 sent=0
  local scanned=0 pages=0
  mkdir -p "$STATE_DIR" 2>/dev/null || { echo "сбой: не создать $STATE_DIR" >&2; return 1; }
  if [[ -n "${SESSION_WATCH_INPUT:-}" ]]; then
    json="$(cat "$SESSION_WATCH_INPUT")" || { log "сбой: не читается $SESSION_WATCH_INPUT"; return 1; }
  else
    url="$(service_url)"
    case "$url" in
      http://*|https://*) ;;
      *) log "пропуск: сервис не запущен (${url:-нет ответа})"; echo "сервис: не запущен — пропуск"; return 0 ;;
    esac
    json="$("$OPENCODE" api get "/api/session?limit=$PAGE" 2>>"$LOG_FILE")" \
      || { log "сбой: /api/session"; echo "сбой: /api/session"; return 1; }
  fi
  # Момент наблюдения берётся ДО запроса: гибель в ходе запроса увидит следующий запуск.
  now="$(now_ms)" || return 1
  load_state
  paging="$OPENCODE"                     # с готовым входом (тест) дальше первой страницы не ходим
  [[ -n "${SESSION_WATCH_INPUT:-}" ]] && paging=""
  plan="$(decide "$SINCE" "$paging" <<< "$json")" \
    || { log "сбой: разбор списка сессий"; echo "сбой: разбор списка сессий"; return 1; }
  while IFS=$'\t' read -r tag sid updated title; do
    if [[ "$tag" == "NOTIFY" ]]; then
      sids+=("$sid"); stamps+=("$updated"); titles+=("$title")
    elif [[ "$tag" == "SCANNED" ]]; then
      scanned="$sid"; pages="$updated"
    fi
  done <<< "$plan"
  total=${#sids[@]}
  for ((i = 0; i < total; i++)); do
    sid="${sids[$i]}"; updated="${stamps[$i]}"; title="${titles[$i]}"
    was_notified "$sid" "$updated" && continue
    if [[ "$BASELINE" == 1 ]]; then
      NOTIFIED="${NOTIFIED}notified $sid $updated"$'\n'
      known=$((known + 1))
      continue
    fi
    reason=""
    [[ -z "${SESSION_WATCH_INPUT:-}" ]] && reason="$(death_reason "$sid")"
    dirty="$(git -C "$REPO_ROOT" status --porcelain 2>/dev/null | wc -l | tr -d ' ')"
    msg="$(push_text "$reason" "$title" "$dirty")"
    if [[ "$dry" == 1 ]]; then
      echo "ПУШ (без отправки): $msg"
      sent=$((sent + 1))
      continue
    fi
    if [[ -f "$NTFY" ]]; then
      if bash "$NTFY" "$msg" >> "$LOG_FILE" 2>&1; then
        sent=$((sent + 1))
        log "пуш отправлен: сессия $sid, момент $updated, причина ${reason:-неизвестна}"
      else
        log "пуш НЕ принят: сессия $sid — повтор на следующем запуске"
        continue
      fi
    else
      log "ntfy-скрипт не найден ($NTFY): гибель $sid записана только в журнал"
    fi
    NOTIFIED="${NOTIFIED}notified $sid $updated"$'\n'
  done
  if [[ "$dry" == 1 ]]; then
    echo "режим без отправки: базовая линия=$BASELINE, прошлый момент $(fmt_ms "$SINCE");"
    echo "  просмотрено сессий: $scanned (страниц: $pages), гибелей: $total,"
    echo "  пушей было бы: $sent, уже в состоянии: $(notified_count)"
    return 0
  fi
  save_state "$now" || { log "сбой: не записать $STATE_FILE"; echo "сбой: не записать состояние"; return 1; }
  log "ok: сессий $scanned (страниц: $pages), гибелей: $total (без пуша: $known, пушей: $sent)"
  return 0
}

notified_count() { printf '%s' "$NOTIFIED" | grep -c '^notified ' || true; }

show_status() {
  local service="не опрашивается (SESSION_WATCH_INPUT)"
  if [[ -z "${SESSION_WATCH_INPUT:-}" ]]; then service="$(service_url)"; fi
  echo "репозиторий: $REPO_ROOT"
  echo "opencode: ${OPENCODE:-не найден}"
  echo "сервис: $service"
  if is_installed; then echo "LaunchAgent $LABEL: установлен"; else echo "LaunchAgent $LABEL: не установлен"; fi
  load_state
  echo "состояние: $STATE_FILE — базовая линия=$BASELINE, прошлый момент $(fmt_ms "$SINCE"), гибелей в состоянии: $(notified_count)"
  echo "каталог состояния: $STATE_DIR; ntfy: $NTFY"
  observe 1
}

test_push() {
  local msg="тест наблюдателя сессий: канал работает ($(basename "$REPO_ROOT"))"
  if [[ ! -f "$NTFY" ]]; then echo "ntfy-скрипт не найден: $NTFY" >&2; return 1; fi
  if bash "$NTFY" "$msg"; then echo "тестовый пуш отправлен"; else echo "тестовый пуш НЕ отправлен" >&2; return 1; fi
}

is_installed() { launchctl print "gui/$(id -u)/$LABEL" >/dev/null 2>&1; }

install_launchd() {
  local bin dir uid
  bin="$(find_opencode)" || { echo "opencode не найден — LaunchAgent не установлен" >&2; return 1; }
  dir="$(dirname "$bin")"
  uid="$(id -u)"
  mkdir -p "$STATE_DIR" "$(dirname "$PLIST")" || return 1
  cat > "$PLIST" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>Label</key><string>$LABEL</string>
    <key>ProgramArguments</key>
    <array>
        <string>/bin/bash</string>
        <string>$(xml_escape "$REPO_ROOT/scripts/session-watch.sh")</string>
    </array>
    <key>EnvironmentVariables</key>
    <dict>
        <key>PATH</key><string>$dir:/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin</string>
    </dict>
    <key>StartInterval</key><integer>$INTERVAL</integer>
    <key>RunAtLoad</key><true/>
    <key>ProcessType</key><string>Background</string>
    <key>Nice</key><integer>5</integer>
    <key>StandardOutPath</key><string>$(xml_escape "$STATE_DIR/launchd.log")</string>
    <key>StandardErrorPath</key><string>$(xml_escape "$STATE_DIR/launchd.log")</string>
</dict>
</plist>
PLIST
  launchctl bootout "gui/$uid/$LABEL" 2>/dev/null
  launchctl bootstrap "gui/$uid" "$PLIST" || { echo "launchctl bootstrap не удался" >&2; return 1; }
  launchctl kickstart "gui/$uid/$LABEL" || { echo "LaunchAgent загружен, но первый запуск не удался" >&2; return 1; }
  echo "LaunchAgent $LABEL установлен и запущен: раз в $INTERVAL с, журнал $LOG_FILE"
}

uninstall_launchd() {
  local uid
  uid="$(id -u)"
  launchctl bootout "gui/$uid/$LABEL" 2>/dev/null
  rm -f "$PLIST"
  echo "LaunchAgent $LABEL удалён; каталог состояния $STATE_DIR сохранён"
}

MODE="once"
DRY=0
for arg in "$@"; do
  case "$arg" in
    --once) MODE="once" ;;
    --status) MODE="status" ;;
    --dry-run) DRY=1 ;;
    --test-push) MODE="test-push" ;;
    --install) MODE="install" ;;
    --uninstall) MODE="uninstall" ;;
    --is-installed) MODE="is-installed" ;;
    -h|--help) sed -n '2,/^set -uo pipefail$/p' "${BASH_SOURCE[0]}" | sed '$d' | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) echo "неизвестный аргумент: $arg (--help — использование)" >&2; exit 2 ;;
  esac
done

OPENCODE="$(find_opencode || true)"
if [[ -z "$OPENCODE" && "$MODE" != "install" && "$MODE" != "uninstall" && "$MODE" != "is-installed" \
      && -z "${SESSION_WATCH_INPUT:-}" && "$MODE" != "test-push" ]]; then
  echo "opencode не найден: наблюдение невозможно" >&2
  exit 1
fi

case "$MODE" in
  once) observe "$DRY" ;;
  status) show_status ;;
  test-push) test_push ;;
  install) install_launchd ;;
  uninstall) uninstall_launchd ;;
  is-installed)
    if is_installed; then echo "LaunchAgent $LABEL: установлен"; else echo "LaunchAgent $LABEL: не установлен"; exit 1; fi ;;
esac
