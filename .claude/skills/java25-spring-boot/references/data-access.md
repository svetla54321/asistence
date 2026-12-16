# Data Access: JPA, JDBC, Transactions, Migrations

Target: Spring Data 2025.1, Hibernate ORM 7.1, JPA 3.2, Flyway 11, PostgreSQL.

## Contents
1. Choosing the tool
2. Entity design
3. Associations and fetching
4. Repositories, queries, projections
5. Pagination and scrolling
6. Transactions
7. JdbcClient for SQL-shaped work
8. Schema migrations with Flyway
9. Configuration baseline

## 1. Choosing the tool

| Use | When |
|---|---|
| Spring Data JPA | Aggregates with behavior and invariants, read–modify–write use cases |
| `JdbcClient` | Reporting, search, bulk inserts and updates, complex SQL, read models |
| Spring Data JDBC | Simple aggregates without lazy loading, when you want explicit, predictable SQL |

Mixing is normal: JPA for the write model, `JdbcClient` or projections for read-heavy screens.

## 2. Entity design

Entities are mutable classes (JPA needs a no-arg constructor and non-final fields), but they shouldn't
be *open* bags of setters. Expose behavior that keeps the aggregate valid.

```java
@Entity
@Table(name = "orders")
public class Order {

    @Id
    private UUID id;

    @Version
    private Long version;                    // wrapper type: null means "new" to Spring Data

    @Column(nullable = false)
    private UUID customerId;

    @Enumerated(EnumType.STRING)             // never ORDINAL: reordering constants corrupts data
    @Column(nullable = false, length = 20)
    private OrderStatus status;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal total;

    @Column(nullable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderLine> lines = new ArrayList<>();

    protected Order() {}                     // for JPA only

    private Order(UUID customerId, Instant createdAt) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.status = OrderStatus.PENDING;
        this.total = BigDecimal.ZERO;
        this.createdAt = createdAt;
    }

    public static Order place(UUID customerId, Clock clock) {
        return new Order(Objects.requireNonNull(customerId, "customerId"), clock.instant());
    }

    public void addLine(String sku, int quantity, BigDecimal unitPrice) {
        if (status != OrderStatus.PENDING) {
            throw new IllegalStateException("Lines can only be added to a pending order");
        }
        var line = new OrderLine(this, sku, quantity, unitPrice);
        lines.add(line);
        total = total.add(line.subtotal());
    }

    public void confirm() {
        if (lines.isEmpty()) {
            throw new IllegalStateException("An empty order cannot be confirmed");
        }
        status = status.transitionTo(OrderStatus.CONFIRMED);   // OrderStatus: state machine in design-patterns.md
    }

    public UUID id() { return id; }
    public UUID customerId() { return customerId; }
    public OrderStatus status() { return status; }
    public BigDecimal total() { return total; }
    public List<OrderLine> lines() { return Collections.unmodifiableList(lines); }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Order other)) return false;   // instanceof also matches Hibernate proxies
        return id != null && id.equals(other.id());      // accessor, not field: proxies have empty fields
    }

    @Override
    public int hashCode() {
        return Order.class.hashCode();                   // constant: stable before and after persist
    }

    @Override
    public String toString() {
        return "Order[id=" + id + ", status=" + status + "]";   // never touch lazy associations here
    }
}

@Entity
@Table(name = "order_lines")
public class OrderLine {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)      // the default for @ManyToOne is EAGER
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(nullable = false, length = 64)
    private String sku;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    protected OrderLine() {}

    OrderLine(Order order, String sku, int quantity, BigDecimal unitPrice) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        this.id = UUID.randomUUID();
        this.order = order;
        this.sku = Objects.requireNonNull(sku, "sku");
        this.quantity = quantity;
        this.unitPrice = Objects.requireNonNull(unitPrice, "unitPrice");
    }

    BigDecimal subtotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
```

