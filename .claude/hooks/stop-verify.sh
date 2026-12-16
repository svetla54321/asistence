#!/usr/bin/env bash
# Stop hook: before Claude finishes, format + unit tests must pass if code changed,
# either in the working tree or in commits made since the last green run.
# Exit 2 = Claude must keep working; stderr is sent back as the reason.

INPUT=$(cat)
cd "$CLAUDE_PROJECT_DIR" || exit 0

# No Maven project yet (start of phase 1) -> nothing to run.
[ -x ./mvnw ] || exit 0
HEAD_SHA=$(git rev-parse HEAD 2>/dev/null) || exit 0

STATE_DIR=".claude/.state"; mkdir -p "$STATE_DIR"
PATHS=('*.java' '*.sql' '*.st' '*.yml' '*.yaml' 'pom.xml')

# Commits since the last green run (or since the branch left origin/main) that touch code.
BASE=$(cat "$STATE_DIR/green_head" 2>/dev/null)
[ -z "$BASE" ] && BASE=$(git merge-base HEAD origin/main 2>/dev/null)
COMMITTED=""
if [ -n "$BASE" ] && [ "$BASE" != "$HEAD_SHA" ]; then
  COMMITTED=$(git diff --name-only "$BASE" HEAD -- "${PATHS[@]}" 2>/dev/null)
fi

# Nothing relevant changed -> nothing to check (questions, docs, plans).
if [ -z "$(git status --porcelain -- "${PATHS[@]}")" ] && [ -z "$COMMITTED" ]; then
  exit 0
fi

state_hash() {
  { git rev-parse HEAD
    git diff HEAD -- "${PATHS[@]}"
    git ls-files -z --others --exclude-standard -- "${PATHS[@]}" | xargs -0 cat
  } | git hash-object --stdin
}

HASH=$(state_hash)

# Same state already verified green -> skip the build.
[ -f "$STATE_DIR/green" ] && [ "$(cat "$STATE_DIR/green")" = "$HASH" ] && exit 0

# Already sent back once and Claude changed nothing since -> let it stop.
if [ "$(echo "$INPUT" | jq -r '.stop_hook_active // false')" = "true" ] \
   && [ -f "$STATE_DIR/red" ] && [ "$(cat "$STATE_DIR/red")" = "$HASH" ]; then
  exit 0
fi

LOG=$(mktemp)
if ./mvnw -q -B spotless:apply test >"$LOG" 2>&1; then
  state_hash > "$STATE_DIR/green"   # spotless may have changed files
  git rev-parse HEAD > "$STATE_DIR/green_head"
  rm -f "$STATE_DIR/red" "$LOG"
  exit 0
fi

echo "$HASH" > "$STATE_DIR/red"
echo "Not done: './mvnw -q spotless:apply test' failed. Fix it, then finish. Last 80 lines:" >&2
tail -n 80 "$LOG" >&2
rm -f "$LOG"
exit 2
