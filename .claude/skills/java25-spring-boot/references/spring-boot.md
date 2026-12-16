# Spring Boot 4 / Spring Framework 7

Target: Spring Boot 4.1.x, Spring Framework 7.0.x, Spring Security 7, Jakarta EE 11. Sources: the
official Spring Boot 4.0 release notes and migration guide, and the Spring Framework 7.0 release notes.
On a Boot 3.5 project, apply the 3.5 column of the migration table in section 14 instead.

## Contents
1. Project setup
2. Dependency injection
3. Configuration properties
4. Web layer: controllers, DTOs, validation, status codes
5. Error handling with ProblemDetail
6. API versioning
7. HTTP clients
8. Resilience: retry and concurrency limits
9. Security
10. Jackson 3
11. Events, async work, scheduling
12. Caching
13. Virtual threads and pools
14. Migrating from Boot 3.5

## 1. Project setup

Boot 4 is modular: each technology has its own module (`spring-boot-<tech>`, root package
`org.springframework.boot.<tech>`), its own starter (`spring-boot-starter-<tech>`), and a test starter
(`spring-boot-starter-<tech>-test`). Test starters bring `spring-boot-starter-test` transitively, so
list the test starters of the technologies under test instead of the generic one.

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.1.1</version> <!-- use the latest 4.1.x patch -->
</parent>

<properties>
    <java.version>25</java.version>
</properties>

<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-webmvc</artifactId>   <!-- not the deprecated -web -->
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-validation</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-jpa</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-flyway</artifactId>   <!-- required in Boot 4 -->
    </dependency>
    <dependency>
        <groupId>org.flywaydb</groupId>
        <artifactId>flyway-database-postgresql</artifactId>
    </dependency>
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-restclient</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-actuator</artifactId>
    </dependency>

    <!-- Tests: one test starter per technology under test -->
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-webmvc-test</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-data-jpa-test</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-testcontainers</artifactId>
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.testcontainers</groupId>
        <artifactId>testcontainers-postgresql</artifactId>   <!-- Testcontainers 2 module name -->
        <scope>test</scope>
    </dependency>
    <dependency>
        <groupId>org.testcontainers</groupId>
        <artifactId>testcontainers-junit-jupiter</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

