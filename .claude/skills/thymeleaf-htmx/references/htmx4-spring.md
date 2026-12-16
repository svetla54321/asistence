# htmx 4 with Spring MVC

## Contents
1. Loading htmx
2. One endpoint, page or fragment
3. Several fragments in one response
4. Forms, validation and 422
5. Errors are swapped in htmx 4
6. Redirects and navigation
7. htmx 4 cheat sheet against htmx 2 habits
8. Small `app.js` instead of inline handlers

Primary source: four.htmx.org (docs, "What's new in htmx 4", extension pages). htmx 4.0.0 shipped on 28 Aug 2026; npm's `latest` tag stays on 2.x until early 2027, so pin 4.x explicitly. htmx ships an upgrade checker (`npx htmx.org@4.0.0 upgrade-check -- ./templates`) that also finds htmx 2 syntax copied from old examples.

## 1. Loading htmx

- Download the exact release once (`htmx.org@4.0.x/dist/htmx.min.js` and the `hx-sse` extension) into `static/js/` with the version in the file name, and record the version and SHA-256 in `static/js/VERSIONS.md`. Or use a WebJar with a pinned version.
- Serve with long cache headers (versioned file names make that safe).
- htmx 4 also ships `htmax.js`, htmx bundled with popular extensions. Prefer core + only the extensions you use.

## 2. One endpoint, page or fragment

```java
@Controller
@RequestMapping("/conversations")
class ConversationController {

    private final ConversationQueries queries;

    ConversationController(ConversationQueries queries) {
        this.queries = queries;
    }

    @GetMapping("/{id}")
    String show(@PathVariable String id,
                @RequestHeader(name = "HX-Request", required = false) String hxRequest,
                @AuthenticationPrincipal AppUser user,
                Model model) {
        model.addAttribute("conversation", queries.view(id, user));
        return hxRequest != null ? "chat/answer :: history" : "chat/page";
    }
}
```

With the helper library (`htmx-spring-boot` 5.x for Boot 4), `@HxRequest` on a second handler method does the same routing. Confirm its header handling matches htmx 4 before depending on newer features.

## 3. Several fragments in one response

```java
@PostMapping("/{id}/feedback")
FragmentsRendering feedback(@PathVariable String id, @Valid FeedbackForm form, @AuthenticationPrincipal AppUser user, Model model) {
    var result = feedbackService.record(id, form, user);
    model.addAttribute("result", result);
    return FragmentsRendering
            .fragment("chat/answer :: feedback-done")      // main target
            .fragment("fragments/toast :: toast-oob")      // carries hx-swap-oob="true"
            .build();
}
```

In htmx 4 the main content swaps first, then out-of-band elements in document order. An OOB fragment's root has a stable `id` and `hx-swap-oob="true"` (or a swap style such as `hx-swap-oob="beforeend:#toasts"`).

## 4. Forms, validation and 422

```html
<form th:fragment="ask-form(askForm)" id="ask-form"
      th:action="@{/ask}" method="post"
      hx-post="/ask" hx-target="#answers" hx-swap="beforeend"
      th:object="${askForm}">
  <label for="question" th:text="#{ask.label}">Pitanje</label>
  <textarea id="question" th:field="*{question}" maxlength="2000" required
            th:attr="aria-invalid=${#fields.hasErrors('question')}, aria-describedby=${#fields.hasErrors('question')} ? 'question-error' : null"></textarea>
  <p id="question-error" th:if="${#fields.hasErrors('question')}" th:errors="*{question}" role="alert"></p>
  <button type="submit" th:text="#{ask.send}">Pošalji</button>
</form>
```

```java
@PostMapping(path = "/ask", headers = "HX-Request")
Object ask(@Valid AskForm askForm, BindingResult binding, Model model, HttpServletResponse response) {
    if (binding.hasErrors()) {
        response.setStatus(422);                       // htmx 4 still swaps it
        response.setHeader("HX-Retarget", "#ask-form");
        response.setHeader("HX-Reswap", "outerHTML");
        return "chat/answer :: ask-form";
    }
    return askStreamController.stream(askForm);        // SseEmitter, see streaming-sse.md
}
```

## 5. Errors are swapped in htmx 4

htmx 2 ignored 4xx and 5xx bodies; htmx 4 swaps every response except 204 and 304 into the target. So:

- `@ControllerAdvice` for htmx requests returns `fragments/error :: inline-error` with a short message key and a correlation id, never a whole error page into a small target.
- 401 / 403 for htmx requests: return `HX-Redirect: /login` (or the SSO entry) with status 200 or 401 as your security config prefers; test it.
- Listen to `htmx:response:error` / `htmx:error` in `app.js` only for logging and a generic toast.

## 6. Redirects and navigation

- After a successful post that creates something: `HX-Location: /conversations/{id}` (htmx fetches and swaps, keeps history) or a normal 303 redirect for non-htmx clients.
- `hx-push-url="true"` on navigations that should be in history. htmx 4 does not snapshot pages into `localStorage`; going back re-fetches, so GET endpoints must render the full page for non-htmx requests.
- `hx-boost:inherited="true"` on `<body>` if you want boosted links across the app; remember the `:inherited`.

## 7. htmx 4 cheat sheet against htmx 2 habits

| htmx 2 habit | htmx 4 |
|---|---|
| attributes inherited by children | add `:inherited` (`hx-target:inherited`, `hx-headers:inherited`); remove `hx-disinherit` |
| `htmx:beforeRequest`, `htmx:afterSwap` | `htmx:before:request`, `htmx:after:swap` (pattern `htmx:phase:action`) |
| many error events | `htmx:error`; HTTP errors `htmx:response:error` |
| 4xx/5xx not swapped | swapped |
| `hx-disable` = ignore htmx here | `hx-ignore`; `hx-disable` = disable elements during the request (old `hx-disabled-elt`) |
| `hx-delete` sends form inputs | it does not |
| OOB swapped before main | main first, then OOB |
| `sse-connect`, `sse-swap`, `hx-ext="sse"` | `hx-sse` extension; `hx-sse:connect` for persistent streams |
| `htmx.config.defaultSwapStyle` | `defaultSwap` |
| `htmx:xhr:*` events | gone (fetch) |

## 8. Small `app.js` instead of inline handlers

```javascript
// static/js/app.js: the only hand-written script. No inline handlers anywhere (CSP).
document.addEventListener("htmx:after:swap", (event) => {
  const target = event.target;
  const focusTarget = target.querySelector("[data-focus-after-swap]");
  if (focusTarget) {
    focusTarget.focus();
  }
});

document.addEventListener("htmx:response:error", () => {
  // Server already returned a swappable error fragment; nothing to show here.
  // Keep for client-side logging hooks only.
});
```

Check the exact event names against the htmx 4 event reference when adding a listener.
