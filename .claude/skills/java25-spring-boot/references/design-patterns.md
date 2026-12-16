# Design Patterns (modern Java, 21–25)

Patterns are tools for specific forces, not goals. Reach for one when it removes duplication, isolates
change, or makes an invariant impossible to break. Each entry says when to use it.

## Contents
1. Value Object
2. Builder
3. Strategy
4. State machine
5. Result type
6. Decorator
7. Port and Adapter
8. Factory method on a sealed hierarchy
9. Repository
10. Context propagation with `ScopedValue`
11. Domain events (Spring)
12. Patterns to retire, and anti-patterns

## 1. Value Object

**Use when** a concept is defined by its value, not by identity: money, e-mail, quantity, date range,
SKU. Validation lives in one place, and arithmetic can't mix incompatible values.

```java
public record Money(BigDecimal amount, Currency currency) {
    public Money {
        Objects.requireNonNull(amount, "amount");
        Objects.requireNonNull(currency, "currency");
        // Normalizing the scale makes record equality meaningful: 2.0 EUR equals 2.00 EUR.
        amount = amount.setScale(currency.getDefaultFractionDigits(), RoundingMode.HALF_EVEN);
    }

    public static Money of(String amount, String currencyCode) {
        return new Money(new BigDecimal(amount), Currency.getInstance(currencyCode));
    }

    public static Money zero(Currency currency) {
        return new Money(BigDecimal.ZERO, currency);
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(amount.add(other.amount), currency);
    }

    public Money times(int quantity) {
        return new Money(amount.multiply(BigDecimal.valueOf(quantity)), currency);
    }

    public boolean isGreaterThan(Money other) {
        requireSameCurrency(other);
        return amount.compareTo(other.amount) > 0;
    }

    private void requireSameCurrency(Money other) {
        if (!currency.equals(other.currency)) {
            throw new IllegalArgumentException("Currency mismatch: %s vs %s".formatted(currency, other.currency));
        }
    }
}
```

## 2. Builder

**Use when** an object has many optional parts. With few parameters, a record plus static factories is
simpler.

```java
public record EmailMessage(String to, String subject, String body, List<String> cc, boolean html) {

    public EmailMessage {
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(subject, "subject");
        body = body == null ? "" : body;
        cc = List.copyOf(cc);
    }

    public static Builder to(String recipient, String subject) {
        return new Builder(recipient, subject);
    }

    public static final class Builder {
        private final String to;
        private final String subject;
        private String body = "";
        private List<String> cc = List.of();
        private boolean html;

        private Builder(String to, String subject) {
            this.to = to;
            this.subject = subject;
        }

        public Builder body(String body) {
            this.body = body;
            return this;
        }

        public Builder cc(List<String> cc) {
            this.cc = List.copyOf(cc);
            return this;
        }

        public Builder html() {
            this.html = true;
            return this;
        }

        public EmailMessage build() {
            return new EmailMessage(to, subject, body, cc, html); // validation runs in the record
        }
    }
}
```

## 3. Strategy

**Use when** an algorithm varies independently of the code that uses it (pricing, discounting,
routing). In modern Java a strategy is usually a functional interface. In Spring, strategies are beans
selected by name, for example by injecting `Map<String, DiscountPolicy>` or `List<DiscountPolicy>`.

```java
@FunctionalInterface
interface DiscountPolicy {
    BigDecimal apply(BigDecimal subtotal);

    static DiscountPolicy none() {
        return subtotal -> subtotal;
    }

    static DiscountPolicy percentage(int percent) {
        if (percent < 0 || percent > 100) {
            throw new IllegalArgumentException("percent must be within 0..100");
        }
        BigDecimal factor = BigDecimal.valueOf(100 - percent).movePointLeft(2);
        return subtotal -> subtotal.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }
}

final class Checkout {
    private final DiscountPolicy discountPolicy;

    Checkout(DiscountPolicy discountPolicy) {
        this.discountPolicy = Objects.requireNonNull(discountPolicy, "discountPolicy");
    }

    BigDecimal total(BigDecimal subtotal) {
        return discountPolicy.apply(subtotal);
    }
}
```

## 4. State machine

**Use when** an entity moves through a lifecycle and illegal transitions must be impossible. Keep the
transition table in one place, next to the states, and let the entity enforce it.

```java
enum OrderStatus {
    PENDING, CONFIRMED, SHIPPED, CANCELLED;

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
        PENDING, EnumSet.of(CONFIRMED, CANCELLED),
        CONFIRMED, EnumSet.of(SHIPPED, CANCELLED),
        SHIPPED, EnumSet.noneOf(OrderStatus.class),
        CANCELLED, EnumSet.noneOf(OrderStatus.class));

    OrderStatus transitionTo(OrderStatus next) {
        if (!ALLOWED.get(this).contains(next)) {
            throw new IllegalStateException("Illegal transition %s -> %s".formatted(this, next));
        }
        return next;
    }
}

final class Order {
    private OrderStatus status = OrderStatus.PENDING;

    void confirm() { status = status.transitionTo(OrderStatus.CONFIRMED); }
    void ship()    { status = status.transitionTo(OrderStatus.SHIPPED); }
    void cancel()  { status = status.transitionTo(OrderStatus.CANCELLED); }

    OrderStatus status() { return status; }
}
```

