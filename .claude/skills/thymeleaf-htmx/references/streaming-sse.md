# Streaming answers over SSE

## Contents
1. Flow
2. Template
3. Controller
4. Sending events safely
5. Cancellation, timeouts, proxies
6. Accessibility while streaming
7. What to verify in the htmx 4 SSE docs

Sources: Spring Framework 7 reference, "Asynchronous Requests" (SseEmitter) and "HTML Fragments" (sending `ModelAndView` per SSE event); htmx 4 `hx-sse` extension page (four.htmx.org/docs/extensions/sse).

## 1. Flow

```
browser                         server
form hx-post=/ask  ───────────► AskController.ask()  -> SseEmitter (text/event-stream)
                                 virtual thread:
  question bubble  ◄─ message ── 1. question fragment (escaped)
  answer text      ◄─ message ── 2..n escaped text chunks from the model stream
  final answer     ◄─ message ── last: sanitised Markdown + sources + feedback, swapped out-of-band
                                 complete()
```

htmx 4 with the `hx-sse` extension takes over any response with `Content-Type: text/event-stream` and streams its messages into the DOM instead of doing one normal swap, so a plain `hx-post` is enough.

## 2. Template

```html
<section id="answers" aria-label="Razgovor" th:fragment="history(conversation)">
  <!-- earlier turns rendered server-side -->
</section>

<form id="ask-form" th:action="@{/ask}" method="post"
      hx-post="/ask" hx-target="#answers" hx-swap="beforeend">
  …
</form>
```

Streamed messages are appended to `#answers` (`beforeend`). The first message creates the turn container with a known id; the final message replaces the streamed text out-of-band:

```html
<!-- chat/answer.html -->
<article th:fragment="turn-start(turn)" th:id="|turn-${turn.id}|" class="turn">
  <p class="turn__question" th:text="${turn.question}">…</p>
  <div th:id="|answer-${turn.id}|" class="turn__answer" aria-live="polite" aria-busy="true"></div>
</article>

<div th:fragment="final(answer)" th:id="|answer-${answer.id}|" hx-swap-oob="outerHTML"
     class="turn__answer" aria-live="polite" aria-busy="false" data-focus-after-swap tabindex="-1">
  <div class="prose" th:utext="${answer.body.html()}"></div>  <!-- SafeHtml only -->
  <ul th:replace="~{fragments/sources :: list(${answer.sources})}"></ul>
  <div th:replace="~{fragments/feedback :: buttons(${answer.id})}"></div>
</div>
```

Token chunks must land inside `#answer-{id}`, not after the article. Two ways, pick one and test it:
- each chunk message is `<span hx-swap-oob="beforeend:#answer-{id}">escaped text</span>`, or
- the request uses `hx-target` on the answer container created before the request (render an empty turn on submit).

## 3. Controller

```java
@Controller
class AskController {

    private static final Duration STREAM_TIMEOUT = Duration.ofMinutes(2);

    private final AssistantService assistant;           // facade of the assistant module
    private final TaskExecutor executor;                // Boot's applicationTaskExecutor (virtual threads)

    AskController(AssistantService assistant, TaskExecutor applicationTaskExecutor) {
        this.assistant = assistant;
        this.executor = applicationTaskExecutor;
    }

    @PostMapping(path = "/ask", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    SseEmitter ask(@Valid AskForm form, @AuthenticationPrincipal AppUser user) {
        var emitter = new SseEmitter(STREAM_TIMEOUT.toMillis());
        var cancelled = new AtomicBoolean(false);
        emitter.onCompletion(() -> cancelled.set(true));
        emitter.onTimeout(() -> cancelled.set(true));
        emitter.onError(error -> cancelled.set(true));

        var turn = assistant.startTurn(form.question(), user);
        executor.execute(() -> stream(emitter, cancelled, turn, user));
        return emitter;
    }

    private void stream(SseEmitter emitter, AtomicBoolean cancelled, Turn turn, AppUser user) {
        try {
            emitter.send(SseEmitter.event().data(view("chat/answer :: turn-start", "turn", TurnView.of(turn))));
            AnswerView answer = assistant.answer(turn, user, chunk -> {
                if (cancelled.get()) {
                    throw new StreamCancelledException();       // stops the model stream, saves tokens
                }
                sendChunk(emitter, turn.id(), chunk);
            });
            emitter.send(SseEmitter.event().data(view("chat/answer :: final", "answer", answer)));
            emitter.complete();
        } catch (StreamCancelledException e) {
            emitter.complete();
        } catch (IOException e) {
            cancelled.set(true);                                 // client went away while sending
            emitter.completeWithError(e);
        } catch (RuntimeException e) {
            log.warn("Answer stream failed for turn {}", turn.id(), e);
            sendQuietly(emitter, view("chat/answer :: stream-error", "turnId", turn.id()));
            emitter.complete();
        }
    }

    private static ModelAndView view(String name, String key, Object value) {
        return new ModelAndView(name, Map.of(key, value));
    }
}
```

