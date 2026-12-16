# Architecture and Structure

Architecture is the set of decisions that are expensive to change. Make few of them, make them
explicit, and enforce them with tests so they don't erode.

## Contents
1. Package by feature
2. Access control is architecture
3. Domain modeling (pragmatic DDD)
4. Ports and adapters, only where they pay off
5. Modular monolith with Spring Modulith 2.0
6. Reliable cross-module events
7. When to split into services
8. Enforcing the rules with ArchUnit
9. Recording decisions (ADRs)

## 1. Package by feature

Organize by **business capability first**, technical layer second. A feature package holds everything
for one capability, so most changes touch one package and dependencies between features stay visible.

```
com.example.shop
├── ShopApplication.java
├── catalog/                     ← feature (Modulith application module)
│   ├── CatalogService.java      ← public API of the feature
│   ├── ProductView.java         ← public DTO/record used by other features
│   ├── web/                     ← controllers, request/response records
│   ├── domain/                  ← entities, value objects, domain services
│   └── persistence/             ← Spring Data repositories, JdbcClient queries
├── pricing/
├── basket/
├── ordering/
└── shared/                      ← small, stable, truly shared kernel (Money, ids); keep it tiny
```

Guidelines:
- Within a feature, dependencies point inward: `web → application/domain ← persistence`. The domain
  imports neither web nor persistence types.
- Other features talk to a feature only through its top-level public types (a service interface,
  records, events), never through its `domain` or `persistence` subpackages.
- A `shared` package that keeps growing is a design smell. Each addition should be a stable concept
  (money, identifiers), not a dumping ground for utilities.
- For very small apps (one or two features), a flat layered structure is fine. Don't pre-split.

## 2. Access control is architecture

Java's access modifiers are the cheapest boundary enforcement available.

- Make classes **package-private by default**. Only the feature's API types are `public`.
- Spring is happy with package-private beans, controllers, configuration classes, and `@Bean` methods,
  so there is no need to make components `public` for the framework.
- Spring Data repository interfaces can be package-private if only their own feature uses them.
- If something must be `public` only so that a sibling subpackage can reach it, the feature probably
  has too many subpackages. Flatten it, or use Spring Modulith's `internal` convention so the rule is
  verified.

## 3. Domain modeling (pragmatic DDD)

Use the tactical patterns where there are **real business rules**. A CRUD-only feature can stay as
thin services over repositories; ceremony without rules is just cost.

- **Entities** have identity and a lifecycle, and **behavior methods that guard invariants**
  (`order.addLine(...)`, `order.confirm()`). Avoid public setters that let callers break the rules.
- **Value objects** are records with validation (`Money`, `EmailAddress`, `Quantity`, `DateRange`).
  Introduce them at the boundary to remove primitive obsession.
- **Aggregates** are consistency boundaries. One transaction modifies one aggregate. Reference other
  aggregates **by ID**, not by object reference, which also keeps JPA graphs small.
- **Application services** orchestrate a use case: load aggregates, call domain behavior, persist,
  publish events. They hold no business rules themselves.
- **Domain events** describe facts in past tense (`OrderPlaced`, `PriceChanged`) and decouple
  features from each other.
- Use the **ubiquitous language**: class and method names match the words the business uses.

## 4. Ports and adapters, only where they pay off

- **Do** define a domain-owned interface (port) plus an adapter for external systems: payment
  providers, e-mail and SMS, third-party APIs, scrapers, AI services. It isolates vendor types, makes
  failures explicit, and allows fakes in tests.
- **Don't** wrap your own Spring Data repositories in another port layer "for purity". The repository
  interface already is the abstraction; extra mapping layers add cost without reducing risk.
- Keeping JPA annotations on domain entities is a widely accepted trade-off. A separate persistence
  model plus mappers is justified only when the domain model and table structure genuinely diverge.

## 5. Modular monolith with Spring Modulith 2.0

Spring Modulith (2.0 GA November 2025, baseline Spring Boot 4) treats each **direct subpackage of the
application's main package** as an application module and verifies the boundaries:

- Types in a module's base package form its **API**. Subpackages are **internal** and must not be
  accessed by other modules.
- **No cycles** between modules.
- Modules communicate through API calls or, preferably for decoupling, **events**.
- 2.0 adds verification of the module structure on startup, module-specific Flyway migrations, and
  Jackson 3 support for event serialization.