When states carry different data (a shipped order has a tracking number, a cancelled one has a reason),
model the states as a **sealed interface of records** and switch over them exhaustively.

## 5. Result type

**Use when** failure is an *expected* outcome the caller must handle (validation, business-rule
rejection, a parse of user input). Throwing would make the failure invisible in the signature and
costs a stack trace each time.

```java
public sealed interface Result<T> permits Result.Ok, Result.Err {
    record Ok<T>(T value) implements Result<T> {}
    record Err<T>(String code, String message) implements Result<T> {}

    static <T> Result<T> ok(T value) {
        return new Ok<>(value);
    }

    static <T> Result<T> err(String code, String message) {
        return new Err<>(code, message);
    }

    default <R> Result<R> map(Function<? super T, ? extends R> mapper) {
        return switch (this) {
            case Ok<T>(var value) -> new Ok<>(mapper.apply(value));
            case Err<T>(var code, var message) -> new Err<>(code, message);
        };
    }

    default T orElseThrow() {
        return switch (this) {
            case Ok<T>(var value) -> value;
            case Err<T>(var code, var message) -> throw new IllegalStateException(code + ": " + message);
        };
    }
}

final class QuantityParser {
    private QuantityParser() {}

    static Result<Integer> parse(String raw) {
        try {
            int quantity = Integer.parseInt(raw.strip());
            return quantity > 0 ? Result.ok(quantity) : Result.err("quantity.not-positive", "Quantity must be positive");
        } catch (NumberFormatException _) {
            return Result.err("quantity.not-a-number", "Quantity must be a whole number");
        }
    }
}
```

## 6. Decorator

**Use when** you need to add a cross-cutting behavior (caching, metrics, retries, logging) around an
interface without changing or subclassing the implementation. It is the composition-over-inheritance
pattern. In Spring, many decorators come for free via AOP (`@Cacheable`, `@Retryable`); write one by
hand when the behavior is domain-specific or must be explicit.

```java
interface PriceSource {
    Optional<BigDecimal> priceOf(String sku);
}

final class CachingPriceSource implements PriceSource {
    private final PriceSource delegate;
    private final Map<String, Optional<BigDecimal>> cache = new ConcurrentHashMap<>();

    CachingPriceSource(PriceSource delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    @Override
    public Optional<BigDecimal> priceOf(String sku) {
        return cache.computeIfAbsent(sku, delegate::priceOf);   // unbounded: fine for a demo only
    }
}
```

