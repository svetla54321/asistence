# UI security

## Contents
1. Threat model for this UI
2. Escaping and the `SafeHtml` type
3. Markdown from the model
4. CSRF with htmx 4
5. Content Security Policy and headers
6. Errors and information leaks
7. Abuse limits

Sources: OWASP Cross Site Scripting Prevention, CSRF Prevention and Content Security Policy cheat sheets; OWASP Java HTML Sanitizer project; Spring Security reference (CSRF, headers); htmx 4 docs (security notes).

## 1. Threat model for this UI

- **Model output** is attacker-influenced: a document or a question can carry a prompt injection that makes the model emit `<img src=x onerror=…>`, a phishing link or a fake "click here to re-login".
- **Document titles and text** come from Confluence, SharePoint or PDFs that many people can edit.
- **Users** are authenticated employees, but a stolen session or a malicious insider must not reach other users' documents (the permission filter is server-side; the UI must never hint at documents the user cannot see).

## 2. Escaping and the `SafeHtml` type

```java
/** HTML that has passed the sanitizer. The only type a template may render with th:utext. */
public record SafeHtml(String html) {
    public SafeHtml {
        Objects.requireNonNull(html, "html");
    }
}
```

- Only `MarkdownRenderer` creates `SafeHtml` (package-private constructor helper or an ArchUnit rule: `SafeHtml` constructed only in the renderer class).
- Templates: `th:utext="${answer.body.html()}"` is the only allowed `th:utext` pattern; a test greps templates for `th:utext` and fails on anything else.
- Attributes: `th:href`, `th:src` with `@{...}` only; never put model text into `href`, `src`, `style` or any `on*` attribute.

## 3. Markdown from the model

```java
@Component
class MarkdownRenderer {

    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "em", "ul", "ol", "li", "code", "pre", "blockquote", "h3", "h4", "table", "thead", "tbody", "tr", "th", "td", "a")
            .allowUrlProtocols("https")
            .allowAttributes("href").onElements("a")
            .requireRelsOnLinks("noopener", "noreferrer")
            .toFactory();

    private final Parser parser = Parser.builder().build();
    private final HtmlRenderer renderer = HtmlRenderer.builder()
            .escapeHtml(true)            // raw HTML in Markdown is shown as text, not rendered
            .sanitizeUrls(true)
            .build();

    SafeHtml render(String markdown) {
        String html = renderer.render(parser.parse(markdown));
        return new SafeHtml(POLICY.sanitize(html));
    }
}
```

Libraries: `org.commonmark:commonmark` (CommonMark for Java) and `com.googlecode.owasp-java-html-sanitizer:owasp-java-html-sanitizer`; check current versions and their Jakarta/Java 25 compatibility when adding. Defence in depth: even if one layer has a gap, the other and the CSP still hold.

Links: the model should cite sources by id, and the UI renders source links from `SourceView` (our own document URLs). Strip or neutralise free links in answers unless the spec decides otherwise (decision for `/spec`).

## 4. CSRF with htmx 4

- Spring Security's CSRF protection stays on for all state-changing requests, including `/ask` and feedback.
- Forms rendered with `th:action` include the hidden `_csrf` field automatically.
- htmx requests: put the token in meta tags and send it as a header on every request:
  - `<meta name="_csrf" th:content="${_csrf.token}">` and `<meta name="_csrf_header" th:content="${_csrf.headerName}">`
  - `hx-headers:inherited` on `<body>` with the header JSON, or one `htmx:config:request` listener in `app.js` that copies it from the meta tags.
- In htmx 4 a plain `hx-headers` on `<body>` does NOT reach child elements: the `:inherited` suffix is required. A test asserts the header is present on an htmx POST from a nested element.
- SSE over `POST /ask` is covered by the same header.

## 5. Content Security Policy and headers

Spring Security headers configuration:

```java
http.headers(headers -> headers
        .contentSecurityPolicy(csp -> csp.policyDirectives(
                "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
                + "font-src 'self'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'"))
        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN))
        .permissionsPolicyHeader(permissions -> permissions.policy("camera=(), microphone=(), geolocation=()")));
```

Check the exact Spring Security 7 header DSL against the reference when writing it. Consequences for the UI:
- no inline `<script>` or `<style>`, no `style="…"` attributes from Thymeleaf (Tailwind classes instead), no `hx-on` attributes
- self-hosted htmx, extensions and fonts
- if htmx 4 needs `eval`-like features for something you want, choose another approach rather than loosening CSP
- htmx can inject a small `<style>` for request indicators; with `style-src 'self'` turn that off in htmx config (check the htmx 4 config reference for the option name) and style indicators in `app.css`
- open the browser console in a Playwright test and fail on any CSP violation report

## 6. Errors and information leaks

- `server.error.include-stacktrace=never`, `include-message=never`, `include-binding-errors=never` for production.
- htmx error fragments show a message key and a correlation id (from the trace id), nothing else.
- "I don't know" and "no access" look the same to the user: never reveal that a document exists but is restricted.

## 7. Abuse limits

- Validate `question` length (for example 2000 characters) and reject control characters.
- Rate limit `/ask` per user (for example 20 per minute) and one concurrent stream per session.
- Log the question and answer ids, not their full text, unless the spec allows it and personal data is masked.
