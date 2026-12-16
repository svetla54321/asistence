---
name: "ui-design"
description: "Look and feel of this project's web UI: the chosen visual direction with its design tokens (colour roles, type, shape language, signature element), screen states for an AI answer tool (streaming, sources, 'I don't know', errors), anti-generic rules, and the process for designing a new screen and checking it. Load it before designing, building or reviewing anything visible, together with thymeleaf-htmx (how to build it)."
---

# UI design: internal documentation assistant

The product is a work tool that answers questions from company documents and shows where every answer comes from. Trust is the product: a user must see at a glance what the answer is, which document says so, how fresh it is, and when the assistant does not know. The design serves that, and it should not look like every other AI chat.

Reference canvas (artboard 1 is the selected direction): https://claude.ai/artifact/8n9yBK2MFe8F7AiFrm4cMq

## Selected direction

**Direction 1: Zagrebački modernizam**, chosen by Luka on 2026-12-16 (ADR 0003). The other two directions are kept in `references/alternative-directions.md` for a possible later switch; do not use them. Changing the direction is a decision for the person.

## Product rules that hold in every direction

1. **Answer first.** The direct answer (a number, a yes/no, a short sentence) is the most prominent text on the screen; explanation follows.
2. **Sources are part of the answer, not a footnote.** Every claim that comes from a document carries a visible marker that matches its source card. Source cards show title, section and last-changed date, and open the exact place.
3. **"Ne znam" is a designed state**, as calm and complete as an answer: what was searched, a suggestion to rephrase, and the support contact. It looks identical whether nothing exists or the user lacks access.
4. **Assumptions are visible.** If the answer depends on an assumption (e.g. how years of service are counted), it is shown as a distinct note, not buried in prose.
5. **Streaming is calm.** Text appears steadily; no typing cursor theatrics, no bouncing dots; a clear stop button.
6. **Feedback costs one click.** "Korisno" / "Nije točno"; a comment field appears only after "Nije točno".
7. **Croatian first**, English supported; diacritics everywhere (č ć đ š ž), sentence case, plain verbs on buttons ("Pošalji", "Zaustavi", "Novi razgovor").

## Direction 1: Zagrebački modernizam (selected)

Inspired by Zagreb's post-war geometric abstraction and graphic design (EXAT 51, Nove tendencije): flat primary shapes, strong grid, confident type. Local, bold, and unlike any AI product.

| Role | Token | Hex | Use |
|---|---|---|---|
| Surface | `surface` | #F4F5F2 | page background (cool white) |
| Ink | `ink` | #13204A | text, borders (14.4:1 on surface) |
| Muted | `muted` | #3B4A73 | secondary text (8.0:1) |
| Primary | `primary` | #1B3FA0 | sidebar, links, source shape 2 (white text 9.3:1) |
| Accent | `accent` | #C8322B | send button, source shape 1 (white text 5.3:1) |
| Signal | `signal` | #E8B415 | focus ring and shapes only, never text |

- Type: Archivo (variable width): headings 118–125 % width, weight 800; body 100 % width, 400–600. One family.
- Shape language: square corners, 2 px ink borders, circles / triangles / squares as identifiers.
- **Signature element:** each source gets a geometric glyph (circle, triangle, square, then filled/outlined variants); the same glyph sits inline after the sentence it supports. Spend boldness here and in the sidebar composition; keep the rest quiet.
- Motion: none except the streamed text and a single shape reveal on the first answer.
- Don't: add gradients, rounded "pill" buttons, more than three hues on one screen, or yellow text.

## Screen states to design for every answer view

| State | What the user sees |
|---|---|
| Empty conversation | one-line purpose, 3 example questions as buttons, the input focused |
| Streaming | question, answer text growing, stop button; sources area reserved (no layout jump) |
| Answer | answer-first line, explanation with source markers, source cards, assumptions if any, feedback |
| Don't know | clear statement, what to try, support contact; same look for "no access" |
| Error | short reason in plain words, retry, correlation id small |
| Long answer | headings and lists from sanitised Markdown; sources stay visible (sticky on wide screens) |
| Many sources | first 3 shown, "Prikaži još N"; order by relevance |
| Mobile (360–420 px) | sidebar becomes a top bar with a menu button; source cards stack; input fixed at the bottom |

## Avoid the generic AI look

Look for these defaults and replace them with a choice from the selected direction:
- warm cream background with a serif display and a terracotta accent; near-black page with one neon accent
- identical rounded cards with the same soft shadow; gradient washes and glows
- tracked-out ALL-CAPS labels above every heading; "A · B · C" metadata strings; arrows appended to every button label
- emoji as icons; sparkle icons for "AI"; chat bubbles with avatars on both sides
- fade-and-slide on every element; typing-dot animations

## Process for a new screen or component

1. Read the selected direction (Direction 1) and the states table. Write a short plan in the spec or the PR: which tokens, the layout as an ASCII sketch, where the signature element appears.
2. Check the plan against "Avoid the generic AI look" and the direction's "Don't" list; change what reads as default.
3. Build with `thymeleaf-htmx` using Tailwind theme tokens only (`bg-surface`, `text-ink`, `bg-accent`), never raw hex in templates.
4. Look at it: a Playwright test takes screenshots at 1280 px and 390 px into the test report; review them for overlap, cut-off text, cramped spacing and the states table.
5. Check accessibility: axe scan clean, keyboard path, focus visible (direction's focus colour), contrast pairs only from the tables above.
6. Anything that changes a token, the type, or the signature element is a decision: ask the person.

## Accessibility floor (all directions)

- Text contrast ≥ 4.5:1 (≥ 3:1 for 24 px and larger); use only the pairs listed in the tables.
- Touch targets ≥ 44 px; visible focus ring 3 px; reduced motion honoured.
- Colour is never the only signal: source markers differ by shape, call number or letter, not just hue.
