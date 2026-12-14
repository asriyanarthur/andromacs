# T-396 — независимое ревью (круг 1)

Дата: 2026-12-14.

**Вердикт: FAIL — blocker: 0, major: 3, minor: 2.**

## Findings

### D-1 — service-subject exemption bypasses all downstream guards

- **Class:** major / hook bypass / class-finding.
- **Affected:** `.githooks/commit-msg`.
- **Description:** The new early return for `Merge`, `Revert`, `fixup!`, and `squash!` subjects exits before both task-guard and fixture-guard. The contract exempts these subjects only from Conventional Commits validation and explicitly requires fixture-guard to work as before. A forged ordinary commit whose first line merely starts with `Merge ` therefore bypasses both guards; an actual merge commit also bypasses the previously enforced fixture check.
- **Class forms:**
  - Forged `Merge …` subject on an ordinary staged commit — checked (direct code-path inspection).
  - Actual merge commit containing a seed-fixture change without `Fixture-Check:` — checked (comparison with the pre-T-396 hook).
  - Forged or actual `Revert …` subject with code/fixture changes — unchecked.
  - Forged or actual `fixup! …`/`squash! …` subject with code/fixture changes — unchecked.
- **Expected reproducer (run in a disposable clone/worktree):**

```bash
printf '\n# hook repro\n' >> .maestro/fixtures/agenda.org
git add .maestro/fixtures/agenda.org
printf 'Merge bypass\n' > /tmp/t396-msg

git show '53b27803^:.githooks/commit-msg' > /tmp/t396-old-hook
chmod +x /tmp/t396-old-hook
/tmp/t396-old-hook /tmp/t396-msg; echo "old=$?"
.githooks/commit-msg /tmp/t396-msg; echo "new=$?"
```

Expected wrong outcome: the old hook rejects with exit `1` because the staged seed fixture has no `Fixture-Check:` trailer; the new hook exits `0` before reaching either task-guard or fixture-guard.

### D-2 — deletion-only code commits bypass task-guard

- **Class:** major / hook bypass.
- **Affected:** `.githooks/commit-msg`.
- **Description:** `STAGED` uses `--diff-filter=ACMR`, which excludes deletions. A commit that only deletes a recognized code file therefore has an empty staged-path list for task-guard and is accepted without `T-xxx`, `S-xxx`, or `No-Task:`. This contradicts the contract’s “код-коммит без ссылки” requirement, because deleting code is still a code change.
- **Expected reproducer (run in a disposable clone/worktree):**

```bash
git rm scripts/task-close.sh
printf 'chore(process): remove helper\n' > /tmp/t396-msg
.githooks/commit-msg /tmp/t396-msg; echo "$?"
```

Expected wrong outcome: exit `0`. The deletion is filtered out, so task-guard never runs even though the conventional subject contains no task/spec reference or `No-Task:` trailer.

### D-3 — task-guard does not classify changes to the hook script itself as code

- **Class:** major / hook bypass.
- **Affected:** `.githooks/commit-msg`.
- **Description:** The code classifier recognizes listed extensions and `app/`, `core/`, `rust/`, `scripts/`, `.maestro/`, and `.github/` paths, but not `.githooks/`. `.githooks/commit-msg` is a shell script and the enforcement mechanism itself; modifying it is clearly a code/script change under the hook’s own definition. Such a commit can weaken or remove the guard without any task/spec reference.
- **Expected reproducer (run in a disposable clone/worktree):**

```bash
printf '\n# hook classifier repro\n' >> .githooks/commit-msg
git add .githooks/commit-msg
printf 'chore(hooks): tweak guard\n' > /tmp/t396-msg
.githooks/commit-msg /tmp/t396-msg; echo "$?"
```

Expected wrong outcome: exit `0`. The staged path does not match any extension or recognized path prefix, so task-guard is skipped.

### D-4 — companion script documentation still describes the old gate surface