Why these choices:
- **Wrapper-typed `@Version`**: Spring Data decides whether `save()` calls `persist` or `merge` from the
  version. With a `Long` that is `null`, a new entity is detected even though the application assigned
  the ID. With a primitive `long` and an assigned ID, every insert becomes a `merge` with an extra
  `SELECT`. Implementing `Persistable` is the alternative.
- **Application-assigned UUIDs** make identity available before persisting, which keeps `equals`
  meaningful and avoids `IDENTITY` columns. `IDENTITY` disables JDBC insert batching in Hibernate.
  Database sequences are the other good option for numeric keys.
- **`equals`/`hashCode`** based on the ID with a constant hash code stay correct across the
  transient → managed → detached lifecycle and with proxies. Never generate them from all fields, and
  never use Lombok `@Data` or `@EqualsAndHashCode` on entities.
- **No public setters**: state changes go through methods that enforce invariants.
- Keep entities **out of the web layer**. Map to records at the service boundary.

## 3. Associations and fetching

- **Every association is `LAZY`.** `@ManyToOne` and `@OneToOne` default to EAGER, so set
  `fetch = FetchType.LAZY` explicitly. Fetch what a use case needs per query.
- **Owned children**: `@OneToMany(mappedBy = ..., cascade = ALL, orphanRemoval = true)`, and change
  them only through the parent (`order.addLine(...)`) so both sides stay in sync.
- **References between aggregates are IDs** (`UUID customerId`), not entity associations.
- **Avoid `@ManyToMany`** for anything with attributes. Model an explicit join entity. Never cascade
  `REMOVE` across a many-to-many.
- **The N+1 problem**: loading N parents and touching a lazy collection on each runs N extra queries.
  Fix it per use case:
  - a fetch join (`join fetch`) or `@EntityGraph(attributePaths = "lines")` for one-to-many reads,
  - DTO/record projections for read-only screens (no entities, no lazy loading at all),
  - `spring.jpa.properties.hibernate.default_batch_fetch_size=50` as a safety net that batches lazy
    loads.
- Detect N+1 in tests by counting statements (Hibernate statistics, or a datasource proxy in tests)
  and by enabling SQL logging locally. Never enable SQL logging in production.
- Don't fetch-join two collections at once (cartesian product). Use two queries or batch fetching.

## 4. Repositories, queries, projections

```java
public interface OrderRepository extends JpaRepository<Order, UUID> {

    @EntityGraph(attributePaths = "lines")
    Optional<Order> findWithLinesById(UUID id);

    @Query(value = """
            select new com.example.shop.ordering.OrderSummary(o.id, o.status, o.total, o.createdAt)
            from Order o
            where o.customerId = :customerId
            """,
           countQuery = "select count(o) from Order o where o.customerId = :customerId")
    Page<OrderSummary> findSummariesByCustomer(UUID customerId, Pageable pageable);

    Window<Order> findFirst50ByStatusOrderByCreatedAtAscIdAsc(OrderStatus status, ScrollPosition position);

    boolean existsByCustomerIdAndStatus(UUID customerId, OrderStatus status);
}

public record OrderSummary(UUID id, OrderStatus status, BigDecimal total, Instant createdAt) {}
```

- **Derived queries** for simple filters; **`@Query` with a text block** once the method name stops
  being readable.
- **Named parameters only**; never concatenate strings into JPQL or SQL (injection risk).
- **Record projections** for reads. They are faster (no dirty checking, no proxies) and give a stable
  shape to map to responses.
- Use `existsBy...` and `countBy...` instead of loading entities to check presence.
- **Bulk updates** (`@Modifying @Query("update ...")`) bypass the persistence context and entity
  callbacks. Use them deliberately, with `clearAutomatically = true`, for batch jobs.
- Parameter names resolve without `@Param` because Boot compiles with `-parameters`.

## 5. Pagination and scrolling

- **Never return unbounded lists** from endpoints or jobs. `findAll()` on a growing table is a latent
  outage.
- **Offset pagination** (`Pageable`) suits UIs with page numbers, but deep pages get slower (the
  database still scans skipped rows), and the extra `count` query has a cost (`Slice` avoids it).
