# ADR 0003 – UI visual direction: Zagrebački modernizam

Date: 2026-12-16
Status: accepted (decided by Luka)

## Context

The assistant's UI should build trust in answers (answer first, visible sources) and should not look like a generic AI chat. Three directions were designed on the same screen: Zagrebački modernizam, Arhivski katalog, Anotirani nacrt (canvas: https://claude.ai/artifact/8n9yBK2MFe8F7AiFrm4cMq).

## Decision

Direction 1, Zagrebački modernizam: cool white surface, ultramarine, red and yellow geometric shapes, Archivo, square corners; each source has a geometric glyph that also marks the supported sentence. Tokens and rules: `ui-design` skill.

## Alternatives considered

- Arhivski katalog: calm, editorial, call numbers as citations; less distinctive at a glance.
- Anotirani nacrt: leader lines from sentences to sources; harder to keep readable on narrow screens.

## Consequences

- Good: a recognisable, local identity; citation glyphs make sources visible without extra words.
- Bad / cost: a bold palette needs discipline (yellow never as text, at most three hues per screen).
- Revisit if: pilot users find it distracting or hard to read. The alternatives are kept in `ui-design/references/alternative-directions.md`, so a switch only changes tokens and this ADR.
