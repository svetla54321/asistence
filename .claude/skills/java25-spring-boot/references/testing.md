# Testing (JUnit 6, AssertJ, Mockito, Spring Boot 4, Testcontainers 2)

## Contents
1. Strategy
2. Unit tests: structure and naming
3. AssertJ
4. Mockito
5. Mockito agent on Java 21+
6. Spring test slices in Boot 4
7. Controller tests: RestTestClient and MockMvcTester
8. Persistence tests with Testcontainers 2
9. Full integration tests
10. Determinism: time, async, data
11. Keeping the Spring test suite fast
12. Architecture and coverage

## 1. Strategy

| Level | Tooling | Share | Tests |
|---|---|---|---|
| Unit | JUnit 6 + AssertJ (+ Mockito at boundaries) | most | Domain rules, value objects, services with fakes |
| Slice | `@WebMvcTest`, `@DataJpaTest`, `@JsonTest` | some | HTTP mapping and validation, queries, serialization |
| Integration | `@SpringBootTest` + Testcontainers | few | Wiring, transactions, migrations, security end to end |
| Architecture | ArchUnit, Spring Modulith | a handful | Structure rules, module boundaries |

- Test **behavior through public APIs**, not private methods or implementation details.
- Every bug fix starts with a failing test that reproduces it.
- Put each assertion at the **cheapest level that gives confidence**. Business rules don't need a
  Spring context.
- Don't test the framework (that `@GetMapping` maps) or trivial getters.

## 2. Unit tests: structure and naming

JUnit 6 (required by Spring Framework 7) keeps the Jupiter programming model (`org.junit.jupiter.api`),
so tests written for JUnit 5 Jupiter generally run unchanged. JUnit 4 support in the Spring
TestContext Framework is deprecated; migrate remaining JUnit 4 tests.

```java
class OrderTest {

    private final Clock clock = Clock.fixed(Instant.parse("2026-03-01T09:00:00Z"), ZoneOffset.UTC);

    @Test
    void shouldAccumulateTotalWhenLinesAreAdded() {
        // Arrange
        var order = Order.place(UUID.randomUUID(), clock);

        // Act
        order.addLine("SKU-1", 2, new BigDecimal("1.50"));
        order.addLine("SKU-2", 1, new BigDecimal("4.00"));

        // Assert
        assertThat(order.total()).isEqualByComparingTo("7.00");
    }

    @Test
    void shouldRejectConfirmationWhenOrderIsEmpty() {
        var order = Order.place(UUID.randomUUID(), clock);

        assertThatThrownBy(order::confirm)
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("empty");
    }

    @Nested
    class WhenConfirmed {
        @Test
        void shouldRejectNewLines() {
            var order = Order.place(UUID.randomUUID(), clock);
            order.addLine("SKU-1", 1, new BigDecimal("9.99"));
            order.confirm();

            assertThatThrownBy(() -> order.addLine("SKU-2", 1, BigDecimal.ONE))
                .isInstanceOf(IllegalStateException.class);
        }
    }
}
```

```java
class DiscountPolicyTest {

    @ParameterizedTest(name = "{1}% off {0} = {2}")
    @CsvSource({
        "100.00,  0, 100.00",
        "100.00, 10,  90.00",
        " 19.99, 25,  14.99"
    })
    void shouldApplyPercentageDiscount(BigDecimal subtotal, int percent, BigDecimal expected) {
        assertThat(DiscountPolicy.percentage(percent).apply(subtotal)).isEqualByComparingTo(expected);
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 101})
    void shouldRejectInvalidPercentage(int percent) {
        assertThatIllegalArgumentException().isThrownBy(() -> DiscountPolicy.percentage(percent));
    }
}
```

Conventions:
- Names describe behavior: `should<Outcome>When<Condition>`. `@DisplayName` is optional.
- **Arrange / Act / Assert**, with one behavior per test. Several assertions about the same outcome
  are fine.
- `@Nested` classes group scenarios that share setup.
- Test classes and methods can be package-private.

## 3. AssertJ

