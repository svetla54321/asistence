# Production Readiness: Security, Observability, Runtime, Toolchain

## Contents
1. Security
2. Logging
3. Metrics, tracing, health
4. Configuration baseline
5. Resilience and shutdown
6. JVM in containers
7. Building and shipping images
8. Toolchain and static analysis
9. CI quality gates
10. Engineering workflow

## 1. Security

Principles that apply to every feature:

- **Validate input at the boundary** with Bean Validation on request records, and in value-object
  constructors. Reject what you don't expect (allowlists over denylists), and bound sizes (strings,
  collections, page sizes, upload size).
- **Injection**: parameterized queries only (Spring Data, `JdbcClient` named parameters). Never
  concatenate user input into SQL, JPQL, shell commands, LDAP filters, or log patterns.
- **Authentication** through standard protocols (OAuth2/OIDC via Spring Security). No homemade token
  formats or crypto. Hash passwords with the delegating encoder (bcrypt today, upgradable later).
- **Authorization at the object level**, in the service layer. For every read or write, check that the
  caller may act on *this* record. Broken object-level authorization (IDOR) is the most common API flaw.

  ```java
  @Transactional(readOnly = true)
  public OrderResponse getForCustomer(UUID orderId, UUID currentCustomerId) {
      var order = orders.findById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
      if (!order.customerId().equals(currentCustomerId)) {
          throw new OrderNotFoundException(orderId);   // 404, not 403: don't reveal that it exists
      }
      return OrderResponse.from(order);
  }
  ```

- **Secrets** live in the environment or a secret manager, are rotated, and never appear in Git,
  images, logs, exception messages, or `toString()`.
- **Outbound requests (SSRF)**: if a URL comes from user input, allowlist hosts and schemes, and block
  internal address ranges.
- **Deserialization**: never deserialize untrusted data with Java serialization. Keep Jackson
  polymorphic typing off for untrusted input.
- **Dependencies**: automated updates (Renovate or Dependabot), vulnerability scanning in CI, and an
  SBOM (CycloneDX; Boot can serve it through the Actuator `sbom` endpoint).
- **Transport and headers**: TLS everywhere. Spring Security's default security headers stay on, and
  CORS is configured explicitly with exact origins.
- **Errors** don't leak internals: no stack traces, SQL, or class names in responses.
- **Audit and security logging**: log authentication failures, authorization denials, and
  administrative actions, with who, what, and when, but without secrets.

## 2. Logging

```java
private static final Logger log = LoggerFactory.getLogger(OrderService.class);

log.info("Order placed orderId={} lines={} total={}", order.id(), order.lines().size(), order.total());
log.warn("Payment declined orderId={} reason={}", orderId, reason);
log.error("Price feed import failed chain={}", chainCode, exception);   // exception last: stack trace kept
```

- **SLF4J with placeholders**, never string concatenation. Placeholders cost nothing when the level is
  off, and concatenation tempts people to log whole objects, including their PII.
- **Structured logs in production**: `logging.structured.format.console=ecs` (or `logstash`, `gelf`).
  JSON logs are searchable by field, and trace and span IDs from Micrometer Tracing are included
  automatically. SLF4J's key–value API (`log.atInfo().addKeyValue("orderId", id).log("Order placed")`)
  adds explicit fields.
- **Levels**: `ERROR` means someone must act. `WARN` is unexpected but handled. `INFO` marks business
  milestones (order placed, import finished). `DEBUG` is diagnostic detail, off in production.
- **Log an exception once**, where it is handled (usually the boundary), not at every layer it passes
  through.
- **Never log** passwords, tokens, API keys, full card or bank numbers, or personal data beyond what is
  needed. Mask identifiers when policy requires it.
- Watch log volume in hot paths: logging every price row in a 100k-row import is a cost and a noise
  problem. Log summaries.

## 3. Metrics, tracing, health

- **Actuator** with minimal exposure, ideally on a separate management port:

  ```properties
  management.server.port=8081
  management.endpoints.web.exposure.include=health,info,prometheus
  management.endpoint.health.show-details=when-authorized
  ```

- **Health probes**: Boot 4 enables the `liveness` and `readiness` groups by default. Readiness should
  include the dependencies the app needs to serve traffic (database). Liveness should **not** include
  external dependencies; restarting your pod doesn't fix someone else's outage.
