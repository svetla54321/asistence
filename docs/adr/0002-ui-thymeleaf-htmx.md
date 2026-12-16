# ADR 0002 – Server-rendered UI with Thymeleaf, htmx 4 and Tailwind v4

Date: 2026-12-15
Status: accepted (decided by Luka)

## Context

The assistant needs a simple web UI: a chat with streamed answers, sources, feedback and a few admin screens. One developer with about 8–10 hours a week builds it; the focus of the project is the AI back end.

## Decision

- Server-rendered HTML with Thymeleaf 3.1 (Spring Boot starter), interactions with htmx 4 (pinned 4.0.x, self-hosted), answer streaming over Server-Sent Events from Spring MVC (`SseEmitter`) with htmx's `hx-sse` extension.
- Styling with Tailwind CSS v4 through the standalone CLI (no Node.js), design tokens in `@theme`.
- The back end stays a clean HTTP/SSE layer so a separate front end (e.g. React) could be added later without back-end changes.

## Alternatives considered

- React SPA with TypeScript: stronger for rich client state and a portfolio front end; costs a second language, build, test stack and skill, and many weeks.
- htmx 2: larger body of examples; would need a migration to htmx 4 later.
- Plain CSS with tokens: no build step; more hand-written CSS.

## Consequences

- Good: one language, one deploy, fewer tokens per change, strict CSP is achievable.
- Bad / cost: fewer htmx 4 examples online (agents tend to write htmx 2 syntax; the `thymeleaf-htmx` skill and rules guard against it); SSE behaviour must be verified against the htmx 4 docs.
- Revisit if: the UI needs heavy client-side state, offline use, or a separate team owns the front end.
