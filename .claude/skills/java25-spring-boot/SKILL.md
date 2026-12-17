---
name: "java25-spring-boot"
description: "Write, review, refactor, and test production-grade Java on Java 25 LTS and Spring Boot 4.x (Spring Framework 7, Jakarta EE 11, Hibernate 7, Jackson 3, JUnit 6). Use this skill for ANY Java or Spring task: a class, service, REST controller, JPA entity, repository, test, configuration, security setup, code review, refactoring, package or module structure, or a performance or concurrency question, even casual asks like \"write me a Java class\", \"is this code OK?\" or \"help me with Spring Boot\". Also use it when the user mentions records, sealed types, pattern matching, virtual threads, scoped values, Spring Data JPA, Flyway, Testcontainers, Mockito, AssertJ, ArchUnit, Spring Modulith, clean code, SOLID, Effective Java, or asks for modern, reliable, best-practice code. Prefer it over other Java skills whenever Java code quality matters.\n"
---

# Java 25 + Spring Boot 4

Write Java the way a careful senior engineer who tracks the platform would in late 2026: correct
first, then clear, then idiomatic, then fast. This file is the operating guide; the `references/`
files hold the depth. Before writing non-trivial code, read the reference that matches the task
(index at the bottom).

## Target stack

| Layer | Version (Oct 2026) | Notes |
|---|---|---|
| Java | **25 LTS** (Sept 2025) | Java 26 (Mar 2026) is non-LTS; don't target it for production |
| Spring Boot | **4.1.x** (4.0 GA Nov 2025) | Requires Java 17+, Java 25 recommended |
| Spring Framework | 7.0.x | Jakarta EE 11: Servlet 6.1, JPA 3.2, Bean Validation 3.1 |
| Persistence | Hibernate ORM 7.1, Flyway 11 | Flyway needs `spring-boot-starter-flyway` in Boot 4 |
| JSON | Jackson 3 (`tools.jackson.*`) | Annotations stay in `com.fasterxml.jackson.annotation` |
| Testing | JUnit 6, AssertJ, Mockito 5.20+, Testcontainers 2, ArchUnit | `@MockBean` is removed; use `@MockitoBean` |

## Before writing code

1. **Check the real versions.** Read `pom.xml` / `build.gradle(.kts)` for the Java release and the
   Spring Boot version. Advice differs sharply between Boot 3.5 and 4.x (starters, test annotations,
   Jackson, security DSL; see the table at the end). On Boot 3.5, write 3.5-compatible code and list
   4.x upgrade items separately instead of mixing generations. Below Java 25, avoid 22–25 features.
2. **Follow the codebase's conventions** (naming, packages, error handling, test style) unless they
   are defective. Consistency inside one codebase beats importing a different style.
3. **Pick the simplest design that fully meets the requirement.** Add a layer, pattern, or
   abstraction only when it removes real complexity or a real risk, not "for later".
4. **Decide how it will be tested** before writing it. Code that is hard to test is usually badly
   factored.

## Principles behind every rule

- **Correctness → clarity → idiom → performance**, in that order. Performance work starts from a
  measurement (JFR, profiler, JMH), not from intuition.
- **Make illegal states unrepresentable.** Records, sealed hierarchies, enums, and value objects move
  validation out of scattered `if`s into types the compiler checks.
- **Immutable by default.** Mutable shared state is where concurrency and aliasing bugs live.
- **Validate at the boundary, trust inside.** Fail fast with a precise message where data enters
  (controller, listener, config binding, public constructor); don't re-check on every call.
- **Explicit over magic.** Constructor injection, explicit configuration, explicit transaction and
  timeout boundaries. Hidden behavior is what breaks during upgrades.
- **Small cohesive units with intention-revealing names.** If a method needs a comment to explain
  *what* it does, rename or split it; comments explain *why*.
- **Production behavior is part of the design.** Timeouts, retries, logs, metrics, and authorization
  are decided while writing the code, not after the first incident.

## Working modes

**Generating code**
- Deliver complete, compilable code: package, imports and types. Javadoc only where it says what the
  signature and names cannot: ordering, units, null or empty semantics, side effects, exceptions a
  caller must handle, thread safety. Never a Javadoc that repeats the name (`/** Returns the full
  answer. */` on `call`, `/** Token counts of one call. */` on `TokenUsage`). No pseudocode and no
  `// TODO: implement` in the core path.