- **Metrics** with Micrometer. Boot instruments HTTP server and client requests, JDBC pools, the JVM,
  caches, and executors. Add business metrics where they answer real questions:

  ```java
  @Component
  class CheckoutMetrics {
      private final Counter ordersPlaced;
      private final Timer priceComparison;

      CheckoutMetrics(MeterRegistry registry) {
          this.ordersPlaced = Counter.builder("shop.orders.placed")
              .description("Orders successfully placed")
              .register(registry);
          this.priceComparison = Timer.builder("shop.price.comparison")
              .publishPercentileHistogram()
              .register(registry);
      }

      void orderPlaced() {
          ordersPlaced.increment();
      }

      <T> T timeComparison(Supplier<T> comparison) {
          return priceComparison.record(comparison);
      }
  }
  ```

- **Observations** (`Observation.createNotStarted("shop.import", registry).observe(...)`) produce
  metrics *and* trace spans from one instrumentation point. `@Observed`, `@Timed`, and `@Counted` need
  `spring-boot-starter-aspectj` in Boot 4.
- **Tag cardinality**: tags must take a small, bounded set of values (chain code, outcome, HTTP
  status). Never use IDs, e-mails, or raw URLs as tags; each unique value creates a new time series.
- **Tracing and OpenTelemetry**: `spring-boot-starter-opentelemetry` exports metrics and traces over
  OTLP. Trace context propagates across `RestClient` and messaging automatically. Tune sampling for
  production volume. In Boot 4 the export toggle is `management.tracing.export.enabled`.
- **Prometheus scraping** needs `micrometer-registry-prometheus`.

## 4. Configuration baseline

```yaml
spring:
  application:
    name: shop
  threads:
    virtual:
      enabled: true
  mvc:
    problemdetails:
      enabled: true
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate
  datasource:
    hikari:
      maximum-pool-size: 20
  lifecycle:
    timeout-per-shutdown-phase: 30s

server:
  shutdown: graceful            # default since Boot 3.4; shown for clarity
  error:
    include-stacktrace: never
    include-message: never

management:
  server:
    port: 8081
  endpoints:
    web:
      exposure:
        include: health,info,prometheus
  endpoint:
    health:
      show-details: when-authorized

logging:
  structured:
    format:
      console: ecs
```

- Everything environment-specific (URLs, credentials, pool sizes) comes from environment variables or
  a config server, not from per-environment files committed with secrets.
- Validate custom configuration with `@ConfigurationProperties` records and `@Validated`.

## 5. Resilience and shutdown

- **Timeouts on every remote call** (HTTP, database, messaging, cache). Each layer's timeout should be
  shorter than the caller's.
- **Retries**: idempotent operations only, exponential backoff with jitter, a small attempt budget,
  outside transactions (`@Retryable` in core Spring 7).
- **Bulkheads**: `@ConcurrencyLimit` or semaphores in front of fragile dependencies, so one slow
  service can't consume all request capacity.
- **Circuit breakers** (Resilience4j or Spring Cloud Circuit Breaker) when a dependency fails often
  enough that fast failure beats waiting.
- **Graceful degradation**: decide per dependency what happens when it is down (serve cached data,
  hide a feature, queue work).
- **Graceful shutdown** is on by default since Boot 3.4. In-flight requests finish within
  `spring.lifecycle.timeout-per-shutdown-phase`, and readiness turns false so load balancers stop
  sending traffic. Make sure scheduled and background jobs stop cleanly too.
- **Idempotency** for message consumers and retried endpoints, because at-least-once delivery means
  duplicates will happen.

## 6. JVM in containers

```
JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
```

- **Heap sizing**: the JVM is container-aware. Size the heap as a percentage of the container limit,
  and leave headroom for metaspace, thread stacks, direct buffers, and the code cache.
- **Fail fast on OOM** (`-XX:+ExitOnOutOfMemoryError`), so the orchestrator restarts a broken
  instance instead of keeping a half-alive one.
- **CPU and GC ergonomics**: with fewer than 2 CPUs (or under about 1.8 GB of memory) the JVM picks
  Serial GC. Give services at least 2 CPUs, or set `-XX:+UseG1GC` explicitly. Very low-latency services
  can evaluate ZGC (generational by default since Java 23).
