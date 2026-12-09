#!/usr/bin/env bash
# =============================================================================
# scripts/turn-report.sh — таблица ходов текущей сессии (docs/15, «Режимы
# разработки» п.9; формат — решение владельца 2026-12-09).
#
# Один ход = один запрос владельца и все шаги агента до финального ответа.
# Колонки ровно четыре: ход | токены in/out/reas | длительность | конец.
# Кэш-токены и цена не выводятся.
#
# Запуск (из любой сессии opencode — сессия берётся из окружения):
#   scripts/turn-report.sh                  # метки ходов — из текста запроса
#   scripts/turn-report.sh 1=brew 3=токены  # свои метки: <номер хода>=<метка>
#   SESSION=ses_… scripts/turn-report.sh    # другая сессия
#
# Источник — session_message текущей сессии в opencode.db (только чтение).
# `opencode api get /api/experimental/session/stats` для этой таблицы не
# подходит: он агрегирует окно времени и подмешивает соседние сессии
# (проверено 2026-12-09).
#
# Числа текущего (незавершённого) хода — по последнему завершённому шагу:
# токены финального текста ответа в таблицу не попадают.
# =============================================================================
set -uo pipefail

DB="${OPENCODE_DB:-$HOME/.local/share/opencode/opencode.db}"
SESSION="${SESSION:-${OPENCODE_SESSION_ID:-}}"

if [[ -z "$SESSION" ]]; then
  echo "turn-report: нет OPENCODE_SESSION_ID (запуск вне сессии opencode?)" >&2
  exit 2
fi
if [[ ! -f "$DB" ]]; then
  echo "turn-report: нет базы $DB" >&2
  exit 2
fi

python3 - "$DB" "$SESSION" "$@" <<'PY'
import datetime
import json
import re
import sqlite3
import sys

db, session, *label_args = sys.argv[1:]
labels = {}
for arg in label_args:
    if "=" in arg:
        k, v = arg.split("=", 1)
        labels[k] = v

con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)
rows = con.execute(
    "SELECT type, time_created, data FROM session_message "
    "WHERE session_id = ? ORDER BY seq",
    (session,),
).fetchall()

turns = []
for typ, created, data in rows:
    d = json.loads(data)
    if typ == "user":
        turns.append(
            {"start": created, "end": None, "in": 0, "out": 0, "reas": 0, "text": (d.get("text") or "")}
        )
        continue
    if typ != "assistant" or not turns:
        continue
    t = turns[-1]
    tok = d.get("tokens") or {}
    t["in"] += tok.get("input") or 0
    t["out"] += tok.get("output") or 0
    t["reas"] += tok.get("reasoning") or 0
    completed = (d.get("time") or {}).get("completed")
    if completed:
        t["end"] = max(t["end"] or 0, completed)


def fmt_tokens(v):
    return f"{v / 1000:.1f}k" if v >= 1000 else str(v)


def fmt_dur(ms):
    s = int(round(ms / 1000))
    h, rem = divmod(s, 3600)
    m, sec = divmod(rem, 60)
    if h:
        return f"{h} ч {m:02d} м"
    if m:
        return f"{m} м {sec:02d} с"
    return f"{s} с"


def fmt_end(ms):
    return datetime.datetime.fromtimestamp(ms / 1000).strftime("%H:%M")


def default_label(text):
    line = re.sub(r"\s+", " ", text).strip()
    line = re.sub(r"^(\d+[.)]|[-*])\s*", "", line)
    return line if len(line) <= 20 else line[:19].rstrip() + "…"


print("|ход|токены in/out/reas|длительность|конец|")
print("|---|---|---|---|")
for i, t in enumerate(turns, 1):
    name = labels.get(str(i)) or default_label(t["text"])
    tokens = f"{fmt_tokens(t['in'])}/{fmt_tokens(t['out'])}/{fmt_tokens(t['reas'])}"
    if t["end"] is None:
        dur, end = "—", "—"
    else:
        dur, end = fmt_dur(t["end"] - t["start"]), fmt_end(t["end"])
    print(f"|{i} {name}|{tokens}|{dur}|{end}|")
PY
