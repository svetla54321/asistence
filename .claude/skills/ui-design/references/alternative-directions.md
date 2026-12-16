# Alternative directions (not in use)

These two directions were designed alongside the selected one (canvas: https://claude.ai/artifact/8n9yBK2MFe8F7AiFrm4cMq, artboards 2 and 3). They are kept so the choice can be changed later: switching is a decision for the person, recorded in a new ADR that supersedes ADR 0003, after which the chosen section replaces "Direction 1" in SKILL.md and the Tailwind `@theme` tokens change.

Do not use anything from this file unless that switch has been decided.

## Direction 2: Arhivski katalog

A reference library's card catalogue: answers read like a librarian's note, sources are catalogue cards with call numbers.

| Role | Token | Hex | Use |
|---|---|---|---|
| Paper | `surface` | #E6ECF1 | page background (cool paper) |
| Card | `card` | #FBFCFD | answer and source cards |
| Ink | `ink` | #1F3A5F | text (9.6:1 on paper, 11.2:1 on card) |
| Muted | `muted` | #4A5F7A | secondary text (5.5:1 on paper) |
| Ochre text | `ochre-ink` | #7A5410 | call numbers, citation marks (6.6:1 on card) |
| Ochre | `ochre` | #9A6B16 | tabs and rules only, never small text (3.9:1) |
| Rule | `rule` | #B9C5D1 | hairlines, borders |

- Type: Newsreader (serif) for answers and document titles, 23 px / 1.5 for answers; Instrument Sans for UI, labels and call numbers (tabular numerals).
- Shape language: hairline borders, round "pill" controls, catalogue-card top band, punched-hole dot.
- **Signature element:** call numbers ("HR 12", "KU 4") as superscript citations in the answer that match the call number on each source card and the index tabs at the answer's edge.
- Motion: source cards slide up 8 px once when the final answer lands.
- Don't: use the ochre for text under 18 px, imitate old paper textures, or add shadows.

## Direction 3: Anotirani nacrt

A technical drawing on a drafting table: sentences of the answer are connected by leader lines to labelled source callouts; assumptions are marked in red pencil.

| Role | Token | Hex | Use |
|---|---|---|---|
| Paper | `surface` | #F1F4F2 | background with a 24 px grid (#DCE4E0 lines) |
| Graphite | `ink` | #2B2F33 | text, frames (12.2:1) |
| Muted | `muted` | #4C5358 | secondary text (7.1:1) |
| Blue line | `primary` | #1E6E96 | leader lines, underlines, callouts, send button (5.6:1 with white) |
| Red pencil | `accent` | #B83A26 | assumption and warning frames |
| Red text | `accent-ink` | #8F2B1B | assumption text (8.3:1 on white) |

- Type: Barlow for body (21 px answers), Barlow Condensed for labels, callout titles and the title block.
- Shape language: 1.5 px frames, dashed frame for the user's question, title block table in the sidebar footer.
- **Signature element:** leader lines from underlined sentences to lettered callouts (A, B, C). On narrow screens callouts move under the answer and the letters remain.
- Motion: leader lines draw once (200 ms) when the final answer lands; none under reduced motion.
- Don't: use monospace for labels, add more grid density, or draw lines that cross text.

