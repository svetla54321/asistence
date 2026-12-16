#!/usr/bin/env python3
"""Per-topic metrics from the repository, so /retro can see whether the workflow helps.

Sources (no telemetry needed):
  docs/specs/<NNN>-*.md    mode, status, tasks, planned tiers, decisions
  docs/reviews/<NNN>-*.md  review findings by group and decision, optional "Cost:" line
  docs/learnings.md        escalation entries ("### L<n> – Escalation ..." with the spec number in Scope)
  git log                  first and last commit of the topic, late decisions, review fixes

Writes docs/metrics/topics.csv (generated, safe to overwrite) and prints a summary.
Run: python3 scripts/metrics.py [--no-write]
Standard library only.
"""
from __future__ import annotations

import csv
import re
import subprocess
import sys
from dataclasses import asdict, dataclass, field
from datetime import date
from pathlib import Path
from statistics import mean

ROOT = Path(__file__).resolve().parent.parent


@dataclass
class TopicMetrics:
    spec: str
    title: str = ""
    mode: str = ""
    status: str = ""
    tasks: int = 0
    tier_light: int = 0
    tier_standard: int = 0
    tier_heavy: int = 0
    decisions_total: int = 0
    decisions_during_build: int = 0
    escalations: int = 0
    findings_blocking: int = 0
    findings_should_fix: int = 0
    findings_note: int = 0
    findings_fixed: int = 0
    findings_rejected: int = 0
    review_fix_commits: int = 0
    days_spec_to_last_commit: int | None = None
    cost: str = ""
    notes: list[str] = field(default_factory=list)


def git_log(pattern: str) -> list[tuple[date, str]]:
    """Commits on all branches whose subject starts with the pattern: (date, subject)."""
    try:
        out = subprocess.run(
            ["git", "log", "--all", "--format=%cs%x09%s", f"--grep=^{pattern}", "--extended-regexp"],
            cwd=ROOT, capture_output=True, text=True, check=True,
        ).stdout
    except (subprocess.CalledProcessError, FileNotFoundError):
        return []
    commits = []
    for line in out.splitlines():
        day, _, subject = line.partition("\t")
        try:
            commits.append((date.fromisoformat(day), subject))
        except ValueError:
            continue
    return commits


def section(text: str, heading: str) -> str:
    match = re.search(rf"^## {re.escape(heading)}\s*$(.*?)(?=^## |\Z)", text, re.M | re.S)
    return match.group(1) if match else ""


def read_spec(path: Path) -> TopicMetrics:
    text = path.read_text(encoding="utf-8")
    number = path.name.split("-", 1)[0]
    metrics = TopicMetrics(spec=number)
    title = re.search(r"^# (.+)$", text, re.M)
    metrics.title = title.group(1).strip() if title else path.stem
    mode = re.search(r"^Mode:\s*(lite|full)", text, re.M | re.I)
    metrics.mode = mode.group(1).lower() if mode else "?"
    status = re.search(r"^Status:\s*(\w+)", text, re.M)
    metrics.status = status.group(1).lower() if status else "?"
    metrics.tasks = len(re.findall(r"^### T\d+", text, re.M))
    for tier in ("light", "standard", "heavy"):
        setattr(metrics, f"tier_{tier}", len(re.findall(rf"^- Tier:\s*{tier}\b", text, re.M | re.I)))
    metrics.decisions_total = len(re.findall(r"^\|\s*D\d+\s*\|", section(text, "Decisions"), re.M))
    return metrics


def add_review(metrics: TopicMetrics) -> None:
    files = sorted(ROOT.glob(f"docs/reviews/{metrics.spec}-*.md"))
    if not files:
        metrics.notes.append("no review record")
        return
    text = files[0].read_text(encoding="utf-8")
    for row in re.findall(r"^\|\s*R\d+\s*\|(.+)$", text, re.M):
        cells = [cell.strip().lower() for cell in row.split("|")]
        group = cells[0] if cells else ""
        if group.startswith("blocking"):
            metrics.findings_blocking += 1
        elif group.startswith("should"):
            metrics.findings_should_fix += 1
        elif group.startswith("note"):
            metrics.findings_note += 1
        if "fix" in cells:
            metrics.findings_fixed += 1
        elif "reject" in cells:
            metrics.findings_rejected += 1
    cost = re.search(r"^Cost:\s*(.+)$", text, re.M)
    metrics.cost = cost.group(1).strip() if cost else ""