```java
assertThat(results)
    .hasSize(3)
    .extracting(StorePrice::chain)
    .containsExactly("LIDL", "KAUFLAND", "KONZUM");

assertThat(actualOrder)
    .usingRecursiveComparison()
    .ignoringFields("id", "createdAt")
    .isEqualTo(expectedOrder);

assertThat(repository.findById(id)).hasValueSatisfying(order ->
    assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED));

assertSoftly(softly -> {                      // reports every failure, not just the first
    softly.assertThat(response.status()).isEqualTo("CONFIRMED");
    softly.assertThat(response.total()).isEqualByComparingTo("49.99");
});
```

- Use `isEqualByComparingTo` for `BigDecimal` (scale-insensitive), not `isEqualTo`.
- Use `usingRecursiveComparison()` for object graphs instead of overriding `equals` for tests.
- Prefer AssertJ to Hamcrest or raw JUnit assertions: better failure messages and discoverable API.

## 4. Mockito

- **Mock at the boundaries you own**: ports (`PaymentGateway`), repositories when testing a service in
  isolation, the event publisher. Don't mock value objects, collections, or the code under test.
- **Don't mock types you don't own** (vendor SDKs, `RestClient`). Wrap them in an adapter, mock the
  adapter in unit tests, and test the adapter against a fake server (WireMock or MockWebServer).
- **Prefer explicit construction** over `@InjectMocks`: it fails at compile time when the constructor
  changes.
- `MockitoExtension` uses **strict stubs**: unused stubbings fail the test, which keeps tests honest.
- Verify interactions only when the interaction *is* the behavior (an event published, a payment
  charged). Otherwise assert on results or state.

```java
@ExtendWith(MockitoExtension.class)
class ConfirmOrderTransactionTest {

    @Mock
    OrderRepository orders;

    ConfirmOrderTransaction transaction;

    @BeforeEach
    void setUp() {
        transaction = new ConfirmOrderTransaction(orders);
    }

    @Test
    void shouldConfirmPendingOrder() {
        var order = OrderFixtures.pendingOrderWithOneLine();
        when(orders.findWithLinesById(order.id())).thenReturn(Optional.of(order));

        transaction.confirm(order.id());

        assertThat(order.status()).isEqualTo(OrderStatus.CONFIRMED);
    }

    @Test
    void shouldFailWhenOrderDoesNotExist() {
        var id = UUID.randomUUID();
        when(orders.findWithLinesById(id)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> transaction.confirm(id)).isInstanceOf(OrderNotFoundException.class);
    }
}
```

## 5. Mockito agent on Java 21+

Mockito's inline mock maker attaches a Java agent at runtime. On Java 21+ this prints a warning that
dynamic agent loading will be disallowed in a future JDK, and some newer setups already fail. Load
Mockito explicitly as an agent:

```xml
<properties>
    <argLine/>   <!-- empty default so @{argLine} resolves even when no other plugin sets it -->
</properties>

<build>
    <plugins>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-dependency-plugin</artifactId>
            <executions>
                <execution>
                    <goals>
                        <goal>properties</goal>   <!-- exposes ${org.mockito:mockito-core:jar} -->
                    </goals>
                </execution>
            </executions>
        </plugin>
        <plugin>
            <groupId>org.apache.maven.plugins</groupId>
            <artifactId>maven-surefire-plugin</artifactId>
            <configuration>
                <argLine>@{argLine} -javaagent:${org.mockito:mockito-core:jar}</argLine>
            </configuration>
        </plugin>
        <!-- add the same <argLine> to maven-failsafe-plugin for integration tests -->
    </plugins>
</build>
```

```kotlin
// build.gradle.kts
val mockitoAgent = configurations.create("mockitoAgent")

dependencies {
    testImplementation("org.mockito:mockito-core")
    mockitoAgent("org.mockito:mockito-core") { isTransitive = false }
}

tasks.test {
    jvmArgs("-javaagent:${mockitoAgent.asPath}")
}
```

## 6. Spring test slices in Boot 4

Boot 4's modular test infrastructure means:
- Add the **test starter of each technology under test** (`spring-boot-starter-webmvc-test`,
  `spring-boot-starter-data-jpa-test`, `spring-boot-starter-security-test`, ...). They bring
  `spring-boot-starter-test`.