- **Keyset scrolling** (`Window<T>` + `ScrollPosition`) is stable and fast for feeds, exports, and batch
  processing. Order by a unique, indexed key combination (here `createdAt, id`).

```java
@Service
class OrderExport {
    private final OrderRepository orders;

    OrderExport(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public void exportConfirmed(Consumer<Order> sink) {
        ScrollPosition position = ScrollPosition.keyset();
        Window<Order> window;
        do {
            window = orders.findFirst50ByStatusOrderByCreatedAtAscIdAsc(OrderStatus.CONFIRMED, position);
            window.forEach(sink);
            position = window.positionAt(window.size() - 1);
        } while (window.hasNext());
    }
}
```

Note that this keeps every loaded entity in the persistence context for the whole transaction. For
very large exports, process each window in its own transaction or use a `JdbcClient` stream.

## 6. Transactions

- **`@Transactional` belongs on application-service methods** that represent one use case. Repository
  methods are already transactional individually; controllers must not define transaction boundaries.
- **`@Transactional(readOnly = true)` for queries.** Hibernate skips dirty checking and flushes, and
  the intent is documented.
- **Rollback rules**: by default only unchecked exceptions and errors roll back. A checked exception
  commits unless you declare `rollbackFor`. Prefer unchecked domain exceptions.
- **Proxy pitfalls**: annotations on `private` methods, or methods called from the same class, are
  ignored silently. Put the transactional method on another bean.
- **Keep transactions short.** No HTTP calls, message sends, or user think-time inside them; they hold
  connections and locks. Do remote work before (gather data) or after (via events) the transaction.
- **Side effects after commit**: `@TransactionalEventListener(phase = AFTER_COMMIT)`, or Modulith's
  `@ApplicationModuleListener`.
- **Optimistic locking** (`@Version`) is the default concurrency strategy. On conflict Spring throws
  `OptimisticLockingFailureException`: retry the *whole use case* (outside the transaction) or return
  409. Use pessimistic locks (`@Lock(PESSIMISTIC_WRITE)`) only for short, hot critical sections.
- **`REQUIRES_NEW`** suspends the outer transaction and takes a second connection. Use it sparingly
  (audit logs, outbox writes), because under load it can exhaust the pool.

```java
@Service
class ConfirmOrderUseCase {
    private final ConfirmOrderTransaction transaction;

    ConfirmOrderUseCase(ConfirmOrderTransaction transaction) {
        this.transaction = transaction;
    }

    // Retry wraps the transactional bean, so every attempt reloads fresh state in a new transaction.
    @Retryable(includes = OptimisticLockingFailureException.class, maxRetries = 3, delay = 50, jitter = 25)
    public void confirm(UUID orderId) {
        transaction.confirm(orderId);
    }
}

@Service
class ConfirmOrderTransaction {
    private final OrderRepository orders;

    ConfirmOrderTransaction(OrderRepository orders) {
        this.orders = orders;
    }

    @Transactional
    public void confirm(UUID orderId) {
        var order = orders.findWithLinesById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
        order.confirm();   // dirty checking flushes the change at commit; no explicit save needed
    }
}
```

## 7. JdbcClient for SQL-shaped work

```java
@Repository
class PriceQueries {
    private final JdbcClient jdbc;

    PriceQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record StorePrice(String chain, String storeCode, String city, BigDecimal price) {}

    List<StorePrice> cheapestInCity(String ean, String city, LocalDate date, int limit) {
        return jdbc.sql("""
                SELECT c.code AS chain, s.code AS store_code, s.city, p.price
                FROM prices p
                JOIN stores s ON s.id = p.store_id
                JOIN chains c ON c.id = s.chain_id
                JOIN products pr ON pr.id = p.product_id
                WHERE pr.ean = :ean AND s.city = :city AND p.price_date = :date
                ORDER BY p.price ASC
                LIMIT :limit
                """)
            .param("ean", ean)
            .param("city", city)
            .param("date", date)
            .param("limit", limit)
            .query(StorePrice.class)          // maps columns to record components (store_code → storeCode)
            .list();
    }
}
```