- State the reasoning behind non-obvious decisions in one or two sentences each.
- Include tests for non-trivial logic: a plain JUnit test for domain logic, and a Spring test slice
  only when framework wiring is what is under test.
- Never present preview features as production code. If a preview feature would fit best, say so
  and use the standard alternative.

**Reviewing code**
- Check all eight areas below, not only the one the user asked about.
- Order findings by severity: **Critical** (bug, data loss, security), **Major** (design,
  reliability, maintainability), **Minor** (idiom, style). Give each a before/after snippet and the
  reason it matters.
- Say what is already good. On a Boot 3.5 project, flag Boot 4 items as upgrade work, not as
  present-tense bugs.

## 1. Modern Java 25

Use the standard (non-preview) features freely:

| Use | Instead of |
|---|---|
| Records with compact-constructor validation | POJOs with hand-written getters/equals/hashCode |
| Sealed interfaces + `switch` with record deconstruction | `instanceof` chains, visitor boilerplate |
| Unnamed variables `_` (22+) | dummy names such as `ignored` |
| `getFirst()` / `getLast()` / `reversed()` (21) | `get(0)`, `get(size() - 1)` |
| Text blocks, `String.formatted` | concatenated multi-line strings |
| Stream gatherers, e.g. `Gatherers.mapConcurrent` (24+) | hand-rolled windowing or fan-out loops |
| Flexible constructor bodies (25) | static factories that exist only to validate before `super(...)` |
| `ScopedValue` (25) | `ThreadLocal` for immutable per-request context |

```java
public sealed interface PaymentResult permits Approved, Declined, NeedsReview {}
public record Approved(String authCode, BigDecimal amount) implements PaymentResult {}
public record Declined(String reason) implements PaymentResult {}
public record NeedsReview(String flag) implements PaymentResult {}

final class PaymentDescriptions {
    private PaymentDescriptions() {}

    static String describe(PaymentResult result) {
        return switch (result) { // exhaustive: a new subtype breaks compilation here, not production
            case Approved(var code, var amount) -> "Approved %s for %s".formatted(code, amount);
            case Declined(var reason) -> "Declined: " + reason;
            case NeedsReview(var flag) -> "Needs review: " + flag;
        };
    }
}
```

Full feature table, examples, runtime flags, and the preview list: `references/java25-language.md`.

## 2. Effective Java essentials

The rules that prevent most real bugs (all rules with examples: `references/effective-java.md`):

- **Objects**: static factories with meaningful names; records or builders instead of telescoping
  constructors; try-with-resources for every `AutoCloseable`; no finalizers or cleaners for cleanup.
- **Contracts**: override `equals` and `hashCode` together (records do it for you); build comparators
  with `Comparator.comparing(...).thenComparing(...)`, never subtraction; keep secrets out of
  `toString`.
- **Classes**: minimize accessibility (package-private by default for internals); minimize
  mutability; prefer composition to inheritance; make classes `final` or `sealed` unless designed for
  extension.
- **Generics**: no raw types; suppress unchecked warnings only on the narrowest scope with a reason;
  bounded wildcards for flexible APIs (producer `extends`, consumer `super`).
- **Methods**: validate parameters; defensively copy mutable inputs and outputs (`List.copyOf`); at
  most 3–4 parameters (else a parameter record); enums instead of `boolean` flags; return empty
  collections, never `null`; `Optional` only as a return type.
- **General**: `BigDecimal` built from `String` and compared with `compareTo` (or `long` minor units)
  for money; `java.time` with an injected `Clock`; primitives over boxed types; typed values instead
  of strings.
- **Exceptions**: only for exceptional conditions; standard exceptions where they fit; translate at
  layer boundaries and keep the cause; never swallow; restore the interrupt flag when catching
  `InterruptedException`.

## 3. Design and architecture

- **Package by feature**, layered inside the feature (`catalog/web`, `catalog/domain`, ...). Keep
  internals package-private so other features *can't* depend on them; the compiler is the cheapest
  architecture enforcement available.
- **Rich domain where the rules live**: entities expose behavior (`order.confirm()`) that guards
  invariants, value objects are records, and aggregates are consistency boundaries referenced by ID.
  CRUD modules with no rules can stay simple; don't impose DDD ceremony where there is no domain logic.
- **Ports for external systems** (payment gateway, e-mail, third-party APIs): a small interface owned
  by the domain plus an adapter. Your own Spring Data repositories don't need an extra port.
