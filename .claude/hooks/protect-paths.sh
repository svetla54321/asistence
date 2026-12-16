#!/usr/bin/env bash
# PreToolUse (Edit|Write): block edits that must never happen.
# Exit 2 = block; stderr goes back to Claude as the reason.

INPUT=$(cat)
FILE_PATH=$(echo "$INPUT" | jq -er '.tool_input.file_path // ""') || {
  echo "Blocked: can't read hook input" >&2; exit 2; }

FILE_PATH="${FILE_PATH//\\//}"
REL="${FILE_PATH#"$CLAUDE_PROJECT_DIR"/}"

case "$REL" in
  .env|.env.*|*/.env|*/.env.*|secrets/*)
    echo "Blocked: $REL holds secrets. Use .env.example for documentation." >&2
    exit 2 ;;
  target/*|*/target/*)
    echo "Blocked: $REL is build output. Change the source instead." >&2
    exit 2 ;;
esac

# Applied Flyway migrations are immutable: block edits to tracked files, allow new ones.
if [[ "$REL" == src/main/resources/db/migration/* ]]; then
  if git -C "$CLAUDE_PROJECT_DIR" ls-files --error-unmatch "$REL" >/dev/null 2>&1; then
    echo "Blocked: $REL is an existing migration. Create a new V<next>__<what>.sql instead." >&2
    exit 2
  fi
fi

# Released prompt versions are immutable: create v<N+1> instead.
if [[ "$REL" == src/main/resources/prompts/*/v*.st ]]; then
  if git -C "$CLAUDE_PROJECT_DIR" ls-files --error-unmatch "$REL" >/dev/null 2>&1; then
    echo "Blocked: $REL is a released prompt version. Copy it to the next version and switch the config." >&2
    exit 2
  fi
fi

exit 0