- **Class:** minor / stale documentation / class-finding.
- **Affected:** `scripts/docs-lint.sh`, `scripts/install-hooks.sh` (referenced by the changed `scripts/check.sh`, README, and hook behavior).
- **Description:** The reviewed change makes `check.sh` invoke docs-lint and expands commit-msg to Conventional Commits plus task-guard plus fixture-guard, but two companion scripts still describe the pre-T-396 behavior. This does not break execution, but it directly contradicts the newly documented gate surface and can mislead a new contributor.
- **Class forms:**
  - `scripts/docs-lint.sh` header says “Не входит в check.sh” — checked.
  - `scripts/install-hooks.sh` header and completion message describe commit-msg only as `fixture-guard` — checked.
- **Expected reproducer:**

```bash
git show c018df50:scripts/docs-lint.sh | rg -n 'Не входит в check.sh'
git show c018df50:scripts/install-hooks.sh | rg -n 'fixture-guard'
```

Expected wrong outcome: both commands print stale claims even though `scripts/check.sh` now runs docs-lint and `.githooks/commit-msg` now implements three checks.

### D-5 — `task-close.sh` mutates BACKLOG before validating `--apk`

- **Class:** minor / non-atomic helper behavior.
- **Affected:** `scripts/task-close.sh`, `docs/BACKLOG.md`.
- **Description:** The script updates or removes the BACKLOG row before checking that `APK_PATH` exists. With `done --apk /nonexistent`, it first removes the row, then exits `1`; the deployment row and manual checklist are never printed. A corrected rerun then reports that the row no longer exists. This is unsafe partial state for a helper whose stated purpose is the “SAFE part” of the document contour, although the contract does not explicitly specify missing-APK behavior.
- **Expected reproducer (run in a disposable clone/worktree):**

```bash
scripts/task-close.sh T-396 done --apk /nonexistent.apk
echo "exit=$?"
rg -n '\[T-396\]' docs/BACKLOG.md || echo 'T-396 row removed'
```

Expected wrong outcome: the script prints `[ OK ] BACKLOG: row T-396 removed`, then exits `1` on the missing APK; the final search shows the row was already removed.

## AC check

- **AC-1: met.** `check.yml` has same-ref concurrency with `cancel-in-progress`, caches `rust/target` keyed by `hashFiles('rust/Cargo.lock')`, removes the “inert” status, and invokes only `./scripts/check.sh`.
- **AC-2: met.** `scripts/check.sh` invokes `scripts/docs-lint.sh`, maps failure to `step_fail`/final `STATUS=1`, records success as `step_ok`, and updates its header.
- **AC-3: not met.** The hook handles the ordinary positive and negative cases, but D-1, D-2, and D-3 provide concrete code/fixture bypasses; D-1 also regresses fixture-guard for merge-shaped commits.
- **AC-4: met.** docs/15 adds `perf`, the `task/T-xxx` M/L branch rule, the minor-after-PASS default with the contract/AC-change exception, and active CI/hook status without the obsolete “спит” claim.
- **AC-5: met.** The helper matches one `[T-xxx]` BACKLOG row, rejects 0/2+ matches, warns at 78+ STATE lines, prints the requested APK registry fields and manual checklist, removes rather than writes a `done` row, and does not edit STATE/HANDOFF/task files. D-5 is a separate missing-APK edge case outside the explicit AC wording.
- **AC-6: met.** START-HERE covers continuation, new task, and independent review scenarios plus a document map; its referenced targets exist at the reviewed commit.
- **AC-7: met.** The reviewed STATE is 79 lines, BACKLOG contains T-396 as `in-progress`, HANDOFF records the resume/review/push state, and none of the five commits changes CHANGELOG.

## Verdict rationale

The CI, check-script integration, process documentation, START-HERE, and task-close happy path substantially implement the contract, and AC-1/2/4/5/6/7 are supported by the diff. The task nevertheless fails its central mechanization criterion: the commit-msg hook has three concrete bypasses around the very rules it is intended to enforce, including a regression of the pre-existing fixture-guard on merge-shaped commits. The remaining findings are lower severity but still leave contradictory helper documentation and a non-atomic failure mode in the new document-contour helper.