- Text blocks keep SQL readable and diffable, and named parameters keep it injection-safe.
- `JdbcClient` maps rows to records by column name (snake_case to camelCase).
- Spring Framework 7 adds statement-level settings (fetch size, max rows, query timeout). Set a query
  timeout on expensive reports.
- For bulk writes use JDBC batching (`JdbcTemplate.batchUpdate`) or `COPY` for very large loads,
  rather than saving entities one by one.

## 8. Schema migrations with Flyway

- Boot 4 needs **`spring-boot-starter-flyway`** plus the database module (`flyway-database-postgresql`).
  Without the starter, migrations silently don't run.
- Scripts live in `src/main/resources/db/migration`: `V1__create_orders.sql`, `V2__add_order_index.sql`.
  Use `R__` scripts for repeatable objects (views, functions).
- **Applied migrations are immutable.** Fix mistakes with a new version, because checksums detect
  edits.
- **Hibernate validates, Flyway owns**: `spring.jpa.hibernate.ddl-auto=validate`. Never `update` or
  `create` outside throwaway prototypes.
- **Zero-downtime changes use expand/contract**: add the new column (nullable or with a default),
  deploy code that writes both, backfill, switch reads, then drop the old column in a later release.
  Never rename or drop in the same release that stops using a column.
- Large-table changes need care: in PostgreSQL, `CREATE INDEX CONCURRENTLY` can't run inside a
  transaction, so configure that migration to run non-transactionally. Batch big backfills.
- Test migrations against the **real database engine** with Testcontainers. A migration that only ever
  ran on H2 is untested.

```sql
CREATE TABLE orders (
    id           UUID           PRIMARY KEY,
    version      BIGINT         NOT NULL,
    customer_id  UUID           NOT NULL,
    status       VARCHAR(20)    NOT NULL,
    total        NUMERIC(19, 2) NOT NULL,
    created_at   TIMESTAMPTZ    NOT NULL
);

CREATE INDEX idx_orders_customer_created ON orders (customer_id, created_at DESC);
CREATE INDEX idx_orders_status_created_id ON orders (status, created_at, id);

CREATE TABLE order_lines (
    id          UUID           PRIMARY KEY,
    order_id    UUID           NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    sku         VARCHAR(64)    NOT NULL,
    quantity    INTEGER        NOT NULL CHECK (quantity > 0),
    unit_price  NUMERIC(19, 2) NOT NULL
);

CREATE INDEX idx_order_lines_order ON order_lines (order_id);
```

Schema rules: `NUMERIC` for money (never `FLOAT`), `TIMESTAMPTZ` for instants, `NOT NULL` and `CHECK`
constraints as a second line of defense, an index on every foreign key, and indexes that match the
actual query patterns (verify with `EXPLAIN ANALYZE`).

## 9. Configuration baseline

```properties
spring.jpa.open-in-view=false
spring.jpa.hibernate.ddl-auto=validate
spring.jpa.properties.hibernate.default_batch_fetch_size=50
spring.jpa.properties.hibernate.jdbc.batch_size=50
spring.jpa.properties.hibernate.order_inserts=true
spring.jpa.properties.hibernate.order_updates=true
spring.datasource.hikari.maximum-pool-size=20
spring.datasource.hikari.connection-timeout=5000
```

- **`open-in-view=false`**: Boot enables Open Session in View by default and logs a warning. Leaving it
  on lets lazy loading happen during JSON rendering, which hides N+1 queries and holds connections for
  the whole request.
- **Pool size** is set by what the database handles well (often tens of connections, not hundreds),
  not by request concurrency, especially with virtual threads.
- A short **connection timeout** (milliseconds; Hikari's default is 30 s) fails fast under saturation
  instead of queueing requests for a long time.
