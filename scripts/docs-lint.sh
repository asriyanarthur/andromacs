#!/usr/bin/env bash
#
# andromacs documentation lint (T-226, гигиена I; docs/15 п.7б).
#
# Дешёвые проверки согласованности документов (без сборки/тестов):
#   1. битые относительные md-ссылки (docs/ + CHANGELOG.md);
#   2. STATE.md ≤ 80 строк и таблица milestone ≤ 5 последних (docs/15 п.7a,
#      ред. T-296); HANDOFF.md ≤ 150 строк — только точка возобновления
#      (docs/15 R-HANDOFF, ретро 11–13.12);
#   3. деплой-факты (коммиты/sha из реестра) не копируются в живые документы
#      (STATE/BACKLOG/спеки/CHANGELOG/docs 00–14) — только ссылки;
#   4. все spec-локальные OQ-Sxxx есть в реестре OPEN-QUESTIONS.md;
#   5. в живых документах нет ссылок на правила делегирования по номерам
#      (только R-ID; исторические task-файлы не проверяются);
#   6. BACKLOG.md без done-строк в таблицах (T-296: закрытое — в архиве).
#
# Скрипт никогда не фальсифицирует успех: проваленные проверки дают exit 1.
# Входит в scripts/check.sh (T-396/ADR-0028: локальный pre-push и CI
# проверяют одно и то же); дополнительно — pre-commit при правках docs/.
#
# Usage: ./scripts/docs-lint.sh

set -uo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$REPO_ROOT" || exit 1

STATUS=0
FAILED_STEPS=()
SKIPPED_STEPS=()

step_ok()   { echo "[ OK ] $1"; }
step_fail() { echo "[FAIL] $1"; FAILED_STEPS+=("$1"); STATUS=1; }
step_skip() { echo "[SKIP] $1"; SKIPPED_STEPS+=("$1"); }

echo "== andromacs docs-lint =="

# Живые документы (не архивы/задачи): для проверок 3 и 5.
LIVE_FILES=(docs/STATE.md docs/BACKLOG.md docs/OPEN-QUESTIONS.md docs/DECISIONS.md
            docs/testing-flaky.md docs/14-roadmap.md docs/15-agent-workflow.md
            CHANGELOG.md)
while IFS= read -r f; do LIVE_FILES+=("$f"); done < <(find docs/specs -name 'S-*.md' | sort)
while IFS= read -r f; do LIVE_FILES+=("$f"); done < <(find docs -maxdepth 1 -name '[0-9][0-9]-*.md' ! -name '15-*' | sort)

# --- 1. Ссылки -----------------------------------------------------------
if command -v python3 >/dev/null 2>&1; then
  LINK_OUT="$(python3 - << 'PYEOF'
import re, os
bad = []
targets = ['CHANGELOG.md']
if os.path.exists('README.md'): targets.append('README.md')
for root, _, files in os.walk('docs'):
    for f in files:
        if f.endswith('.md'): targets.append(os.path.join(root, f))
for p in targets:
    for m in re.finditer(r'\[[^\]]*\]\(([^)]+)\)', open(p).read()):
        link = m.group(1).split('#')[0]
        if not link or link.startswith(('http', 'mailto:')): continue
        if not os.path.exists(os.path.normpath(os.path.join(os.path.dirname(p), link))):
            bad.append(f'{p}: {link}')
print('\n'.join(bad))
PYEOF
)"
  if [ -z "$LINK_OUT" ]; then
    step_ok "md-ссылки: битых нет"
  else
    step_fail "md-ссылки: битые"
    echo "$LINK_OUT" | sed 's/^/       /'
  fi
else
  step_skip "md-ссылки (нет python3)"
fi

# --- 2. Размер STATE и таблица milestone ----------------------------------
STATE_LINES=$(wc -l < docs/STATE.md | tr -d ' ')
if [ "$STATE_LINES" -le 80 ]; then
  step_ok "STATE.md: $STATE_LINES строк (≤80)"
else
  step_fail "STATE.md: $STATE_LINES строк (>80 — docs/15 п.7a, ред. T-296)"
fi
# В STATE — только последние 5 milestone (строки таблицы «| M<N> |…»);
# ранние — в архиве history/milestones/README.md.
STATE_MS=$(grep -cE '^\| M[0-9]' docs/STATE.md || true)
if [ "$STATE_MS" -le 5 ]; then
  step_ok "STATE.md: milestone-строк $STATE_MS (≤5, остальное в архиве)"
else
  step_fail "STATE.md: milestone-строк $STATE_MS (>5 — перенести ранние в history/milestones/README.md)"