- **Modular monolith first**, with Spring Modulith 2.0 verifying module boundaries. Split into
  services only for independent deployment, scaling, or team ownership.
- **Enforce structure in tests** with ArchUnit (layers, cycles, coding rules) and
  `ApplicationModules.of(App.class).verify()`.
- **Patterns** to reach for: Value Object, Builder, Strategy, Decorator, Adapter/Port, state machine
  (enum or sealed), Result type, domain events. Templates are in `references/design-patterns.md`;
  structure and boundaries are in `references/architecture.md`.

## 4. Concurrency and performance

- **Virtual threads** for blocking I/O at scale: `spring.threads.virtual.enabled=true` in Boot, or
  `Executors.newVirtualThreadPerTaskExecutor()`. Never pool them, and don't use them for CPU-bound
  work.
- **`synchronized` is fine again on Java 24+** (JEP 491): virtual threads no longer pin their carrier
  inside `synchronized`. Choose between `synchronized` and `ReentrantLock` on features (tryLock,
  timeouts, fairness), not on Java 21 pinning folklore.
- **`ThreadLocal` used as a cache silently stops caching** under virtual threads, because each task
  gets a fresh thread. Use thread-safe immutable objects (`DateTimeFormatter`, not
  `SimpleDateFormat`) or a real cache.
- **`ScopedValue`** (final in 25) carries immutable request context: it is bound for one
  `run()`/`call()`, cleaned up automatically, and safe with virtual threads.
- **Structured concurrency is still preview** (6th preview in Java 26). Keep it out of production code.
- **Bound concurrency explicitly.** Virtual threads remove the thread-pool ceiling, so the JDBC pool
  or a fragile remote API becomes the bottleneck. Size HikariCP deliberately and use
  `@ConcurrencyLimit` or a `Semaphore` in front of limited resources.
- **Thread safety**: prefer immutability and confinement, then `java.util.concurrent` types
  (`ConcurrentHashMap.computeIfAbsent`, `LongAdder`). Document the thread-safety of shared classes.
- **Performance**: measure first. Fix N+1 queries, missing indexes, and chatty remote calls before
  micro-optimizing Java code.

## 5. Spring Boot 4 conventions

- **Starters**: `spring-boot-starter-webmvc` (`-web` is deprecated), `spring-boot-starter-flyway`
  (without it Flyway does not run), `spring-boot-starter-restclient`. Each technology has a matching
  `-test` starter, and those bring `spring-boot-starter-test` with them.
- **Constructor injection only**: a single constructor, no `@Autowired`, `final` dependencies.
- **Configuration**: `@ConfigurationProperties` records with `@Validated` constraints instead of
  scattered `@Value`. No secrets in `application.yml`.
- **Web**: thin controllers that map HTTP to application calls. Request and response **records** with
  Bean Validation. `ProblemDetail` (RFC 9457) for errors. Correct status codes (201 with `Location`,
  204, 404, 409). Paginate every collection endpoint. Built-in API versioning
  (`@GetMapping(path = ..., version = "1.1")`).
- **HTTP clients**: `RestClient` or declarative `@HttpExchange` interfaces registered with
  `@ImportHttpServices`. `RestTemplate` is deprecated for new code. Always set connect and read
  timeouts.
- **Resilience (core Spring 7)**: `@EnableResilientMethods` + `@Retryable` (idempotent operations
  only, with backoff and jitter) + `@ConcurrencyLimit`. Put the retry *outside* the transactional
  method so each attempt gets a fresh transaction.
- **Transactions**: `@Transactional` on application-service methods; `readOnly = true` for queries; no
  remote calls inside a transaction; side effects after commit via `@TransactionalEventListener`.
- **Jackson 3**: customize with `JsonMapperBuilderCustomizer`. To replace the mapper, define a
  `JsonMapper` bean; an `ObjectMapper` bean no longer replaces it.
- **Security**: an explicit `SecurityFilterChain` using the lambda DSL and `authorizeHttpRequests`;
  OAuth2 resource server for bearer tokens instead of hand-rolled JWT parsing; object-level
  authorization in services. CSRF has protected unsafe methods by default for years. Disable it only
  for stateless, token-authenticated APIs, and use `csrf.spa()` (Security 7) for cookie-based SPAs.
- **Null safety**: JSpecify, with `@NullMarked` in `package-info.java` and `@Nullable` where `null` is
  legal.

Details, configuration, and complete examples: `references/spring-boot.md`.

## 6. Data access

