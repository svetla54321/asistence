# Testing the UI

## Contents
1. What goes where
2. Controller slice tests (MockMvcTester)
3. Template tests with jsoup
4. SSE tests against a running server
5. Playwright for Java end-to-end
6. Accessibility checks
7. Smoke test after deploy

Sources: Spring Framework 7 testing reference (MockMvc, MockMvcTester, WebTestClient, streaming responses), Spring Boot 4 testing reference, Playwright for Java documentation, Deque axe-core for Playwright Java.

## 1. What goes where

| Question | Cheapest test |
|---|---|
| Does `/conversations/1` return the fragment for htmx and the page otherwise? | slice |
| Is invalid input re-rendered with 422 and error text? | slice |
| Is CSRF required and sent by htmx? | slice (required) + Playwright (sent) |
| Is model text escaped? Does `SafeHtml` strip `<script>`? | template / unit |
| Do SSE events arrive in order and stop on cancel? | SSE against running server |
| Can a user ask, read the answer, open a source, rate it, by keyboard only? | Playwright |
| Is the page accessible? | Playwright + axe |

## 2. Controller slice tests (MockMvcTester)

```java
@WebMvcTest(ConversationController.class)
@Import(SecurityConfig.class)
class ConversationControllerTest {

    @Autowired MockMvcTester mvc;
    @MockitoBean ConversationQueries queries;

    @Test
    @WithMockUser
    void returnsHistoryFragmentForHtmxRequest() {
        given(queries.view(eq("c1"), any())).willReturn(ConversationViews.sample());

        assertThat(mvc.get().uri("/conversations/c1").header("HX-Request", "true"))
                .hasStatusOk()
                .hasViewName("chat/answer :: history");
    }

    @Test
    @WithMockUser
    void rejectsPostWithoutCsrfToken() {
        assertThat(mvc.post().uri("/conversations/c1/feedback").param("rating", "UP"))
                .hasStatus(HttpStatus.FORBIDDEN);
    }
}
```

## 3. Template tests with jsoup

Render real templates with Spring's configured `SpringTemplateEngine` (a small `@SpringBootTest(classes = …)` with only Thymeleaf auto-configuration, or a `@WebMvcTest` and `MockMvcTester` body), then parse with jsoup:

```java
@Test
void escapesModelTextInStreamedChunk() {
    String html = render("chat/answer :: chunk", Map.of("turnId", "42", "text", "<img src=x onerror=alert(1)>"));

    Document doc = Jsoup.parseBodyFragment(html);
    assertThat(doc.select("img")).isEmpty();
    assertThat(doc.text()).contains("<img src=x onerror=alert(1)>");
}

@Test
void onlySafeHtmlUsesUtext() throws IOException {
    try (var files = Files.walk(Path.of("src/main/resources/templates"))) {
        var offenders = files.filter(p -> p.toString().endsWith(".html"))
                .filter(p -> readString(p).contains("th:utext") && !readString(p).contains("th:utext=\"${answer.body.html()}\""))
                .toList();
        assertThat(offenders).isEmpty();
    }
}
```

`MarkdownRenderer` gets its own unit tests: scripts, event handlers, `javascript:` links and raw HTML in Markdown all come out harmless.

## 4. SSE tests against a running server

MockMvc cannot drive an infinite or long-lived stream; use a real server:

```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Import(FakeChatPortConfig.class)                      // deterministic tokens, adjustable delay
class AskStreamIT {

    @Autowired WebTestClient client;                   // bound to the running server

    @Test
    void streamsEscapedChunksThenFinalFragment() {
        List<String> events = client.post().uri("/ask")
                .header("HX-Request", "true")
                .body(BodyInserters.fromFormData("question", "Koliko dana godišnjeg?"))
                .accept(MediaType.TEXT_EVENT_STREAM)
                .exchange()
                .expectStatus().isOk()
                .returnResult(String.class)
                .getResponseBody()
                .collectList()
                .block(Duration.ofSeconds(10));

        assertThat(events).first().asString().contains("turn-");
        assertThat(events).last().asString().contains("hx-swap-oob").contains("aria-busy=\"false\"");
    }
}
```

Add: cancellation (client cancels after the first chunk; the fake `ChatPort` records that it was stopped), timeout path, model error path renders `stream-error`. Authentication and CSRF in these tests: use a test security profile or obtain a session and token first; do not disable CSRF globally for tests.

## 5. Playwright for Java end-to-end

```java
@SpringBootTest(webEnvironment = RANDOM_PORT)
@Import(FakeChatPortConfig.class)
class AskFlowE2E {

    @LocalServerPort int port;
    static Playwright playwright;
    static Browser browser;
    Page page;

    @BeforeAll static void launch() {
        playwright = Playwright.create();
        browser = playwright.chromium().launch();
    }
    @AfterAll static void close() { browser.close(); playwright.close(); }

    @BeforeEach void open() {
        page = browser.newPage();
        TestLogin.as(page, port, "luka");              // test-profile login helper
    }

    @Test
    void userAsksAndSeesAnswerWithSources() {
        page.navigate("http://localhost:" + port + "/");
        page.getByLabel("Pitanje").fill("Koliko dana godišnjeg odmora imam?");
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Pošalji")).click();

        Locator answer = page.locator("[id^=answer-]").last();
        assertThat(answer).hasAttribute("aria-busy", "false");     // Playwright waits for it
        assertThat(answer).containsText("22 dana");
        assertThat(page.getByRole(AriaRole.LINK, new Page.GetByRoleOptions().setName(Pattern.compile("Pravilnik o radu")))).isVisible();
    }
}
```

- `assertThat` here is `com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat` (auto-waiting); keep AssertJ for non-UI checks.
- Name E2E classes `*E2E` and run them in their own Maven profile (`-Pe2e`) in PR CI, after unit and integration tests.
- Install browsers in CI with the Playwright CLI (`mvn exec:java -e -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="install --with-deps chromium"`), cached between runs.
- Keyboard-only flow: one test drives the whole ask flow with `page.keyboard()` only.
- Traces on failure (`context.tracing().start/stop`) uploaded as CI artifacts.

## 6. Accessibility checks

- Deque's `axe-core` integration for Playwright Java (`com.deque.html.axe-core:playwright`): run `new AxeBuilder(page).withTags(List.of("wcag2a", "wcag2aa", "wcag22aa")).analyze()` on the main pages and assert no violations.
- axe finds about a third of real problems; the keyboard-only test and the review checklist cover the rest.

## 7. Smoke test after deploy

A tiny Playwright (or HTTP) suite with only the base URL as input: home page 200, `/css/app.css` and `/js/htmx-*.js` 200, login works with the smoke user, one known question gets an answer that cites a source. It runs after every deploy (testing strategy, layer 12).