fi
# HANDOFF — только точка возобновления (docs/15 R-HANDOFF): статус дерева,
# активная работа, вопросы владельца, следующие шаги, машинные заметки текущей
# задачи. Уроки — в docs/lessons.md, закрытые задачи — одной строкой со ссылкой.
HANDOFF_LINES=$(wc -l < docs/HANDOFF.md | tr -d ' ')
if [ "$HANDOFF_LINES" -le 150 ]; then
  step_ok "HANDOFF.md: $HANDOFF_LINES строк (≤150)"
else
  step_fail "HANDOFF.md: $HANDOFF_LINES строк (>150 — docs/15 R-HANDOFF: уроки в lessons.md, закрытые задачи одной строкой)"
fi

# --- 3. Деплой-факты только в реестре ------------------------------------
DEPLOY_HITS=""
if [ -f docs/history/deployments.md ]; then
  # sha256-префиксы (≥8 hex) — деплой-специфичные факты; короткие коммит-хеши
  # могут легитимно встречаться как provenance замеров (docs/11, OQ) — не флагуются.
  TOKENS="$(grep -oE '`[0-9a-f]{8,40}(…)?`' docs/history/deployments.md | tr -d '\`' | sed 's/…$//' | sort -u)"
  for t in $TOKENS; do
    for f in "${LIVE_FILES[@]}"; do
      if grep -q "$t" "$f" 2>/dev/null; then
        DEPLOY_HITS+="       $f: $t"$'\n'
      fi
    done
  done
  if [ -z "$DEPLOY_HITS" ]; then
    step_ok "деплой-факты: в живых документах копий нет (реестр + архивы)"
  else
    step_fail "деплой-факты скопированы в живые документы (docs/15 п.7б — ссылки, не копии)"
    printf '%s' "$DEPLOY_HITS"
  fi
else
  step_skip "деплой-факты (нет docs/history/deployments.md)"
fi

# --- 4. Реестр OQ-Sxxx ---------------------------------------------------
OQ_MISSING=""
for id in $(grep -hoE 'OQ-S[0-9]{3}-[0-9]+' docs/specs/S-*.md | sort -u); do
  if ! grep -q "$id" docs/OPEN-QUESTIONS.md; then
    OQ_MISSING+="       $id"$'\n'
  fi
done
if [ -z "$OQ_MISSING" ]; then
  step_ok "OQ-Sxxx: все spec-локальные вопросы в реестре OPEN-QUESTIONS"
else
  step_fail "OQ-Sxxx нет в реестре OPEN-QUESTIONS.md (docs/15 п.14)"
  printf '%s' "$OQ_MISSING"
fi

# --- 5. Ссылки на правила делегирования по номерам -----------------------
# Ловим только delegation-контекст (старая нумерация AGENTS.md):
# «правило N делегирования», «правило N AGENTS», «п.N AGENTS».
# Ссылки на верхнеуровневые пункты docs/15 (правило 4/5/8/9/14 — ADR,
# запреты, неопределённость) стабильны и не флагуются.
RULE_HITS=""
for f in "${LIVE_FILES[@]}"; do
  case "$f" in docs/15-agent-workflow.md) continue ;; esac  # там таблица старой нумерации
  HITS="$(grep -nE 'правил[ао] [0-9]+ делегирования|правило [0-9]+ AGENTS|п\.[0-9]+ AGENTS' "$f" 2>/dev/null)"
  if [ -n "$HITS" ]; then
    RULE_HITS+="       $f:"$'\n'"$(echo "$HITS" | sed 's/^/         /')"$'\n'
  fi
done
if [ -z "$RULE_HITS" ]; then
  step_ok "правила делегирования: ссылки по R-ID, не по номерам"
else
  step_fail "ссылки на правила делегирования по номерам (docs/15 — только R-ID)"
  printf '%s' "$RULE_HITS"
fi

# --- 6. BACKLOG без done-строк (T-296) -------------------------------------
# Закрытые задачи живут в архиве; в BACKLOG — только активные/запланированные.
# Проверяется последняя ячейка таблицных строк (статус).
BACKLOG_DONE="$(awk -F'|' '/^\|/ { s=$(NF-1); gsub(/^[ \t]+|[ \t]+$/, "", s); if (s ~ /^done/) print NR": "$0 }' docs/BACKLOG.md)"
if [ -z "$BACKLOG_DONE" ]; then
  step_ok "BACKLOG.md: done-строк нет (закрытое — в архиве)"
else
  step_fail "BACKLOG.md: done-строки (docs/15 п.7a — перенести в history/milestones/)"
  printf '%s\n' "$BACKLOG_DONE" | sed 's/^/       /'
fi

# --- Итог ----------------------------------------------------------------
echo
if [ "$STATUS" -eq 0 ]; then
  echo "docs-lint: SUCCESS (${#SKIPPED_STEPS[@]} skip)"
else
  echo "docs-lint: FAILED (${#FAILED_STEPS[@]}): ${FAILED_STEPS[*]}"
fi
exit "$STATUS"