- **Compact object headers** (`-XX:+UseCompactObjectHeaders`, off by default in JDK 25) can cut heap
  usage for object-heavy workloads. Measure before enabling.
- **Startup**: the JDK 25 AOT cache (`-XX:AOTCacheOutput` for a training run, `-XX:AOTCache` in
  production) speeds startup and warm-up. Spring documents the workflow in its "JVM AOT Cache" section.
  GraalVM native images (GraalVM 25+ for Boot 4) trade build time and some dynamism for very fast startup.
- Use a **JRE base image**, not a full JDK, and run as a **non-root** user.

## 7. Building and shipping images

- **Buildpacks**: `./mvnw spring-boot:build-image` (or Gradle `bootBuildImage`) produces an
  OCI image with layered dependencies, a non-root user, and memory-calculator defaults. It is the
  lowest-effort good default.
- **Custom Dockerfile**: use a multi-stage build, extract the layered jar (`java -Djarmode=tools`; see
  the Boot reference "Efficient deployments") so dependency layers are cached between releases, use a
  JRE base image, and pin base images by digest.
- **Supply chain**: scan images in CI, sign them if your platform supports it, and keep base images
  patched through automated rebuilds.

## 8. Toolchain and static analysis

| Tool | Purpose |
|---|---|
| Maven/Gradle **wrapper** | Reproducible builds with a pinned build tool version |
| `javac -Xlint:all` (then `-Werror` once clean) | Catch raw types, unchecked casts, deprecations, fallthrough |
| **Spotless** + google-java-format or palantir-java-format | Formatting is automated, never debated in review |
| **Error Prone** | Compile-time detection of common Java bug patterns |
| **NullAway** with **JSpecify** | Compile-time null safety; Spring Framework itself is checked this way |
| SpotBugs / Checkstyle / Sonar | Optional extra analysis; enable rules the team actually acts on |
| **OpenRewrite** | Automated migrations (Boot 3 → 4, JUnit 4 → Jupiter, Java version upgrades) |
| JaCoCo, PIT | Coverage and mutation testing (see `testing.md`) |
| Renovate / Dependabot, OWASP Dependency-Check or equivalent, CycloneDX | Updates, vulnerabilities, SBOM |

JSpecify null-safety, as recommended by Spring for Boot 4 applications:

```java
// src/main/java/com/example/shop/ordering/package-info.java
@NullMarked
package com.example.shop.ordering;

import org.jspecify.annotations.NullMarked;
```

```java
public Optional<Order> findOpenOrder(UUID customerId) { ... }          // absence via Optional
public @Nullable String trackingNumber() { return trackingNumber; }    // null is a legal value here
```

Inside `@NullMarked` code everything is non-null unless annotated `@Nullable`. NullAway then rejects
unchecked dereferences at compile time. Configure NullAway following its README for your build tool,
in JSpecify mode, checking only `@NullMarked` code.

## 9. CI quality gates

A pull request merges only when:
1. it compiles with warnings treated as errors (once the codebase is clean), formatting is verified,
   and static analysis passes,
2. unit, slice, and architecture tests pass,
3. integration tests with Testcontainers pass,
4. coverage on domain code stays at or above the agreed floor,
5. the dependency and container image scans show no unaccepted high or critical vulnerabilities,
6. migrations apply cleanly to a fresh database **and** to a copy of the current schema.

Keep the pipeline fast (parallel jobs, cached dependencies, Testcontainers reuse) so people don't
bypass it.

## 10. Engineering workflow

- **Small pull requests** with one purpose each. Large mixed changes hide bugs from reviewers.
- **Review for correctness, security, and design first**; style is the formatter's job.
- **Definition of done**: tests, migration, configuration documented, metrics/logs for the new path,
  and the ADR updated if a significant decision changed.
- **README** explains how to build, run locally (Docker Compose or Testcontainers dev mode), and test.
- **API documentation** generated from code (springdoc-openapi in a Boot 4-compatible version, or
  Spring REST Docs), so docs can't drift from the implementation.
- **Feature flags** for risky releases; dark-launch, then enable gradually.