- Slice annotations live in technology-specific packages
  (`org.springframework.boot.<technology>.test...`). Let the IDE resolve imports after upgrading.
- **`@MockitoBean` / `@MockitoSpyBean`** (from `org.springframework.test.context.bean.override.mockito`)
  replace the removed `@MockBean` / `@SpyBean`. They are allowed on test-class fields, or as
  type-level declarations (`@MockitoBean(types = {OrderService.class})`) on the test class or a custom
  meta-annotation, but **not inside `@Configuration` classes**.
- `@TestBean` overrides a bean with a static factory method when you want a fake, not a mock.
- **`@SpringBootTest` no longer sets up MockMvc implicitly.** Add `@AutoConfigureMockMvc`, or
  `@AutoConfigureRestTestClient`.
- `@WithMockUser` needs `spring-boot-starter-security-test`.

## 7. Controller tests: RestTestClient and MockMvcTester

`RestTestClient` (new in Spring Framework 7) is a synchronous `WebTestClient`. It works against MockMvc
in a slice, or against a real server in an integration test, with the same fluent API.

```java
@WebMvcTest(OrderController.class)
@AutoConfigureRestTestClient
class OrderControllerTest {

    @Autowired
    RestTestClient client;

    @MockitoBean
    OrderService orderService;

    @Test
    void shouldReturnOrder() {
        var id = UUID.randomUUID();
        when(orderService.get(id)).thenReturn(new OrderResponse(id, "CONFIRMED", new BigDecimal("49.99")));

        client.get().uri("/api/orders/{id}", id)
            .exchange()
            .expectStatus().isOk()
            .expectBody()
            .jsonPath("$.status").isEqualTo("CONFIRMED")
            .jsonPath("$.total").isEqualTo(49.99);
    }

    @Test
    void shouldReturnProblemDetailWhenOrderIsMissing() {
        var id = UUID.randomUUID();
        when(orderService.get(id)).thenThrow(new OrderNotFoundException(id));

        client.get().uri("/api/orders/{id}", id)
            .exchange()
            .expectStatus().isNotFound()
            .expectBody()
            .jsonPath("$.title").isEqualTo("Not Found");
    }

    @Test
    void shouldRejectInvalidRequest() {
        client.post().uri("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""
                {"customerId": null, "items": []}
                """)
            .exchange()
            .expectStatus().isBadRequest();
    }
}
```

`MockMvcTester` (since Spring Framework 6.2) offers AssertJ-style assertions on MockMvc, and suits teams
that want all assertions in AssertJ:

```java
@WebMvcTest(OrderController.class)
class OrderControllerMockMvcTesterTest {

    @Autowired
    MockMvcTester mvc;

    @MockitoBean
    OrderService orderService;

    @Test
    void shouldReturnNotFoundForUnknownOrder() {
        var id = UUID.randomUUID();
        when(orderService.get(id)).thenThrow(new OrderNotFoundException(id));

        assertThat(mvc.get().uri("/api/orders/{id}", id)).hasStatus(HttpStatus.NOT_FOUND);
    }
}
```

What to cover in controller tests: status codes, the response shape (the JSON contract), validation
errors, the error mapping, and security rules. Business logic is mocked here and tested in unit tests.

## 8. Persistence tests with Testcontainers 2

Test against the same database engine as production. H2's SQL dialect hides real bugs (JSON types,
window functions, `ON CONFLICT`, locking, migrations).

Testcontainers 2 renamed modules (`testcontainers-postgresql`, `testcontainers-junit-jupiter`), moved
container classes to `org.testcontainers.<module>` (for example
`org.testcontainers.postgresql.PostgreSQLContainer`), and dropped no-arg constructors, so always pass an
image. Spring Boot's **`@ServiceConnection`** derives the connection properties from the container, with
no `@DynamicPropertySource` boilerplate.

```java
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17-alpine");   // pin the same major version as prod
    }
}
```