Notes:
- Other starters you may need: `spring-boot-starter-security` (+ `-security-test`, which `@WithMockUser`
  now requires), `spring-boot-starter-security-oauth2-resource-server`, `spring-boot-starter-cache`,
  `spring-boot-starter-opentelemetry`, and `spring-boot-starter-aspectj` (formerly `-aop`, needed for
  annotation aspects such as Micrometer's `@Timed`).
- The parent POM compiles with `-parameters`, which Spring relies on for parameter-name binding. Keep
  it if you don't use the parent.
- Optional Maven dependencies are no longer packaged into the uber jar.

## 2. Dependency injection

- **Constructor injection, one constructor, no `@Autowired`.** Dependencies are `final` and visible in
  the signature, and tests can construct the class with plain `new`.
- **Program to interfaces at real seams** (ports, strategies), not by reflex. A concrete
  `@Service` with one implementation needs no interface.
- **Package-private beans** are fine and keep feature internals hidden.
- **`@Bean` methods** declare the most specific return type. For conditional or multiple registrations,
  Spring Framework 7's `BeanRegistrar` replaces clever `@Bean` tricks.
- **Avoid circular dependencies.** They signal tangled responsibilities; extract the shared piece or
  publish an event instead.
- Inject a **`Clock`** bean (`Clock.systemUTC()`) wherever code reads the current time.

```java
@Service
class PriceComparisonService {
    private final PriceRepository prices;
    private final StoreDirectory stores;
    private final Clock clock;

    PriceComparisonService(PriceRepository prices, StoreDirectory stores, Clock clock) {
        this.prices = prices;
        this.stores = stores;
        this.clock = clock;
    }
}
```

## 3. Configuration properties

Bind configuration to **validated records**, scanned once. Invalid configuration then fails at startup
instead of as a `NullPointerException` hours later.

```java
@ConfigurationProperties(prefix = "shop.pricing")
@Validated
public record PricingProperties(
        @NotNull @DecimalMin("0.0") BigDecimal vatRate,
        @NotNull Duration cacheTtl,
        @Min(1) int maxStoresPerComparison) {}

@SpringBootApplication
@ConfigurationPropertiesScan
public class ShopApplication {
    public static void main(String[] args) {
        SpringApplication.run(ShopApplication.class, args);
    }
}
```

```yaml
shop:
  pricing:
    vat-rate: 0.25
    cache-ttl: 10m
    max-stores-per-comparison: 20
```

- Prefer one properties record per feature over scattered `@Value("${...}")` strings.
- Secrets come from the environment or a secret store (Kubernetes secrets via
  `spring.config.import=configtree:`, Vault, the cloud provider's secret manager), never from committed
  files.
- Keep profiles few (`local`, `test`, `prod`). Profile-specific behavior hidden in code is hard to test.

## 4. Web layer: controllers, DTOs, validation, status codes

Controllers translate HTTP to application calls and back. No business rules, no repositories, no
entities in requests or responses.

```java
public record CreateOrderRequest(
        @NotNull UUID customerId,
        @NotEmpty List<@Valid LineItemRequest> items) {}

public record LineItemRequest(@NotBlank String sku, @Positive int quantity) {}

public record OrderResponse(UUID id, String status, BigDecimal total) {}

public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(page.getContent(), page.getNumber(), page.getSize(), page.getTotalElements());
    }
}

@RestController
@RequestMapping("/api/orders")
class OrderController {
    private final OrderService orders;

    OrderController(OrderService orders) {
        this.orders = orders;
    }

    @GetMapping("/{id}")
    OrderResponse get(@PathVariable UUID id) {
        return orders.get(id);                       // missing → OrderNotFoundException → 404
    }

    @GetMapping
    PageResponse<OrderResponse> list(@RequestParam UUID customerId,
                                     @PageableDefault(size = 20, sort = "createdAt") Pageable pageable) {
        return PageResponse.from(orders.list(customerId, pageable));
    }

    @PostMapping
    ResponseEntity<OrderResponse> create(@Valid @RequestBody CreateOrderRequest request,
                                         UriComponentsBuilder uriBuilder) {
        var created = orders.create(request);
        var location = uriBuilder.path("/api/orders/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);   // 201 + Location
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void cancel(@PathVariable UUID id) {
        orders.cancel(id);
    }
}
```

Rules:
- **Status codes**: 200 read, 201 + `Location` create, 204 no body, 400 validation, 401/403 auth,
  404 missing, 409 conflict (illegal state, optimistic lock), 422 when the request is valid but violates
  a business rule (choose 409 or 422 and stay consistent), 503 when a dependency is down.
- **Return your own page record** (as above) rather than serializing Spring Data's `Page`
  implementation, so the JSON contract stays stable across upgrades.
- **Cap page sizes** (`spring.data.web.pageable.max-page-size`) so a client can't request a million
  rows.
- **Idempotency** for retried POSTs that create resources: accept an `Idempotency-Key` header and store
  processed keys.

## 5. Error handling with ProblemDetail

Use RFC 9457 problem details (the successor of RFC 7807) everywhere, mapped centrally. Enable Spring
MVC's built-in exceptions as problem details with `spring.mvc.problemdetails.enabled=true`, and map your
domain exceptions in one advice.

```java
@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler(OrderNotFoundException.class)
    ProblemDetail notFound(OrderNotFoundException ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setType(URI.create("https://errors.example.com/order-not-found"));
        return problem;
    }

    @ExceptionHandler(InsufficientStockException.class)
    ProblemDetail insufficientStock(InsufficientStockException ex) {
        var problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Insufficient stock");
        problem.setProperty("sku", ex.sku());
        problem.setProperty("available", ex.available());
        return problem;
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail concurrentModification() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "The resource was modified concurrently; retry");
    }
}
```

- Never expose stack traces, SQL, or internal class names. `server.error.include-stacktrace` defaults
  to `never`; keep it that way.
- Give each error type a stable `type` URI or code that clients can rely on, rather than parsing
  messages.
- Log unexpected exceptions (500s) once, at this boundary, with the trace ID. Don't log expected 4xx
  outcomes as errors.

## 6. API versioning

Spring Framework 7 versions APIs natively, and Boot 4 auto-configures it.

```properties
spring.mvc.apiversion.use.header=API-Version
```

```java
@RestController
@RequestMapping("/api/products")
class ProductController {

    @GetMapping(path = "/{sku}", version = "1.0")
    ProductV1 productV1(@PathVariable String sku) { /* ... */ }

    @GetMapping(path = "/{sku}", version = "1.1+")       // 1.1 and every later version
    ProductV2 productV2(@PathVariable String sku) { /* ... */ }
}
```

- Versions can come from a header, a query parameter, a media-type parameter, or a path segment.
  `WebMvcConfigurer#configureApiVersioning` gives full control.
- An unsupported or missing version results in 400 by default. You can make the version optional with
  a default.
- Deprecated versions can advertise `Deprecation` and `Sunset` headers (RFC 9745 / RFC 8594) through
  an `ApiVersionDeprecationHandler`.
- Clients set versions via `ApiVersionInserter` on `RestClient`, or `@GetExchange(version = "1.1")` on
  HTTP service interfaces.

## 7. HTTP clients

`RestTemplate` is deprecated in the Spring Framework 7 documentation and will be marked `@Deprecated`
in 7.1. For new code use **`RestClient`** (fluent, synchronous; ideal with virtual threads) or
**HTTP service interfaces** (declarative).

```java
@Configuration(proxyBeanMethods = false)
class CatalogClientConfig {

    @Bean
    RestClient catalogRestClient(RestClient.Builder builder, CatalogClientProperties properties) {
        var httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return builder
            .baseUrl(properties.baseUrl())
            .requestFactory(requestFactory)
            .build();
    }
}
```

```java
@HttpExchange("/products")
public interface CatalogClient {

    @GetExchange("/{sku}")
    ProductDto product(@PathVariable String sku);

    @PostExchange
    ProductDto create(@RequestBody CreateProductDto product);
}

@Configuration(proxyBeanMethods = false)
@ImportHttpServices(group = "catalog", types = CatalogClient.class)
class HttpServicesConfig {

    @Bean
    RestClientHttpServiceGroupConfigurer catalogGroup() {
        return groups -> groups.filterByName("catalog")
            .forEachClient((group, builder) -> builder
                .baseUrl("https://catalog.internal.example.com")
                .defaultHeader("User-Agent", "shop"));
    }
}
```

Rules for every outbound call:
- **Timeouts always**: connect and read. A missing timeout turns a slow dependency into your outage.
- **Map errors** to domain outcomes in the adapter (`onStatus(...)` handlers). Don't leak
  `HttpClientErrorException` into the domain.
- **Retry only idempotent requests** (GET, PUT, or POSTs with an idempotency key), with backoff and
  jitter (section 8).
- With `spring.threads.virtual.enabled=true`, Boot 4 configures JDK-`HttpClient`-based clients to use
  virtual threads.

## 8. Resilience: retry and concurrency limits

Retry and concurrency throttling moved from the separate `spring-retry` project into core Spring
(`org.springframework.core.retry`, plus annotations in `spring-context`). Boot 4 no longer manages a
`spring-retry` version.

```java
@Configuration(proxyBeanMethods = false)
@EnableResilientMethods
class ResilienceConfig {}

@Service
class PriceFeedClient {
    private final RestClient restClient;

    PriceFeedClient(RestClient restClient) {
        this.restClient = restClient;
    }

    @Retryable(
        includes = {ResourceAccessException.class, HttpServerErrorException.class},
        maxRetries = 3,          // total attempts = 1 + 3
        delay = 200,             // ms before the first retry
        multiplier = 2,          // exponential backoff
        jitter = 100,            // spreads retries so clients don't stampede
        maxDelay = 2_000)
    @ConcurrencyLimit(8)         // at most 8 concurrent calls into this fragile API
    public PriceFeed fetch(String chainCode) {
        return restClient.get().uri("/feeds/{chain}", chainCode).retrieve().body(PriceFeed.class);
    }
}
```

- `@Retryable` without attributes retries any exception up to 3 times with a 1-second delay. Always
  narrow it with `includes`.
- It also decorates reactive return types with an equivalent Reactor retry spec.
- **Retry outside transactions.** Annotate a method that *calls* the `@Transactional` service, so each
  attempt runs in a fresh transaction (the classic case is retrying on `OptimisticLockingFailureException`).
- **Never retry non-idempotent operations** (charging a card, sending an e-mail) unless they carry an
  idempotency key.
- For programmatic control, use `RetryTemplate` with a `RetryPolicy`. Circuit breakers are not in core
  Spring; use Resilience4j or Spring Cloud Circuit Breaker when you need one.

## 9. Security

Spring Security 7 removed the deprecated DSL pieces (`and()`, `authorizeRequests()`), added
multi-factor authentication support and `csrf.spa()`, and moved Spring Authorization Server into Spring
Security. Configure everything explicitly.

```java
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
class SecurityConfig {

    @Bean
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        http
            .securityMatcher("/api/**")
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.GET, "/api/public/**").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .csrf(csrf -> csrf.disable());  // stateless bearer-token API: no cookies, so no CSRF exposure
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder(); // bcrypt today, upgradable later
    }
}
```

- **CSRF**: Spring Security has protected unsafe methods (POST, PUT, PATCH, DELETE) by default for many
  versions; this is not new in 7. Disable it only for stateless, token-authenticated APIs. For browser
  apps with session cookies keep it, and for single-page apps use `csrf(csrf -> csrf.spa())`.
- **Tokens**: use the OAuth2 resource server (`spring-boot-starter-security-oauth2-resource-server`)
  with your identity provider. Don't parse or validate JWTs by hand.
- **Object-level authorization** happens in the service: check that the current user owns or may access
  *this* record. Path rules alone don't stop someone from requesting `/orders/{someone-else's-id}`.
  Return 404 rather than 403 when existence itself is sensitive.
- **Method security**: `@PreAuthorize("hasRole('ADMIN')")` for role checks, and explicit ownership
  checks in code for data rules.
- **CORS**: configure allowed origins explicitly (a `CorsConfigurationSource` bean). Never combine
  `*` with credentials.
- **Actuator**: expose only what is needed, ideally on a separate management port. See
  `production-readiness.md`.

## 10. Jackson 3

Boot 4 and Spring Framework 7 default to Jackson 3. Jackson 2 support is deprecated (Spring plans to
disable its auto-detection in 7.1 and remove it in 7.2).

- Packages and group IDs moved from `com.fasterxml.jackson` to **`tools.jackson`**. The annotations
  (`@JsonProperty`, `@JsonIgnore`, `@JsonView`, and so on) stay in `com.fasterxml.jackson.annotation`.
- Customize the auto-configured mapper with a **`JsonMapperBuilderCustomizer`** (formerly
  `Jackson2ObjectMapperBuilderCustomizer`). To replace it, define a **`JsonMapper`** bean; an
  `ObjectMapper` bean is no longer enough.
- `@JsonComponent` is now `@JacksonComponent`, and `@JsonMixin` is now `@JacksonMixin`.
- `spring.jackson.read.*` / `write.*` moved under `spring.jackson.json.read` / `.write`.
- Boot 4 registers every Jackson module found on the classpath (disable with
  `spring.jackson.find-and-add-modules=false`).
- During a migration, `spring.jackson.use-jackson2-defaults=true` approximates Boot 3 behavior. Treat it
  as temporary.

```java
@Bean
JsonMapperBuilderCustomizer jsonCustomizer() {
    return builder -> builder.enable(SerializationFeature.INDENT_OUTPUT);  // tools.jackson.databind
}
```

## 11. Events, async work, scheduling

- **Events**: publish with `ApplicationEventPublisher` inside the transaction, and handle side effects
  with `@TransactionalEventListener(phase = AFTER_COMMIT)`. For reliability across crashes use Spring
  Modulith's event publication registry (see `architecture.md`).
- **`@Async`**: enable with `@EnableAsync`. Return `CompletableFuture<T>` so failures are observable.
  Exceptions from `void` async methods only reach an `AsyncUncaughtExceptionHandler`. With virtual
  threads enabled, Boot backs async execution with virtual threads.
- **`@Scheduled`**: enable with `@EnableScheduling`, and set an explicit `zone` for cron
  (`@Scheduled(cron = "0 15 8 * * *", zone = "Europe/Zagreb")`). Jobs must be **idempotent**. With more
  than one instance, prevent duplicate runs with a distributed lock (for example ShedLock) or run the
  scheduler in a single dedicated instance.
- Calling `@Async`, `@Transactional`, `@Cacheable`, or `@Retryable` methods **from the same class
  bypasses the proxy**, and the annotation silently does nothing. Move the method to another bean.

## 12. Caching

```java
@Configuration(proxyBeanMethods = false)
@EnableCaching
class CacheConfig {}

@Service
class ProductQueries {
    private final ProductRepository products;

    ProductQueries(ProductRepository products) {
        this.products = products;
    }

    @Cacheable(cacheNames = "products", key = "#sku")
    public ProductView bySku(String sku) {
        return products.findViewBySku(sku).orElseThrow(() -> new ProductNotFoundException(sku));
    }

    @CacheEvict(cacheNames = "products", key = "#sku")
    public void evict(String sku) {
        // called after the product changes
    }
}
```

```properties
spring.cache.cache-names=products
spring.cache.caffeine.spec=maximumSize=10000,expireAfterWrite=10m
```

- Use `spring-boot-starter-cache` plus Caffeine for in-process caching, or Redis for shared caches.
- **Cache immutable DTOs or records, never JPA entities** (lazy proxies and shared mutable state).
- Every cache needs a bound **and** an expiry, and a clear eviction story on writes.

## 13. Virtual threads and pools

```properties
spring.threads.virtual.enabled=true
spring.datasource.hikari.maximum-pool-size=20
```

- Virtual threads make request handling scale for blocking I/O without reactive code.
- They also remove the implicit throttle that a bounded Tomcat pool used to provide. Downstream limits
  now matter: size the JDBC pool for **the database**, not for request concurrency, and protect fragile
  dependencies with `@ConcurrencyLimit`.
- Don't introduce reactive WebFlux just for throughput. Use it only when you need streaming or
  backpressure semantics.

## 14. Migrating from Boot 3.5

Recommended path (from the official migration guide):
1. Upgrade to the **latest 3.5.x** first and remove all deprecation warnings. APIs deprecated in 3.x
   are removed in 4.0.
2. Check third-party compatibility, including Spring Cloud (2025.1 aligns with Boot 4) and
   springdoc-openapi.
3. Bump to Boot 4. Add `spring-boot-properties-migrator` temporarily (runtime scope) to find renamed
   properties.
4. If the build breaks broadly, use the **classic starters** (`spring-boot-starter-classic`,
   `spring-boot-starter-test-classic`) as an intermediate step, fix imports, then switch to the modular
   starters.
5. Use **OpenRewrite** Boot 4 recipes (for example the `@MockBean` → `@MockitoBean` replacement) for the
   mechanical changes.

| Area | Boot 3.5 | Boot 4.x |
|---|---|---|
| Web starter | `spring-boot-starter-web` | `spring-boot-starter-webmvc` |
| Flyway / Liquibase | the vendor dependency was enough | `spring-boot-starter-flyway` / `-liquibase` |
| AOP | `spring-boot-starter-aop` | `spring-boot-starter-aspectj` |
| Test mocks | `@MockBean`, `@SpyBean` | `@MockitoBean`, `@MockitoSpyBean` (not allowed in `@Configuration` classes; declare them on the test class or a meta-annotation) |
| Mockito `@Mock`/`@Captor` in Spring tests | worked via a Boot listener | use `MockitoExtension` |
| MockMvc in `@SpringBootTest` | implicit | `@AutoConfigureMockMvc` |
| `TestRestTemplate` | implicit with a web environment | `@AutoConfigureTestRestTemplate`, or better `RestTestClient` via `@AutoConfigureRestTestClient` |
| JSON | Jackson 2 | Jackson 3 (`tools.jackson`; annotations unchanged) |
| Message converters | `HttpMessageConverters` bean | `ServerHttpMessageConvertersCustomizer` / `ClientHttpMessageConvertersCustomizer` |
| Retry | `spring-retry` | core `@Retryable`, `@ConcurrencyLimit`, `RetryTemplate` |
| Security DSL | `and()`, `authorizeRequests()` | lambda DSL, `authorizeHttpRequests()` only |
| Null-safety annotations | `org.springframework.lang` | JSpecify (`org.jspecify.annotations`) |
| `javax.annotation`, `javax.inject` | tolerated | unsupported (use `jakarta.*`) |
| `@EntityScan` | `org.springframework.boot.autoconfigure.domain` | `org.springframework.boot.persistence.autoconfigure` |
| Embedded server | Tomcat, Jetty, Undertow | Tomcat 11, Jetty 12.1 |
| Health probes | opt-in | liveness/readiness on by default |
| DevTools LiveReload | on | off by default |
| Executable "launch script" jars | supported | removed (run with `java -jar`) |
