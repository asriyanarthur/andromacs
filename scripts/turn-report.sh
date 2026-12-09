#!/usr/bin/env bash
# =============================================================================
# scripts/turn-report.sh — отчёт о ходе (docs/15, «Режимы разработки» п.9;
# формат — решения владельца 2026-12-09).
#
# Один ход = один запрос владельца и все шаги агента до финального ответа.
# Колонки: ход | модель | токены in/out/reas | длительность | конец.
# Кэш-токены и цена не выводятся. Строки — по моделям и по подзадачам
# (сессии-потомки: ревью, разведка). Модель берётся из каждого шага, а не из
# строки сессии: в ходе модель может переключиться.
#
# Запуск:
#   scripts/turn-report.sh                 # только ПОСЛЕДНИЙ ход (по умолчанию)
#   scripts/turn-report.sh 9=метка        # своя метка хода: <номер хода>=<метка>
#   scripts/turn-report.sh --all          # все ходы текущей сессии
#   scripts/turn-report.sh --history [--since ГГГГ-ММ-ДД] [--csv]
#                                          # вся история проекта (для анализа
#                                          # оптимизаций флоу)
#   SESSION=ses_… scripts/turn-report.sh  # другая сессия
#
# Источник — только чтение opencode.db: session_message (шаги) и session_v2
# (подзадачи — сессии с parent_id). Отдельного хранения истории нет: она
# живёт, пока живы сессии в базе. `opencode api get
# /api/experimental/session/stats` для таблицы не подходит: агрегирует окно
# времени и подмешивает соседние сессии.
#
# Числа текущего (незавершённого) хода — по последнему завершённому шагу:
# токены финального текста ответа в таблицу не попадают.
# =============================================================================
set -uo pipefail

DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$DIR/.." && pwd)"
DB="${OPENCODE_DB:-$HOME/.local/share/opencode/opencode.db}"
SESSION="${SESSION:-${OPENCODE_SESSION_ID:-}}"

MODE="last"
SINCE=""
CSV=0
LABELS=()
while [[ $# -gt 0 ]]; do
  case "$1" in
    --all) MODE="all"; shift ;;
    --history) MODE="history"; shift ;;
    --csv) CSV=1; shift ;;
    --since)
      if [[ $# -lt 2 || -z "$2" ]]; then
        echo "turn-report: --since требует дату: --since ГГГГ-ММ-ДД" >&2
        exit 2
      fi
      SINCE="$2"; shift 2 ;;
    --since=*) SINCE="${1#--since=}"; shift ;;
    -*) echo "turn-report: неизвестный аргумент $1" >&2; exit 2 ;;
    *) LABELS+=("$1"); shift ;;
  esac
done

if [[ "$MODE" != "history" && -z "$SESSION" ]]; then
  echo "turn-report: нет OPENCODE_SESSION_ID (запуск вне сессии opencode?)" >&2
  exit 2
fi
if [[ ! -f "$DB" ]]; then
  echo "turn-report: нет базы $DB" >&2
  exit 2
fi

python3 - "$DB" "$SESSION" "$REPO_ROOT" "$MODE" "$SINCE" "$CSV" "${LABELS[@]+"${LABELS[@]}"}" <<'PY'
import datetime
import json
import re
import sqlite3
import sys

db, session, repo_root, mode, since, csv_flag, *label_args = sys.argv[1:]
csv_flag = csv_flag == "1"
labels = {}
for arg in label_args:
    if "=" in arg:
        k, v = arg.split("=", 1)
        labels[k] = v

con = sqlite3.connect(f"file:{db}?mode=ro", uri=True)


def short_model(provider, model_id, variant):
    """Короткое имя по docs/15 п.9: без провайдера; вариант — если не default."""
    name = (model_id or "?").split("/")[-1]
    m = re.match(r"glm-(\d+)\.(\d+)", name)
    if m:
        short = f"glm{m[1]}.{m[2]}"
    elif re.match(r"qwen(\d+)-max$", name):
        short = "qwen" + re.search(r"qwen(\d+)", name)[1] + "max"
    elif name.startswith("deepseek-v4.1-flash"):
        short = "dsflash"
    elif name.startswith("deepseek-v4-pro"):
        short = "dsv4pro"
    else:
        short = re.sub(r"[^a-z0-9]+", "", name.lower())[:14]
    if variant and variant != "default":
        short += "#" + variant
    return short