```java
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class OrderRepositoryTest {

    @Autowired
    OrderRepository orders;

    @Autowired
    TestEntityManager entityManager;

    private final Clock clock = Clock.fixed(Instant.parse("2026-03-01T09:00:00Z"), ZoneOffset.UTC);

    @Test
    void shouldLoadOrderWithLinesInOneQuery() {
        var order = Order.place(UUID.randomUUID(), clock);
        order.addLine("SKU-1", 2, new BigDecimal("1.50"));
        orders.save(order);
        entityManager.flush();
        entityManager.clear();                         // force a real reload from the database

        var loaded = orders.findWithLinesById(order.id()).orElseThrow();

        assertThat(loaded.lines()).hasSize(1);
        assertThat(loaded.total()).isEqualByComparingTo("3.00");
    }
}
```

- `@DataJpaTest` runs each test in a transaction that is rolled back, so tests stay isolated without
  cleanup code.
- Flyway runs inside the slice when `spring-boot-starter-flyway` is on the classpath, so repository
  tests also verify the migrations.
- Reuse one container definition (the shared `@TestConfiguration`) across the suite so Spring's context
  cache can reuse the context and container.

## 9. Full integration tests

```java
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureRestTestClient
@Import(TestcontainersConfiguration.class)
class PlaceOrderIntegrationTest {

    @Autowired
    RestTestClient client;

    @Test
    void shouldPlaceOrderEndToEnd() {
        client.post().uri("/api/orders")
            .contentType(MediaType.APPLICATION_JSON)
            .body("""
                {"customerId": "6f1c2a7e-3b7d-4e0a-9a43-0d2f6c1b5e11",
                 "items": [{"sku": "SKU-1", "quantity": 2}]}
                """)
            .exchange()
            .expectStatus().isCreated()
            .expectHeader().exists("Location");
    }
}
```

- With a real server (`RANDOM_PORT`), the test and the application run in **different threads and
  transactions**, so nothing rolls back automatically. Clean up explicitly (truncate tables in
  `@AfterEach`) or create unique data per test.
- Keep these tests few: one or two per critical journey, covering wiring, security, transactions, and
  serialization together.
- For external HTTP dependencies, run a fake server (WireMock as a Testcontainer or in-process) rather
  than hitting real third parties.

## 10. Determinism: time, async, data

- **Time**: inject `Clock` and use `Clock.fixed(...)` in tests. Never assert against `Instant.now()`.
- **Async**: never `Thread.sleep`. Use Awaitility:

  ```java
  await().atMost(Duration.ofSeconds(5))
      .untilAsserted(() -> assertThat(mailbox.sentTo("customer@example.com")).hasSize(1));
  ```

- **Randomness**: use fixed seeds, or generated data that doesn't influence assertions.
- **Order independence**: every test sets up its own data, and tests pass in any order and in parallel.
- **Test data builders or fixtures** keep setup readable and resilient to constructor changes:

  ```java
  final class OrderFixtures {
      private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-03-01T09:00:00Z"), ZoneOffset.UTC);

      private OrderFixtures() {}

      static Order pendingOrderWithOneLine() {
          var order = Order.place(UUID.randomUUID(), CLOCK);
          order.addLine("SKU-1", 1, new BigDecimal("9.99"));
          return order;
      }
  }
  ```

## 11. Keeping the Spring test suite fast

- Spring caches application contexts across test classes **with identical configuration**. Every
  distinct combination of `@MockitoBean`s, properties, profiles, or imports creates a new context.
  Standardize these, for example with a meta-annotation that declares the shared mocks.
- Avoid `@DirtiesContext`; it throws the cached context away.
- Spring Framework 7 **pauses** cached contexts that aren't in use, so background tasks (schedulers,
  listeners) in one cached context don't interfere with tests running against another.
- Prefer slices to `@SpringBootTest`, and plain unit tests to slices.
- Run unit tests with Surefire, and Testcontainers-based tests with Failsafe (`*IT` / `*IntegrationTest`)
  so the fast feedback loop stays fast.

## 12. Architecture and coverage

- Run ArchUnit rules and `ApplicationModules.of(App.class).verify()` with the unit tests (see
  `architecture.md`).
- Track coverage with JaCoCo. Aim for high coverage on domain and application logic (around 80% is a
  sensible floor), and don't chase 100% on configuration or DTOs.
- Coverage shows what ran, not what was verified. For critical domain logic, mutation testing (PIT)
  shows whether the tests would actually catch a bug.
