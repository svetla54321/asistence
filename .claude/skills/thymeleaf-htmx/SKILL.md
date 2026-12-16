---
name: "thymeleaf-htmx"
description: "Write, review and test the server-rendered web UI of this project: Thymeleaf 3.1 templates and fragments, htmx 4 interactions, streaming LLM answers over Server-Sent Events from Spring MVC, Tailwind CSS v4 styling, CSRF/CSP/XSS safety for model output, accessibility and Croatian/English i18n, and UI tests with MockMvcTester, jsoup and Playwright for Java. Use it for ANY task that touches src/main/resources/templates, static assets, a controller that returns a view or fragment, an htmx attribute, an SSE endpoint, or a UI test, even a one-line template change. Use together with java25-spring-boot (Java code) and the project design skill (look and feel)."
---

# Thymeleaf + htmx 4 + Tailwind v4 (server-rendered UI)

The UI is HTML rendered on the server. The browser gets finished HTML; htmx swaps fragments in place; answers stream over Server-Sent Events. There is no SPA, no client-side state store and no JSON API for the UI. This file is the operating guide; `references/` holds the depth. Read the matching reference before non-trivial work (index at the bottom).

Sources: Thymeleaf 3.1 documentation (thymeleaf.org), htmx 4 documentation (four.htmx.org) and its upgrade guide, Spring Framework 7 reference (Web MVC: view technologies, HTML fragments, asynchronous requests), Spring Boot 4 reference, Spring Security reference, OWASP Cheat Sheets (XSS, CSRF, CSP), WAI-ARIA Authoring Practices, Tailwind CSS v4 documentation, Playwright for Java documentation.

## Target stack

| Layer | Version (Dec 2026) | Notes |
|---|---|---|
| Template engine | Thymeleaf **3.1.5** (Apr 2026) via `spring-boot-starter-thymeleaf` | 3.1 restricts expressions: no `#request`, `#session`, `#servletContext`; pass data in the model |
| Hypermedia | **htmx 4.0.x** (released 28 Aug 2026) | npm `latest` still points to 2.x until early 2027: always pin `4.0.x` explicitly |
| SSE | htmx `hx-sse` extension (htmx 4) + Spring MVC `SseEmitter` | SSE is not built into htmx core |
| Spring helpers | `io.github.wimdeblauwe:htmx-spring-boot(-thymeleaf)` 5.x (Boot 4 baseline) | Optional. Check its htmx-4 header support before relying on it; plain Spring works without it |
| Spring MVC | Spring Framework 7 (Boot 4.1.x) | `FragmentsRendering` for several fragments; `SseEmitter` can send `ModelAndView` |
| CSS | Tailwind CSS **v4.3.x**, standalone CLI (no Node.js) | Tokens in `@theme`; version pinned in the build |
| E2E tests | Playwright for Java 1.6x | Browsers installed by the Playwright CLI in CI |

## Before writing code

1. Read the template, its fragments and the controller together; a UI change is usually both.
2. Check what already exists in `templates/fragments/` and the design tokens in `src/main/css/app.css`. Reuse a fragment before writing a new one.
3. Load the project design skill for anything visible. This skill says how to build it; the design skill says how it looks.
4. Decide the interaction first: full page, fragment swap, or stream. Pick the simplest one that fits.
5. Decide how it will be tested: which slice test, which template test, whether a Playwright flow changes.

## Principles

- **HTML is the API.** Controllers return views or fragments, never JSON for the UI. Each endpoint returns exactly the HTML the target needs.
- **Works without JavaScript first, where it is cheap.** Forms are real `<form method="post" th:action>`; htmx enhances them. Streaming needs JS; everything else should degrade.
- **One source of truth for markup.** A component is one Thymeleaf fragment, used by the full page and by the htmx response alike.
- **Model output is untrusted input.** Answers from the LLM, document text and titles can contain HTML or prompt-injected markup. Escape by default; render Markdown only through the sanitizer.
- **Explicit over inherited.** htmx 4 does not inherit attributes unless you write `:inherited`. Put attributes where they act.
- **Accessible as built.** Real buttons, links, labels and live regions; keyboard first; colour contrast from the design tokens.
- **Small, flat templates.** Logic belongs in Java (a view model record), not in Thymeleaf expressions.

## Working modes

**Generating**: complete templates and controllers, compilable Java, the fragment and its test. Name every fragment and target id deliberately (`answer-{id}`, `sources-{id}`).

**Reviewing**: go through the review checklist below; report escaping, CSRF and accessibility problems first.

**Refactoring**: extract repeated markup into parameterised fragments; move expression logic into view-model records; keep ids stable (tests and htmx targets depend on them).

## 1. Templates (Thymeleaf 3.1)