def load_turns(sid):
    """Ходы сессии: шаги по моделям + подзадачи (сессии-потомки)."""
    turns = []
    for typ, created, data in con.execute(
        "SELECT type, time_created, data FROM session_message "
        "WHERE session_id = ? ORDER BY seq",
        (sid,),
    ):
        d = json.loads(data)
        if typ == "user":
            turns.append({"start": created, "end": None, "text": d.get("text") or "", "models": {}, "order": [], "sub": []})
            continue
        if typ != "assistant" or not turns:
            continue
        t = turns[-1]
        tok = d.get("tokens") or {}
        m = d.get("model") or {}
        key = (m.get("providerID") or "?", m.get("id") or "?", m.get("variant") or "default")
        row = t["models"].get(key)
        if row is None:
            row = t["models"][key] = {"in": 0, "out": 0, "reas": 0, "first": created, "last": None}
            t["order"].append(key)
        row["in"] += tok.get("input") or 0
        row["out"] += tok.get("output") or 0
        row["reas"] += tok.get("reasoning") or 0
        completed = (d.get("time") or {}).get("completed")
        if completed:
            row["last"] = max(row["last"] or 0, completed)
            t["end"] = max(t["end"] or 0, completed)

    for title, agent, model, created, updated, tin, tout, treas in con.execute(
        "SELECT title, agent, model, time_created, time_updated, "
        "tokens_input, tokens_output, tokens_reasoning FROM session_v2 "
        "WHERE parent_id = ? ORDER BY time_created",
        (sid,),
    ):
        owner = None
        for t in turns:
            if t["start"] <= created:
                owner = t
        if owner is None:
            continue
        try:
            m = json.loads(model) if model else {}
        except ValueError:
            m = {}
        owner["sub"].append(
            {
                "title": title or agent or "подзадача",
                "model": short_model(m.get("providerID"), m.get("id"), m.get("variant")),
                "in": tin or 0,
                "out": tout or 0,
                "reas": treas or 0,
                "start": created,
                "end": updated,
            }
        )
    return turns


def fmt_tokens(i, o, r):
    def k(v):
        return f"{v / 1000:.1f}k" if v >= 1000 else str(v)

    return f"{k(i)}/{k(o)}/{k(r)}"


def fmt_dur(ms):
    s = int(round(ms / 1000))
    h, rem = divmod(s, 3600)
    m, sec = divmod(rem, 60)
    if h:
        return f"{h} ч {m:02d} м"
    if m:
        return f"{m} м {sec:02d} с"
    return f"{s} с"


def fmt_end(ms, with_date):
    return datetime.datetime.fromtimestamp(ms / 1000).strftime("%d.%m %H:%M" if with_date else "%H:%M")


def auto_label(text):
    line = re.sub(r"\s+", " ", text).strip()
    line = re.sub(r"^(\d+[.)]|[-*])\s*", "", line)
    line = re.sub(r"[|`*]", "", line)
    return line if len(line) <= 16 else line[:15].rstrip() + "…"


def turn_rows(turn, label):
    """Строки хода: по одной на модель, затем по одной на подзадачу."""
    for i, key in enumerate(turn["order"]):
        r = turn["models"][key]
        start = turn["start"] if i == 0 else r["first"]
        end = r["last"]
        yield "main", label, short_model(*key), r["in"], r["out"], r["reas"], start, end
    for s in turn["sub"]:
        title = s["title"] if len(s["title"]) <= 18 else s["title"][:17].rstrip() + "…"
        yield "sub", "· " + title, s["model"], s["in"], s["out"], s["reas"], s["start"], s["end"]


def emit(rows, with_date, number=None):
    if csv_flag:
        print("сессия\tход\tвид\tметка\tмодель\tстарт\tконец\tin\tout\treas\tдлительность_с")
    else:
        print("|ход|модель|токены in/out/reas|длительность|конец|")
        print("|---|---|---|---|---|")
    for sid, n, kind, label, model, i, o, r, start, end in rows:
        if end is None or end < start:
            dur, dur_s, end_s = "—", "", "—"
        else:
            dur, dur_s = fmt_dur(end - start), str(int(round((end - start) / 1000)))
            end_s = fmt_end(end, with_date)
        name = f"{n} {label}" if n is not None else label
        if csv_flag:
            start_s = fmt_end(start, True) if end is not None else ""
            print("\t".join([sid, str(n or ""), kind, label, model, start_s, end_s, str(i), str(o), str(r), dur_s]))
        else:
            print(f"|{name}|{model}|{fmt_tokens(i, o, r)}|{dur}|{end_s}|")


if mode == "history":
    since_ms = 0
    if since:
        since_ms = int(datetime.datetime.strptime(since, "%Y-%m-%d").timestamp() * 1000)
    rows = []
    for sid, in con.execute(
        "SELECT id FROM session_v2 WHERE directory = ? AND parent_id IS NULL ORDER BY time_created",
        (repo_root,),
    ):
        turns = load_turns(sid)
        for n, t in enumerate(turns, 1):
            if t["end"] is None or t["end"] < since_ms:
                continue
            rows.extend((sid, n) + r for r in turn_rows(t, auto_label(t["text"])))
    rows.sort(key=lambda row: row[9] or row[8])
    emit(rows, with_date=True)
else:
    turns = load_turns(session)
    picked = turns if mode == "all" else turns[-1:]
    first = len(turns) - len(picked) + 1
    rows = []
    for n, t in enumerate(picked, first):
        label = labels.get(str(n)) or auto_label(t["text"])
        rows.extend((session, n) + r for r in turn_rows(t, label))
    emit(rows, with_date=(mode == "all"))
PY