- Spring Data JPA for aggregates; `JdbcClient` for reporting, bulk work, and SQL-shaped queries.
- Entities are mutable classes with a protected no-arg constructor, behavior methods instead of
  public setters, a wrapper-typed `@Version` (`Long`), and explicit `fetch = LAZY` on `@ManyToOne` and
  `@OneToOne`.
- Set `spring.jpa.open-in-view=false` and `spring.jpa.hibernate.ddl-auto=validate`, and let Flyway own
  the schema.
- Remove N+1 queries with fetch joins, `@EntityGraph`, or record projections. Never return unbounded
  lists; page or scroll (keyset).
- Migrations are append-only; use expand/contract for zero-downtime changes.

Details: `references/data-access.md`.

## 7. Testing

- Pyramid: many plain unit tests (no Spring), focused slices (`@WebMvcTest`, `@DataJpaTest`), and a
  few `@SpringBootTest` integration tests against real infrastructure via **Testcontainers 2 with
  `@ServiceConnection`**, not H2.
- JUnit 6 (Jupiter API) and AssertJ; names like `shouldRejectOrderWhenStockIsInsufficient`; AAA layout.
- Mock only at boundaries you own. Use `@MockitoBean` in Spring tests (`@MockBean` was removed in
  Boot 4), and load Mockito as a `-javaagent` on Java 21+.
- Test controllers with `RestTestClient` or `MockMvcTester`. In Boot 4, `@SpringBootTest` no longer
  configures MockMvc implicitly, so add `@AutoConfigureMockMvc` or `@AutoConfigureRestTestClient`.
- Keep tests deterministic: inject a `Clock`, use Awaitility instead of `Thread.sleep`, and don't
  depend on test order.
- Run architecture tests (ArchUnit, Modulith `verify()`) with the unit tests.

Details and copy-paste setups: `references/testing.md`.

## 8. Production readiness

- **Security**: validate input at the boundary; parameterized queries only; object-level
  authorization in the service layer; secrets from the environment or a secret store; delegating
  password encoder; dependency vulnerability scanning; Actuator exposure kept minimal.
- **Logging**: SLF4J with placeholders; structured JSON (`logging.structured.format.console=ecs`);
  trace IDs from Micrometer Tracing; no secrets or personal data; log an exception once, where it is
  handled.
- **Observability**: Actuator health groups (liveness and readiness are on by default in Boot 4),
  Micrometer metrics and Observations, and OTLP export via `spring-boot-starter-opentelemetry`.
- **Runtime**: timeouts on every outbound call; graceful shutdown (default since Boot 3.4); container
  memory via `-XX:MaxRAMPercentage`. Give containers at least 2 CPUs or set the GC explicitly, because
  below that the JVM silently picks Serial GC. Consider the JDK 25 AOT cache for faster startup.
- **Toolchain**: compile with `-Xlint:all`; a formatter (Spotless); Error Prone + NullAway against
  JSpecify annotations; Renovate or Dependabot; OpenRewrite for framework migrations. CI gates on tests,
  architecture rules, and vulnerability scans.

Details: `references/production-readiness.md`.

## Review checklist

- **Correctness**: null handling explicit (JSpecify), boundary validation, `BigDecimal` for money,
  time zones and `Clock`, overflow (`Math.addExact` where it matters), exhaustive switches.
- **Design**: single responsibility, feature packages, internals not public, no cyclic dependencies,
  invariants enforced inside the domain type rather than by callers.
- **Modern Java**: records and sealed types where they fit, pattern matching instead of casts,
  sequenced-collection methods, no preview features.
- **Concurrency**: no unprotected shared mutable state; virtual threads for blocking I/O; no pooled
  virtual threads; `ScopedValue` instead of `ThreadLocal` in new code.
- **Spring**: constructor injection, configuration-properties records, thin controllers, ProblemDetail
  errors, timeouts on clients, retries only for idempotent calls, transactions at the service layer.
- **Data**: no N+1, lazy associations, paginated reads, wrapper-typed `@Version`, Flyway-owned schema,
  indexes for the query patterns.
- **Security**: authorization per object, no string-built queries, no secrets in code or logs,
  explicit `SecurityFilterChain`.
- **Tests**: behavior-named tests, AssertJ, mocks only at boundaries, Testcontainers for
  persistence, architecture tests present, deterministic time.

## Red flags to always call out

