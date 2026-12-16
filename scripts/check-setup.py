#!/usr/bin/env python3
"""Consistency check for the AI setup: finds drift between files that reference each other.

Checks:
  1. .claude/settings.json is valid JSON; every hook command points to an existing, executable script.
  2. Every skill (.claude/skills/*/SKILL.md) and agent (.claude/agents/*.md) has front matter with a name.
  3. Every subagent named in backticks in the setup docs exists in .claude/agents/.
  4. Every project slash command named in backticks exists in .claude/skills/.
  5. Every skill named in backticks on a line that mentions "skill" exists in .claude/skills/.
  6. Every concrete repo path in backticks (docs/, .claude/, scripts/, .github/) exists.

Run: python3 scripts/check-setup.py   (exit 1 on problems). CI runs it from scripts/ci/check-process.sh.
Standard library only.
"""
from __future__ import annotations

import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
os.chdir(ROOT)

# Built-in Claude Code commands and other slash words that are not project skills.
BUILTIN_COMMANDS = {
    "clear", "model", "cost", "usage", "goal", "code-review", "install-github-app", "doctor",
    "init", "compact", "help", "config", "permissions", "hooks", "agents", "memory", "plugin",
    "login", "logout", "status", "review-pr", "mcp", "resume", "context",
    # HTTP paths of the app, not commands
    "ask", "actuator", "login-page", "documents", "conversations",
}
AGENT_SUFFIXES = ("-reviewer", "-planner", "-analyst")
AGENT_PREFIXES = ("builder-",)
PLACEHOLDER = re.compile(r"[<>*{}$]|NNN|\bN\b|\.\.\.")

DOC_GLOBS = [
    "CLAUDE.md", "AGENTS.md", "AI-SETUP-README.md",
    ".claude/skills/*/SKILL.md", ".claude/agents/*.md", ".claude/rules/*.md",
    "docs/process/*.md",
]
# Vendored upstream content is not ours to check.
EXCLUDE_PARTS = {"supabase-postgres-best-practices"}

problems: list[str] = []


def doc_files() -> list[Path]:
    files: list[Path] = []
    for pattern in DOC_GLOBS:
        files.extend(p for p in ROOT.glob(pattern) if not EXCLUDE_PARTS & set(p.parts))
    return sorted(set(files))


def front_matter(path: Path) -> dict[str, str] | None:
    text = path.read_text(encoding="utf-8")
    if not text.startswith("---"):
        return None
    end = text.find("\n---", 3)
    if end == -1:
        return None
    fields: dict[str, str] = {}
    for line in text[3:end].splitlines():
        match = re.match(r"^([A-Za-z_-]+):\s*(.*)$", line)
        if match:
            fields[match.group(1)] = match.group(2).strip().strip('"')
    return fields


def check_settings() -> None:
    path = ROOT / ".claude/settings.json"
    try:
        settings = json.loads(path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as error:
        problems.append(f".claude/settings.json: {error}")
        return
    for event, entries in settings.get("hooks", {}).items():
        for entry in entries:
            for hook in entry.get("hooks", []):
                command = hook.get("command", "")
                script = command.replace('"$CLAUDE_PROJECT_DIR"/', "").replace("$CLAUDE_PROJECT_DIR/", "").split()[0].strip('"')
                target = ROOT / script
                if not target.is_file():
                    problems.append(f"settings.json {event} hook points to missing {script}")
                elif not os.access(target, os.X_OK):
                    problems.append(f"settings.json {event} hook {script} is not executable")


def check_front_matter() -> tuple[set[str], set[str]]:
    skills: set[str] = set()
    for skill_md in ROOT.glob(".claude/skills/*/SKILL.md"):
        fields = front_matter(skill_md)
        if not fields or not fields.get("name"):
            problems.append(f"{skill_md.relative_to(ROOT)}: missing front matter name")
        skills.add(skill_md.parent.name)
    agents: set[str] = set()
    for agent_md in ROOT.glob(".claude/agents/*.md"):
        fields = front_matter(agent_md)
        if not fields or not fields.get("name"):
            problems.append(f"{agent_md.relative_to(ROOT)}: missing front matter name")
        elif fields["name"] != agent_md.stem:
            problems.append(f"{agent_md.relative_to(ROOT)}: name '{fields['name']}' differs from file name")
        agents.add(agent_md.stem)
    return skills, agents


def check_references(skills: set[str], agents: set[str]) -> None:
    for path in doc_files():
        rel = path.relative_to(ROOT)
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), start=1):
            for token in re.findall(r"`([^`\n]+)`", line):
                token = token.strip()
                where = f"{rel}:{number}"

                # 3. subagents
                if re.fullmatch(r"[a-z][a-z0-9-]+", token) and (token.endswith(AGENT_SUFFIXES) or token.startswith(AGENT_PREFIXES)):
                    if token not in agents and not token.endswith("-*"):
                        problems.append(f"{where}: agent `{token}` does not exist in .claude/agents/")

                # 4. slash commands
                command = re.match(r"^/([a-z][a-z0-9-]*)\b", token)
                if command and command.group(1) not in BUILTIN_COMMANDS and command.group(1) not in skills:
                    # paths like /path or /.env are not commands
                    if not token.startswith(("/.", "/path")) and "/" not in token[1:].split()[0]:
                        problems.append(f"{where}: command `{token.split()[0]}` has no skill in .claude/skills/")

                # 5. skills named as skills
                if re.fullmatch(r"[a-z0-9]+(-[a-z0-9]+)+", token) and re.search(r"\bskills?\b", line, re.IGNORECASE):
                    looks_like_agent = token.endswith(AGENT_SUFFIXES) or token.startswith(AGENT_PREFIXES)
                    if not looks_like_agent and token not in skills and token not in agents and token not in KNOWN_NON_SKILLS \
                            and token not in reference_stems():
                        problems.append(f"{where}: skill `{token}` does not exist in .claude/skills/")

                # 6. repo paths
                if re.match(r"^(docs|\.claude|scripts|\.github)/", token) and not PLACEHOLDER.search(token) and " " not in token:
                    candidate = ROOT / token.rstrip("/")
                    exists = candidate.exists() or candidate.with_name(candidate.name + ".md").exists()
                    if not exists and token not in OPTIONAL_PATHS:
                        problems.append(f"{where}: path `{token}` does not exist")


# Paths that skills read only "if present".
OPTIONAL_PATHS = {"docs/feedback/", "docs/feedback", "docs/metrics/topics.csv"}


def reference_stems() -> set[str]:
    """Rule and reference file names inside skills (e.g. schema-foreign-key-indexes)."""
    return {p.stem for p in ROOT.glob(".claude/skills/*/references/*.md")}


# Hyphenated words in backticks on "skill" lines that are not skill names.
KNOWN_NON_SKILLS = {
    "process-override", "run-evals", "spec-ready", "spring-boot-starter-thymeleaf", "htmx-spring-boot",
    "jdtls-lsp", "hx-sse", "hx-headers", "max-turns", "allowed-tools", "disable-model-invocation",
    "data-focus-after-swap", "aria-live", "aria-busy", "x-accel-buffering", "python-secure-modern-check",
}


def main() -> int:
    check_settings()
    skills, agents = check_front_matter()
    check_references(skills, agents)
    if problems:
        print("Setup consistency problems:")
        for problem in sorted(set(problems)):
            print(f"  - {problem}")
        return 1
    print(f"Setup consistent: {len(skills)} skills, {len(agents)} agents, {len(doc_files())} docs checked.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
