#!/usr/bin/env bash
# PreToolUse (Edit|Write): code under src/ may only change
#  - on a topic branch feat/<NNN>-... whose spec docs/specs/<NNN>-*.md is approved, or
#  - on a fix/... or chore/... branch (bug fixes and small refactors without a spec).
# Never on main. Exit 2 = block; stderr goes back to Claude as the reason.

INPUT=$(cat)
FILE_PATH=$(echo "$INPUT" | jq -er '.tool_input.file_path // ""') || {
  echo "Blocked: can't read hook input" >&2; exit 2; }
FILE_PATH="${FILE_PATH//\\//}"
REL="${FILE_PATH#"$CLAUDE_PROJECT_DIR"/}"

# Only source code is gated. Docs, specs, plans, learnings and config are not.
[[ "$REL" == src/* ]] || exit 0

BRANCH=$(git -C "$CLAUDE_PROJECT_DIR" symbolic-ref --quiet --short HEAD 2>/dev/null) || {
  echo "Blocked: detached HEAD. Switch to a topic branch (feat/<NNN>-name) or a fix/ branch first." >&2; exit 2; }

case "$BRANCH" in
  main|master)
    echo "Blocked: no code changes on $BRANCH. Use /spec to create the topic branch, or create a fix/<name> branch for a bug fix." >&2
    exit 2 ;;
  fix/*|chore/*)
    exit 0 ;;
  feat/*)
    NUM=$(echo "$BRANCH" | sed -nE 's#^feat/([0-9]+)-.*#\1#p')
    if [ -z "$NUM" ]; then
      echo "Blocked: branch $BRANCH does not follow feat/<NNN>-<name>, so its spec can't be found." >&2; exit 2
    fi
    SPEC=$(ls "$CLAUDE_PROJECT_DIR"/docs/specs/"$NUM"-*.md 2>/dev/null | head -n 1)
    if [ -z "$SPEC" ]; then
      echo "Blocked: no spec docs/specs/$NUM-*.md for branch $BRANCH. Run /spec first." >&2; exit 2
    fi
    if ! grep -qiE '^Status:[[:space:]]*(approved|done)' "$SPEC"; then
      echo "Blocked: ${SPEC#"$CLAUDE_PROJECT_DIR"/} is not approved yet. Code waits until the person sets Status: approved." >&2
      exit 2
    fi
    exit 0 ;;
  *)
    echo "Blocked: code changes only on feat/<NNN>-name (with an approved spec), fix/... or chore/... branches; current branch is $BRANCH." >&2
    exit 2 ;;
esac