- Field injection; `new` of collaborators inside services; static mutable state.
- Empty `catch`, `e.printStackTrace()`, `System.out` logging, log-and-rethrow, swallowed
  `InterruptedException`.
- `null` returned for collections; `Optional` as field or parameter; `Optional.get()` without a check.
- `double`/`float` for money; `java.util.Date`, `Calendar`, `SimpleDateFormat`.
- String-concatenated SQL/JPQL; secrets in source, config files, or logs.
- `@Transactional` on private or self-invoked methods; HTTP calls inside a transaction.
- `FetchType.EAGER`, unbounded `findAll()`, Lombok `@Data` on entities, `ddl-auto=update` in production.
- Boot 4 leftovers: `@MockBean`, `RestTemplate` in new code, `authorizeRequests()`, `and()` in the
  security DSL, `spring-boot-starter-web`, a Flyway dependency without `spring-boot-starter-flyway`.
- Outbound calls without timeouts; retries on non-idempotent operations; retries inside a transaction.
- `Thread.sleep` in tests; tests that depend on execution order or on the real clock.
- Raw types, or `@SuppressWarnings("unchecked")` on a whole class.

## Version reference

**Java (25 LTS baseline)**

| Feature | Status |
|---|---|
| Records, sealed classes, text blocks, switch expressions, `instanceof` patterns | Standard (14–17) |
| Virtual threads, pattern matching for `switch`, record patterns, sequenced collections | Standard (21) |
| Unnamed variables `_`, FFM API | Standard (22) |
| Markdown doc comments `///` | Standard (23) |
| Stream gatherers, Class-File API, virtual threads without `synchronized` pinning | Standard (24) |
| Scoped values, flexible constructor bodies, module imports, compact source files | Standard (25) |
| Structured concurrency, primitive types in patterns, stable values, PEM encodings | **Preview: don't ship** |

**Spring Boot 3.5 → 4.x**

| Area | Boot 3.5 | Boot 4.x |
|---|---|---|
| Web starter | `spring-boot-starter-web` | `spring-boot-starter-webmvc` (+ per-technology `-test` starters) |
| Flyway / Liquibase | third-party dependency was enough | `spring-boot-starter-flyway` / `-liquibase` required |
| Test mocks | `@MockBean`, `@SpyBean` (deprecated) | `@MockitoBean`, `@MockitoSpyBean` (old ones removed) |
| MockMvc in `@SpringBootTest` | configured implicitly | add `@AutoConfigureMockMvc` |
| HTTP testing | `TestRestTemplate`, MockMvc | `RestTestClient` or `MockMvcTester` |
| JSON | Jackson 2 (`com.fasterxml.jackson`) | Jackson 3 (`tools.jackson`); annotations unchanged |
| Retry | `spring-retry` | core `@Retryable`, `@ConcurrencyLimit`, `RetryTemplate` |
| HTTP client | `RestTemplate` common | `RestClient` / HTTP service interfaces (`RestTemplate` deprecated) |
| Security DSL | `and()` and `authorizeRequests()` still present | lambda DSL only; `authorizeHttpRequests()` only |
| Null annotations | `org.springframework.lang` | `org.jspecify.annotations` |
| Embedded server | Tomcat, Jetty, Undertow | Tomcat 11, Jetty 12.1 (Undertow removed) |
| Test platform | JUnit 5, Testcontainers 1.x | JUnit 6, Testcontainers 2.x (`testcontainers-postgresql`) |
| Health probes | opt-in | liveness/readiness enabled by default |
| AOP starter | `spring-boot-starter-aop` | `spring-boot-starter-aspectj` |

## Reference files

| File | Read when |
|---|---|
| `references/java25-language.md` | choosing language features, JVM/runtime flags, checking preview status |
| `references/effective-java.md` | writing or reviewing any class or method API: equality, immutability, generics, exceptions, money, time |
| `references/design-patterns.md` | modeling value objects, state, strategies, external integrations, results |
| `references/architecture.md` | package/module structure, DDD boundaries, ArchUnit and Modulith rules |
| `references/spring-boot.md` | anything Spring: setup, configuration, web, clients, resilience, security, Jackson, 3.5 → 4 migration |
| `references/data-access.md` | JPA entities, repositories, queries, transactions, JdbcClient, Flyway |
| `references/testing.md` | writing tests or test infrastructure (JUnit 6, Mockito agent, Testcontainers 2) |
| `references/production-readiness.md` | security review, logging, metrics, tracing, deployment, JVM tuning, CI and toolchain |