Notes:
- `SseEmitter.event().data(ModelAndView)` renders the fragment with the view resolver for each event (Spring 6.2+ HTML fragments support).
- `applicationTaskExecutor` uses virtual threads when `spring.threads.virtual.enabled=true`. Propagate tracing context (Micrometer context-propagation) so the stream appears in the same trace as the request.
- The assistant callback receives raw model text. Escaping happens in `sendChunk`, at the edge.

## 4. Sending events safely

```html
<!-- chat/answer.html: th:text escapes the model text -->
<span th:fragment="chunk(turnId, text)"
      th:attr="hx-swap-oob=|beforeend:#answer-${turnId}|"
      th:text="${text}">…</span>
```

```java
private static void sendChunk(SseEmitter emitter, String turnId, String chunk) {
    var mav = new ModelAndView("chat/answer :: chunk", Map.of("turnId", turnId, "text", chunk));
    try {
        emitter.send(SseEmitter.event().data(mav));
    } catch (IOException e) {
        throw new UncheckedIOException(e);
    }
}
```

- The chunk goes through a fragment with `th:text`, so it is escaped by the same rules as every other output; no HTML is built in Java.
- If rendering one fragment per token is measurably too slow, batch chunks (send every 50 ms or every 20 characters) rather than hand-building HTML.
- `turnId` is server-generated (UUID or number), never user input; validate its format anyway.
- Never send model text through a `ModelAndView` attribute that reaches `th:utext`.
- Multi-line data is split into several `data:` lines by `SseEmitter`; the browser joins them.

## 5. Cancellation, timeouts, proxies

- Client navigates away or closes the tab: the next `send` fails or `onCompletion` fires; the callback sees `cancelled` and throws, which must close the model's HTTP stream (check that the `ChatPort` implementation cancels the underlying request).
- Timeout: 2 minutes; the `onTimeout` path sends nothing and completes.
- Idle proxies: send an SSE comment every 15 s while waiting for the first token if the model can be slow (`SseEmitter.event().comment("keep-alive")`).
- nginx: `proxy_buffering off;` for `/ask`, or response header `X-Accel-Buffering: no`; `proxy_read_timeout` above the emitter timeout.
- Compression must not buffer the stream; exclude `text/event-stream` from response compression if it delays chunks.
- One stream per user at a time: reject a second concurrent `/ask` from the same session with a friendly fragment (protects cost and the server).

## 6. Accessibility while streaming

- The answer container has `aria-live="polite"` and `aria-busy="true"` during streaming; the final fragment sets `aria-busy="false"`, so assistive tech reads the finished answer once.
- The final fragment carries `data-focus-after-swap` and `tabindex="-1"`; `app.js` moves focus there only if focus was inside the form, so typing users are not interrupted.
- Provide a visible "Zaustavi" (stop) button that aborts the request; aborting closes the stream and triggers cancellation server-side.
- Respect `prefers-reduced-motion`: no typing animation beyond the text appearing.

## 7. What to verify in the htmx 4 SSE docs

Read four.htmx.org/docs/extensions/sse before implementing and adjust this file through `/retro` if anything differs:
- how unnamed messages and messages with an `event:` name are handled (swapped vs. dispatched as DOM events)
- that `hx-swap-oob` inside streamed messages is applied per message (the extension page says OOB and `<hx-partial>` swaps still run)
- reconnect behaviour for request-initiated streams (a POST must not be replayed automatically)
- how to abort a running stream from a button