- Layout without extra dialects: one `layout.html` with a parameterised fragment `page(title, content)`; pages call `th:replace="~{layout :: page(~{::title}, ~{::main})}"`.
- Components live in `templates/fragments/*.html` as `th:fragment="name(param1, param2)"`. Call with `th:replace`; use `th:insert` only when the host element must stay.
- Output with `th:text` (escaped). `th:utext` is allowed for exactly one thing: HTML that came out of the Markdown sanitizer, passed as a dedicated `SafeHtml` value (see security).
- URLs with `@{/path/{id}(id=${doc.id})}`; never concatenate URLs in templates.
- Messages with `#{key}` from `messages_hr.properties` and `messages_en.properties`; no user-visible string literals in templates except brand names.
- No business logic in expressions: compute in a view-model record (`AnswerView`, `SourceView`) and expose plain fields and booleans.
- `th:on*` event attributes are restricted in 3.1 (only simple values); do not put JavaScript in templates at all (CSP forbids it). Use `data-*` attributes and the small `static/js/app.js`.

Details and examples: `references/templates.md`.

## 2. htmx 4 with Spring MVC

- Load htmx and the SSE extension from our own static files (`/js/htmx-4.0.x.min.js`, `/js/hx-sse.js`), pinned, never from an unversioned CDN URL.
- htmx 4 changes that bite (from the htmx 2 habits most examples show):
  - inheritance is explicit: `hx-headers:inherited`, `hx-target:inherited`, `hx-confirm:inherited`
  - events are `htmx:phase:action` (`htmx:before:request`, `htmx:after:swap`); errors go to `htmx:error` / `htmx:response:error`
  - 4xx and 5xx responses ARE swapped (only 204 and 304 are not): every error response must be a fragment that fits the target
  - `hx-delete` no longer sends the enclosing form's inputs
  - out-of-band swaps run after the main swap
  - `hx-disable` now disables elements during a request; `hx-ignore` turns htmx processing off
  - history is not cached in `localStorage`; back navigation re-fetches
- Detect htmx requests with the `HX-Request` header (`@RequestHeader(name = "HX-Request", required = false)`) or the helper library's `@HxRequest`. Same URL serves the full page and the fragment.
- Several fragments in one response: return `FragmentsRendering` (Spring Framework 6.2+) and mark extra ones `hx-swap-oob="true"`.
- Validation errors: re-render the form fragment with errors and status 422; htmx 4 swaps it.
- Redirect after a successful form post with the `HX-Location` or `HX-Redirect` response header, or a normal redirect for non-htmx requests.

Details: `references/htmx4-spring.md`. Upgrade notes: four.htmx.org "What's new in htmx 4".

## 3. Streaming answers (SSE)

- `POST /ask` returns `SseEmitter` with `produces = text/event-stream`. htmx 4 with `hx-sse` streams any response of that type into the target; no special attributes beyond loading the extension.
- During generation send only escaped plain-text chunks (`HtmlUtils.htmlEscape`). At the end send one final message: the server-rendered, sanitised answer fragment with sources and feedback buttons, swapped out-of-band over the streamed text.
- Run generation on a virtual thread from Spring's task executor, never on the request thread; carry tracing context across.
- Stop the model call when the client disconnects (`onCompletion`, `onTimeout`, `onError` set a cancel flag the streaming callback checks). This saves tokens.
- Set an emitter timeout (about 2 minutes), send a comment heartbeat every 15 s if a proxy might cut idle streams, and disable proxy buffering (`X-Accel-Buffering: no` behind nginx).
- Accessibility: the answer container is `aria-live="polite"` with `aria-busy="true"` while streaming, so screen readers announce the finished answer once, not every token.

Details, full controller and template: `references/streaming-sse.md`.

## 4. Security

- XSS: escaped output everywhere; Markdown rendered with commonmark-java and cleaned with the OWASP Java HTML Sanitizer allowlist into a `SafeHtml` record; only `SafeHtml` may reach `th:utext`. Links in answers only to known document URLs, with `rel="noopener noreferrer"`.
- CSRF: Spring Security CSRF on. Forms with `th:action` get the token automatically. For htmx, put the token in `<meta>` tags and send it with `hx-headers:inherited` on `<body>` (htmx 4 needs `:inherited`, or child elements will not send it).
- CSP: `default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'`. No inline scripts or styles, no `hx-on` handlers; self-hosted fonts.
- Same-origin only: htmx requests go to our own paths; never build `hx-get` URLs from user or model text.
- Errors: friendly fragments without stack traces or exception messages; log details server-side with a correlation id shown to the user.
- Rate limit `POST /ask` per user; cap question length in validation.

Details: `references/security.md`.

## 5. Styling (Tailwind v4)

