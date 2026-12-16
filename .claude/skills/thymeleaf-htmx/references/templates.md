# Templates (Thymeleaf 3.1)

## Contents
1. Folder layout
2. Page layout without extra dialects
3. Fragments as components
4. View models instead of template logic
5. i18n (hr, en)
6. Conditionals, loops, classes
7. Things Thymeleaf 3.1 no longer allows

## 1. Folder layout

```
src/main/resources/
  templates/
    layout.html                 page shell: head, nav, main slot
    chat/page.html              full page
    chat/answer.html            fragments: question, answer, final, error
    fragments/source-card.html  reusable components
    fragments/form-field.html
    error/4xx.html, error/5xx.html
  messages_hr.properties, messages_en.properties
  static/js/htmx-4.0.x.min.js, static/js/hx-sse.js, static/js/app.js
src/main/css/app.css            Tailwind entry (built into static/css)
```

## 2. Page layout without extra dialects

`layout.html`:

```html
<!doctype html>
<html xmlns:th="http://www.thymeleaf.org"
      th:fragment="page(title, content)"
      th:lang="${#locale.language}">
<head>
  <meta charset="utf-8">
  <meta name="viewport" content="width=device-width, initial-scale=1">
  <title th:replace="${title}">Asistent</title>
  <meta name="_csrf" th:content="${_csrf.token}">
  <meta name="_csrf_header" th:content="${_csrf.headerName}">
  <link rel="stylesheet" th:href="@{/css/app.css}">
  <script defer th:src="@{/js/htmx-4.0.0.min.js}"></script>
  <script defer th:src="@{/js/hx-sse.js}"></script>
  <script defer th:src="@{/js/app.js}"></script>
</head>
<body th:attr="hx-headers:inherited=|{&quot;${_csrf.headerName}&quot;: &quot;${_csrf.token}&quot;}|">
  <a class="skip-link" href="#main" th:text="#{nav.skip}">Skip to content</a>
  <aside th:replace="~{fragments/sidebar :: sidebar}"></aside>
  <main id="main" th:replace="${content}"></main>
</body>
</html>
```

A page:

```html
<html th:replace="~{layout :: page(~{::title}, ~{::main})}" xmlns:th="http://www.thymeleaf.org">
<head><title th:text="#{chat.title}">Razgovor</title></head>
<body>
<main id="main">
  <section th:replace="~{chat/answer :: history(${conversation})}"></section>
  <form th:replace="~{chat/answer :: ask-form(${askForm})}"></form>
</main>
</body>
</html>
```

The `hx-headers:inherited` JSON is built with `th:attr` because the attribute name contains a colon; if your Thymeleaf version rejects it, render the attribute with a literal name and `th:attr` only for the value, or set the header once in `app.js` on `htmx:config:request` from the `<meta>` tags. Test the CSRF header is sent (testing.md).

## 3. Fragments as components

```html
<!-- fragments/source-card.html -->
<a th:fragment="source-card(source)"
   th:href="@{/documents/{id}(id=${source.documentId}, section=${source.anchor})}"
   class="source-card"
   rel="noopener noreferrer">
  <span class="source-card__title" th:text="${source.title}">Pravilnik o radu</span>
  <span class="source-card__section" th:text="${source.section}">Članak 12</span>
  <time th:datetime="${source.updatedAt}"
        th:text="#{source.updated(${#temporals.format(source.updatedAt, 'd. M. yyyy.')})}">Izmijenjeno 3. 3. 2026.</time>
</a>
```

- One root element per fragment; the root carries the id htmx targets.
- Parameters are explicit; never read model attributes the caller did not pass.
- Keep natural-template placeholder text inside elements so the file still previews in a browser.

## 4. View models instead of template logic

```java
public record AnswerView(
        String id,
        SafeHtml body,
        List<SourceView> sources,
        boolean grounded,          // false -> "I don't know" layout
        Instant answeredAt) {}

public record SourceView(String documentId, String title, String section, String anchor, Instant updatedAt) {}
```

The controller maps domain objects to view records. Templates read fields and booleans only. If a template needs `?:` chains or arithmetic, move it into the record.

## 5. i18n (hr, en)

- `spring.messages.basename=messages`, `messages_hr.properties` is the default bundle (`spring.web.locale=hr`).
- Locale from the user's profile or `Accept-Language` (`AcceptHeaderLocaleResolver`), switchable with a `?lang=en` interceptor if needed.
- Parameters: `source.updated=Izmijenjeno {0}` and `#{source.updated(${date})}`.
- Croatian plural forms differ for 1, 2–4 and 5+ (dan, dana, dana): use `java.text.MessageFormat` choice patterns or ICU4J `PluralFormat` through a small helper; do not hard-code "dana".
- Properties files are UTF-8 (Spring Boot reads them as UTF-8 by default; keep the editor in UTF-8).

## 6. Conditionals, loops, classes

```html
<ul th:if="${not #lists.isEmpty(answer.sources)}" class="sources">
  <li th:each="source, stat : ${answer.sources}" th:id="|source-${answer.id}-${stat.count}|">
    <a th:replace="~{fragments/source-card :: source-card(${source})}"></a>
  </li>
</ul>
<p th:unless="${answer.grounded}" class="answer--unknown" th:text="#{answer.unknown}">Ne znam.</p>
<button th:classappend="${selected} ? 'is-selected bg-primary text-on-primary' : 'bg-surface'">…</button>
```

`th:classappend` with whole class names keeps Tailwind able to find them.

## 7. Things Thymeleaf 3.1 no longer allows

- `#request`, `#response`, `#session`, `#servletContext` expression objects are gone: put what the template needs in the model (or use `@ModelAttribute` methods / a `@ControllerAdvice`).
- Event-handler attributes (`th:onclick` and friends) accept only simple values; JavaScript in templates is off the table anyway because of CSP.
- Some expression features are restricted in certain attributes (for example building URLs or fragment names from request parameters). Never compute a fragment name or template name from user input.