For production caching, use a bounded cache with expiry (Caffeine via Spring's cache abstraction)
instead of a growing map.

## 7. Port and Adapter

**Use when** the domain must call an external system (payment provider, e-mail, a third-party API).
The domain owns a small interface written in domain terms (the *port*). An adapter translates to the
vendor SDK or HTTP API and back, including its errors. Swapping vendors, or faking them in tests,
then touches only the adapter.

```java
record OrderId(UUID value) {}
record Money(BigDecimal amount, String currency) {}

sealed interface ChargeOutcome permits Charged, Rejected {}
record Charged(String transactionId) implements ChargeOutcome {}
record Rejected(String reason) implements ChargeOutcome {}

/** Port: owned by the domain, no vendor types. */
interface PaymentGateway {
    ChargeOutcome charge(OrderId orderId, Money amount);
}

/** Stand-in for a vendor SDK with its own types and exceptions. */
final class AcmePayClient {
    record AcmeResponse(boolean approved, String reference, String declineCode) {}

    AcmeResponse createCharge(String merchantReference, long amountInCents, String currency) {
        return new AcmeResponse(true, "acme-" + merchantReference, null);
    }
}

/** Adapter: the only place that knows about AcmePay. */
final class AcmePaymentGateway implements PaymentGateway {
    private final AcmePayClient client;

    AcmePaymentGateway(AcmePayClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    @Override
    public ChargeOutcome charge(OrderId orderId, Money amount) {
        long cents = amount.amount().movePointRight(2).longValueExact();
        var response = client.createCharge(orderId.value().toString(), cents, amount.currency());
        return response.approved()
            ? new Charged(response.reference())
            : new Rejected(response.declineCode());
    }
}
```

## 8. Factory method on a sealed hierarchy

**Use when** callers should not know which concrete type is created. A sealed interface keeps the set
of implementations closed and visible.

```java
enum Channel { EMAIL, SMS }

sealed interface Notifier permits EmailNotifier, SmsNotifier {
    void send(String message);

    static Notifier forChannel(Channel channel, String target) {
        return switch (channel) {
            case EMAIL -> new EmailNotifier(target);
            case SMS -> new SmsNotifier(target);
        };
    }
}

record EmailNotifier(String address) implements Notifier {
    @Override
    public void send(String message) { /* deliver via SMTP adapter */ }
}

record SmsNotifier(String phoneNumber) implements Notifier {
    @Override
    public void send(String message) { /* deliver via SMS adapter */ }
}
```

## 9. Repository

**Use when** domain code needs collection-like access to aggregates without knowing about storage.
With Spring Data the interface *is* the repository. Keep custom query methods intention-revealing, and
add an in-memory implementation when it makes unit tests of domain services simpler.

```java
enum Role { CUSTOMER, ADMIN }
record User(UUID id, String email, Role role) {}

interface UserRepository {
    Optional<User> findById(UUID id);
    List<User> findByRole(Role role);
    User save(User user);
}

final class InMemoryUserRepository implements UserRepository {
    private final Map<UUID, User> store = new ConcurrentHashMap<>();

    @Override
    public Optional<User> findById(UUID id) {
        return Optional.ofNullable(store.get(id));
    }

    @Override
    public List<User> findByRole(Role role) {
        return store.values().stream().filter(user -> user.role() == role).toList();
    }

    @Override
    public User save(User user) {
        store.put(user.id(), user);
        return user;
    }
}
```

## 10. Context propagation with `ScopedValue`

**Use when** immutable per-request context (authenticated user, tenant, correlation ID) is needed deep
in a call chain and threading it through every signature would be noise. It replaces `ThreadLocal`:
the binding cannot be mutated, ends with the scope, and is safe with virtual threads.

```java
record AuthenticatedUser(String username) {}

final class RequestContext {
    static final ScopedValue<AuthenticatedUser> CURRENT_USER = ScopedValue.newInstance();

    private RequestContext() {}
}

final class AuditLog {
    private final List<String> entries = new CopyOnWriteArrayList<>();

    void record(String action) {
        var user = RequestContext.CURRENT_USER.get();   // throws if called outside a bound scope
        entries.add(user.username() + ": " + action);
    }

    List<String> entries() {
        return List.copyOf(entries);
    }
}

final class RequestHandler {
    private final AuditLog auditLog;

    RequestHandler(AuditLog auditLog) {
        this.auditLog = auditLog;
    }

    void handle(AuthenticatedUser user, String action) {
        ScopedValue.where(RequestContext.CURRENT_USER, user).run(() -> auditLog.record(action));
    }
}
```

In Spring MVC, Spring Security already propagates the authenticated principal. Use `ScopedValue` for
your own context, such as the tenant or business correlation data.

## 11. Domain events (Spring)

**Use when** something that happened in one part of the system should trigger work elsewhere without
the publisher knowing the consumers (send a confirmation e-mail, update read models, notify another
module). Publish inside the transaction, and react **after commit** so consumers never act on rolled-back
data.

```java
public record OrderPlaced(UUID orderId, UUID customerId, BigDecimal total) {}

@Service
class PlaceOrderService {
    private final OrderRepository orders;
    private final ApplicationEventPublisher events;

    PlaceOrderService(OrderRepository orders, ApplicationEventPublisher events) {
        this.orders = orders;
        this.events = events;
    }

    @Transactional
    public UUID place(PlaceOrderCommand command) {
        var order = Order.place(command.customerId());
        command.lines().forEach(line -> order.addLine(line.sku(), line.quantity(), line.unitPrice()));
        orders.save(order);
        events.publishEvent(new OrderPlaced(order.id(), command.customerId(), order.total()));
        return order.id();
    }
}

@Component
class OrderConfirmationMailer {
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void on(OrderPlaced event) {
        // send the e-mail; failures here cannot roll back the order (already committed)
    }
}
```

In-memory events are lost if the process dies between commit and handling. When that matters, use
Spring Modulith's event publication registry or a transactional outbox (see `architecture.md`).

## 12. Patterns to retire, and anti-patterns

| Instead of | Prefer | Why |
|---|---|---|
| Template Method via abstract base classes | Strategy / passing a function | Composition is easier to test and doesn't lock the hierarchy |
| Visitor over a closed hierarchy | `switch` with record patterns on a sealed type | Exhaustive, far less boilerplate |
| Singleton with static `getInstance()` | A Spring bean (singleton scope) injected via the constructor | Testable, explicit dependencies |
| Service Locator | Constructor injection | Dependencies visible in the signature |
| Null Object scattered everywhere | `Optional` return types, empty collections | The standard library already models absence |
| JavaBeans with setters for everything | Records / behavior methods guarding invariants | No half-built or invalid objects |

Anti-patterns to flag in reviews:
- **God service**: one `XxxService` with dozens of methods across unrelated use cases. Split by use case.
- **Anemic domain with rules in services** *when the domain has real rules*: move the invariant into
  the entity or value object that owns the data.
- **Primitive obsession**: `String sku, String email, BigDecimal price` everywhere. Introduce value
  objects at the boundary.
- **Boolean flag parameters** that switch behavior. Use two methods or an enum.
- **Deep inheritance trees** for code reuse. Compose instead.
- **Exceptions as control flow** for expected outcomes. Use `Optional` or `Result`.
- **Speculative generality**: interfaces with one implementation "in case", or factories for one
  product. Add the abstraction when the second variant arrives.