- One entry file `src/main/css/app.css`: `@import "tailwindcss";`, `@source` for the templates folder, design tokens in `@theme` (colours, fonts, spacing, radii from the design skill).
- Use theme tokens (`bg-primary`, `text-ink`), not raw hex values or arbitrary values in templates.
- Class names must appear whole in templates: never build them by concatenation (`'bg-' + ${color}`); use `th:classappend` with complete class names.
- Built by the pinned standalone CLI during `generate-resources`; output goes to `target/classes/static/css/app.css` (not committed).
- Fonts are self-hosted `woff2` files (no Google Fonts requests from users' browsers: privacy and CSP).

Details: `references/tailwind.md`.

## 6. Accessibility and language

- Landmarks: one `<main>`, `<nav aria-label>`, `<aside>`; one `<h1>` per page.
- Every input has a `<label>`; icon-only buttons have `aria-label`; focus is always visible (design token for the focus ring).
- After an htmx swap that replaces the focused element, move focus deliberately (`htmx:after:swap` listener in `app.js`) to the new heading or first field.
- Live regions for streamed answers and toasts; never announce every token.
- `lang="hr"` or `lang="en"` on `<html>` from the user's locale; date and number formats via `#temporals` and `#numbers` with the locale.
- Target WCAG 2.2 AA: contrast, 44 px touch targets, keyboard paths, reduced motion respected.

## 7. Testing

| Level | Tool | What |
|---|---|---|
| Controller slice | `@WebMvcTest` + `MockMvcTester` | status, view name, model, `HX-Request` returns the fragment, 422 on invalid input, CSRF required |
| Template | Spring's Thymeleaf engine + jsoup | fragment renders, ids and ARIA present, model text with `<script>` comes out escaped, `SafeHtml` path strips dangerous tags |
| SSE | `WebTestClient` against a running server (`RANDOM_PORT`) | event order, escaped chunks, final fragment, cancellation stops the fake model |
| End to end | Playwright for Java + `@SpringBootTest(RANDOM_PORT)` with the fake `ChatPort` | ask → streamed answer → sources → feedback; keyboard-only path; axe-core accessibility scan |
| Smoke | Playwright or HTTP against a deployed URL | page loads, CSS and htmx assets load, one known question answers |

MockMvc cannot test infinite streams; use a running server for SSE. Details: `references/testing.md`.

## Review checklist

- [ ] All dynamic text through `th:text`; `th:utext` only with `SafeHtml`
- [ ] No inline `<script>`, `style=""` blocks, `hx-on` or `th:on*` with code
- [ ] htmx 4 syntax: `:inherited` where inheritance is meant, new event names, error responses are swappable fragments
- [ ] CSRF token sent on every htmx mutation; forms use `th:action`
- [ ] Same endpoint serves page and fragment; fragment ids stable and unique
- [ ] SSE: escaped chunks, final sanitised fragment, cancel on disconnect, timeout set
- [ ] Labels, landmarks, focus handling after swaps, live region for answers
- [ ] Text in message bundles (hr and en); dates and numbers locale-aware
- [ ] Tailwind classes whole and from tokens; no raw hex in templates
- [ ] Tests at the right level, including an escaping test for any new output of model or document text

## Red flags

- `th:utext` with anything that is not `SafeHtml`
- Building HTML strings in Java (`"<div>" + text + "</div>"`) instead of a fragment
- htmx 2 syntax in new code (`hx-sse="connect:..."`, `sse-connect`, `htmx:beforeRequest`, implicit inheritance)
- Unpinned htmx from a CDN, or htmx `latest` from npm (that is 2.x)
- The model call running on the request thread, or not cancelled on disconnect
- JSON endpoints created only for the UI
- Concatenated Tailwind class names; Google Fonts loaded from Google's servers
- A swap that leaves keyboard focus on a removed element

## Version reference

| Topic | Old habit | Now |
|---|---|---|
| htmx inheritance | implicit | explicit `attr:inherited` |
| htmx events | `htmx:beforeRequest` | `htmx:before:request` |
| htmx error responses | not swapped | swapped (except 204, 304) |
| htmx SSE | `hx-ext="sse" sse-connect sse-swap` | `hx-sse` extension; SSE responses to normal requests stream; `hx-sse:connect` for persistent streams |
| htmx transport | XMLHttpRequest | `fetch()` |
| Multiple fragments | helper-library `HtmxView` | `FragmentsRendering` (Spring 6.2+) |
| Thymeleaf request objects | `#request`, `#session` | removed in 3.1; use the model |
| Tailwind config | `tailwind.config.js` | CSS-first `@theme` in v4 |

## Reference files

| File | Read when |
|---|---|
| `references/templates.md` | layouts, fragments, view models, i18n |
| `references/htmx4-spring.md` | any htmx interaction, controller patterns, errors, redirects |
| `references/streaming-sse.md` | the ask flow, any streaming endpoint |
| `references/security.md` | escaping, Markdown, CSRF, CSP, error handling |
| `references/tailwind.md` | build setup, tokens, class conventions, fonts |
| `references/testing.md` | slice, template, SSE and Playwright tests |
