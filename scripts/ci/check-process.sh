#!/usr/bin/env bash
# Deterministic process checks for a pull request. Runs in CI (.github/workflows/process.yml)
# and locally: scripts/ci/check-process.sh [base-ref]   (default origin/main)
#
# Env (set by the workflow):
#   PR_BRANCH  head branch name (default: current branch)
#   PR_LABELS  comma-separated label names
#   PR_BODY    pull request description
#
# A failing check fails the job. A person can override with the label `process-override`
# AND a line starting with "Process override:" plus the reason in the PR description.

set -uo pipefail

BASE="${1:-origin/main}"
BRANCH="${PR_BRANCH:-$(git symbolic-ref --quiet --short HEAD 2>/dev/null || echo detached)}"
LABELS=",${PR_LABELS:-},"
BODY="${PR_BODY:-}"

FAILURES=()
fail() { FAILURES+=("$1"); }

MERGE_BASE=$(git merge-base "$BASE" HEAD 2>/dev/null) || { echo "Cannot find merge base with $BASE (fetch-depth 0?)" >&2; exit 2; }

# ---------------------------------------------------------------- 1. Tests are not deleted or switched off
DELETED_TESTS=$(git diff --name-only --diff-filter=D "$MERGE_BASE" HEAD -- 'src/test/')
[ -n "$DELETED_TESTS" ] && fail "Test files deleted: $(echo $DELETED_TESTS)"

ADDED_DISABLES=$(git diff -U0 "$MERGE_BASE" HEAD -- 'src/test/' | grep -E '^\+' | grep -vE '^\+\+\+' \
  | grep -nE '@Disabled|@Ignore|assumeTrue\(\s*false|assumeFalse\(\s*true' || true)
[ -n "$ADDED_DISABLES" ] && fail "Tests disabled in this PR: $(echo "$ADDED_DISABLES" | head -n 5)"

while IFS= read -r file; do
  [ -z "$file" ] && continue
  removed=$(git diff -U0 "$MERGE_BASE" HEAD -- "$file" | grep -E '^-' | grep -vE '^---' | grep -oE 'assertThat|assertEquals|assertTrue|assertFalse|assertThrows|verify\(' | wc -l)
  added=$(git diff -U0 "$MERGE_BASE" HEAD -- "$file" | grep -E '^\+' | grep -vE '^\+\+\+' | grep -oE 'assertThat|assertEquals|assertTrue|assertFalse|assertThrows|verify\(' | wc -l)
  if [ "$removed" -gt "$added" ]; then
    fail "Fewer assertions in $file ($removed removed, $added added)"
  fi
done < <(git diff --name-only --diff-filter=M "$MERGE_BASE" HEAD -- 'src/test/')

# ---------------------------------------------------------------- 2. Topic branches: spec and review are complete
if [[ "$BRANCH" =~ ^feat/([0-9]+)- ]]; then
  NUM="${BASH_REMATCH[1]}"
  SPEC=$(ls docs/specs/"$NUM"-*.md 2>/dev/null | head -n 1)
  if [ -z "$SPEC" ]; then
    fail "No spec docs/specs/$NUM-*.md for branch $BRANCH"
  else
    grep -qiE '^Status:[[:space:]]*(approved|done)' "$SPEC" || fail "$SPEC is not approved"
    grep -qE '^- \[ \]' "$SPEC" && fail "$SPEC has unchecked tasks"
    OPEN=$(awk '/^## Open questions/{flag=1; next} /^## /{flag=0} flag' "$SPEC" | grep -E '^\s*-\s' | grep -viE '^\s*-\s*none\s*$' || true)
    [ -n "$OPEN" ] && fail "$SPEC has open questions: $(echo "$OPEN" | head -n 3)"
    grep -qE '^Mode:[[:space:]]*(lite|full)' "$SPEC" || fail "$SPEC has no Mode: lite | full line"
    grep -qE '^### T[0-9]+ – Documentation' "$SPEC" || fail "$SPEC has no Documentation task"
  fi
  ls docs/reviews/"$NUM"-*.md >/dev/null 2>&1 || fail "No review record docs/reviews/$NUM-*.md (run /review)"
fi

# ---------------------------------------------------------------- 3. UI rules that are easy to break
if [ -d src/main/resources/templates ]; then
  HTMX2=$(grep -rnE 'hx-ext="[^"]*sse|sse-connect|sse-swap|hx-disinherit|htmx:(beforeRequest|afterRequest|beforeSwap|afterSwap|afterSettle|configRequest|responseError|sendError)' \
    src/main/resources/templates src/main/resources/static/js/app.js 2>/dev/null || true)
  [ -n "$HTMX2" ] && fail "htmx 2 syntax found (this project uses htmx 4): $(echo "$HTMX2" | head -n 3)"

  UTEXT=$(grep -rn 'th:utext' src/main/resources/templates | grep -v 'th:utext="${answer.body.html()}"' || true)
  [ -n "$UTEXT" ] && fail "th:utext outside the SafeHtml pattern: $(echo "$UTEXT" | head -n 3)"

  INLINE=$(grep -rnE '<script>|<script [^>]*>[^<]|hx-on|th:on[a-z]+=' src/main/resources/templates || true)
  [ -n "$INLINE" ] && fail "Inline script or event handler in templates (CSP): $(echo "$INLINE" | head -n 3)"
fi

# ---------------------------------------------------------------- 4. Setup files are consistent
if [ -x scripts/check-setup.py ] || [ -f scripts/check-setup.py ]; then
  python3 scripts/check-setup.py || fail "Setup consistency check failed (scripts/check-setup.py)"
fi

# ---------------------------------------------------------------- Result
if [ ${#FAILURES[@]} -eq 0 ]; then
  echo "Process checks passed."
  exit 0
fi

echo "Process checks failed:"
for f in "${FAILURES[@]}"; do echo "  - $f"; done

if [[ "$LABELS" == *",process-override,"* ]]; then
  if echo "$BODY" | grep -qE '^Process override:[[:space:]]*\S'; then
    echo "Overridden by label process-override. Reason from the PR description:"
    echo "$BODY" | grep -E '^Process override:'
    exit 0
  fi
  echo "Label process-override is set, but the PR description has no 'Process override: <reason>' line."
fi
exit 1