```java
class ModularityTests {

    private final ApplicationModules modules = ApplicationModules.of(ShopApplication.class);

    @Test
    void verifiesModuleBoundaries() {
        modules.verify();   // fails on internal-package access across modules or on cycles
    }

    @Test
    void writesModuleDocumentation() {
        new Documenter(modules).writeDocumentation();   // diagrams and module canvases
    }
}
```

```java
@Component
class ReserveStockOnOrderPlaced {
    private final StockService stock;

    ReserveStockOnOrderPlaced(StockService stock) {
        this.stock = stock;
    }

    // Runs after the publishing transaction commits, asynchronously, in its own transaction.
    @ApplicationModuleListener
    void on(OrderPlaced event) {
        stock.reserveFor(event.orderId());
    }
}
```

## 6. Reliable cross-module events

Plain in-memory events (`ApplicationEventPublisher` + `@TransactionalEventListener`) are lost if the
process dies after commit but before the listener runs. Pick the guarantee you need:

| Need | Mechanism |
|---|---|
| Best effort, same process | `@TransactionalEventListener(phase = AFTER_COMMIT)` |
| At-least-once within the monolith | Spring Modulith **event publication registry**: a starter such as `spring-modulith-starter-jdbc` or `-jpa` records publications in the same transaction and resubmits incomplete ones |
| At-least-once to other services | Transactional outbox (Modulith event externalization to Kafka/AMQP, or an outbox table plus a relay) |

At-least-once delivery means **consumers must be idempotent**: deduplicate by event ID, or make the
operation naturally idempotent (upserts, state checks).

## 7. When to split into services

Start with a well-modularized monolith. Extract a module into its own service only for a concrete
reason:
- it must be **deployed independently** on a different cadence,
- it has very **different scaling** or availability needs,
- a **separate team** owns it end to end,
- it needs a **different technology** or isolation for compliance.

Splitting costs network failure modes, distributed transactions (sagas), versioned contracts, and
operational overhead. Clean module boundaries enforced by Modulith make a later extraction mechanical.

## 8. Enforcing the rules with ArchUnit

ArchUnit rules are ordinary tests: they run in CI and fail the build when structure erodes.

```java
@AnalyzeClasses(packages = "com.example.shop", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule featuresAreFreeOfCycles =
        slices().matching("com.example.shop.(*)..").should().beFreeOfCycles();

    @ArchTest
    static final ArchRule domainDoesNotDependOnWebOrPersistence =
        noClasses().that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("..web..", "..persistence..");

    @ArchTest
    static final ArchRule controllersDoNotUseRepositories =
        noClasses().that().resideInAPackage("..web..")
            .should().dependOnClassesThat().resideInAPackage("..persistence..");

    @ArchTest
    static final ArchRule noFieldInjection = GeneralCodingRules.NO_CLASSES_SHOULD_USE_FIELD_INJECTION;

    @ArchTest
    static final ArchRule noStandardStreams = GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;

    @ArchTest
    static final ArchRule noGenericExceptions = GeneralCodingRules.NO_CLASSES_SHOULD_THROW_GENERIC_EXCEPTIONS;

    @ArchTest
    static final ArchRule noJavaUtilLogging = GeneralCodingRules.NO_CLASSES_SHOULD_USE_JAVA_UTIL_LOGGING;

    @ArchTest
    static final ArchRule noLegacyDates =
        noClasses().should().dependOnClassesThat()
            .haveFullyQualifiedName("java.util.Date")
            .orShould().dependOnClassesThat().haveFullyQualifiedName("java.text.SimpleDateFormat");
}
```

Start with a few high-value rules (cycles, layer direction, field injection), and add more as the team
agrees on conventions. Freezing rules (`FreezingArchRule`) helps adopt them in a legacy codebase
without fixing everything at once.

## 9. Recording decisions (ADRs)

Write a short Architecture Decision Record for each significant, hard-to-reverse choice (database,
module boundaries, messaging, authentication approach). Keep them in the repository
(`docs/adr/0001-use-modular-monolith.md`), one page each:

- **Context**: the forces and constraints.
- **Decision**: what was chosen.
- **Consequences**: trade-offs accepted, and what would make you revisit the decision.
- **Status**: proposed, accepted, or superseded by a later ADR.