def add_learnings(metrics: TopicMetrics, learnings: str) -> None:
    for entry in re.split(r"^### ", learnings, flags=re.M)[1:]:
        heading = entry.splitlines()[0].lower()
        if "escalation" in heading and re.search(rf"\b{metrics.spec}\b", entry):
            metrics.escalations += 1


def add_git(metrics: TopicMetrics) -> None:
    commits = git_log(f"{metrics.spec} ")
    if not commits:
        return
    days = sorted(day for day, _ in commits)
    metrics.days_spec_to_last_commit = (days[-1] - days[0]).days
    metrics.decisions_during_build = sum(1 for _, subject in commits if re.search(r"\bdecision D\d+", subject))
    metrics.review_fix_commits = sum(1 for _, subject in commits if " review: fix" in subject)


def summary(rows: list[TopicMetrics]) -> str:
    lines = ["| Mode | Topics | Avg tasks | Avg late decisions | Avg escalations | Avg blocking findings | Avg review fixes | Avg days |",
             "| --- | --- | --- | --- | --- | --- | --- | --- |"]
    for mode in ("lite", "full"):
        group = [row for row in rows if row.mode == mode and row.status in ("approved", "done")]
        if not group:
            continue
        days = [row.days_spec_to_last_commit for row in group if row.days_spec_to_last_commit is not None]
        lines.append(
            f"| {mode} | {len(group)} | {mean(r.tasks for r in group):.1f} | {mean(r.decisions_during_build for r in group):.1f} "
            f"| {mean(r.escalations for r in group):.1f} | {mean(r.findings_blocking for r in group):.1f} "
            f"| {mean(r.review_fix_commits for r in group):.1f} | {mean(days):.1f} |" if days else
            f"| {mode} | {len(group)} | {mean(r.tasks for r in group):.1f} | {mean(r.decisions_during_build for r in group):.1f} "
            f"| {mean(r.escalations for r in group):.1f} | {mean(r.findings_blocking for r in group):.1f} "
            f"| {mean(r.review_fix_commits for r in group):.1f} | – |")
    return "\n".join(lines)


def main() -> int:
    learnings_path = ROOT / "docs/learnings.md"
    learnings = learnings_path.read_text(encoding="utf-8") if learnings_path.exists() else ""
    rows: list[TopicMetrics] = []
    for path in sorted(ROOT.glob("docs/specs/[0-9]*-*.md")):
        metrics = read_spec(path)
        add_review(metrics)
        add_learnings(metrics, learnings)
        add_git(metrics)
        rows.append(metrics)

    if not rows:
        print("No specs found.")
        return 0

    if "--no-write" not in sys.argv:
        out = ROOT / "docs/metrics/topics.csv"
        out.parent.mkdir(parents=True, exist_ok=True)
        with out.open("w", newline="", encoding="utf-8") as handle:
            fieldnames = list(asdict(rows[0]).keys())
            writer = csv.DictWriter(handle, fieldnames=fieldnames)
            writer.writeheader()
            for row in rows:
                record = asdict(row)
                record["notes"] = "; ".join(row.notes)
                writer.writerow(record)
        print(f"Wrote {out.relative_to(ROOT)} ({len(rows)} topics)")

    print()
    print("| Spec | Mode | Status | Tasks (L/S/H) | Late decisions | Escalations | Findings B/S/N | Fixed/Rejected | Days | Cost |")
    print("| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |")
    for r in rows:
        days = "–" if r.days_spec_to_last_commit is None else r.days_spec_to_last_commit
        print(f"| {r.spec} | {r.mode} | {r.status} | {r.tasks} ({r.tier_light}/{r.tier_standard}/{r.tier_heavy}) "
              f"| {r.decisions_during_build} | {r.escalations} | {r.findings_blocking}/{r.findings_should_fix}/{r.findings_note} "
              f"| {r.findings_fixed}/{r.findings_rejected} | {days} | {r.cost or '–'} |")
    print()
    print(summary(rows))
    return 0


if __name__ == "__main__":
    sys.exit(main())
