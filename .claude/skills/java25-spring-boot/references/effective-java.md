# Effective Java Practices (Java 25 edition)

Condensed, paraphrased rules in the spirit of Joshua Bloch's *Effective Java* (3rd ed.), updated to
modern Java idioms. Each rule states *why*, so it can be applied with judgment instead of by rote.

## Contents
1. Creating and destroying objects
2. Equality, hashing, ordering, `toString`
3. Classes and interfaces
4. Generics
5. Enums
6. Lambdas and streams
7. Methods and API design
8. General programming
9. Exceptions
10. Concurrency
11. Time, I/O, serialization
12. Naming, comments, documentation

## 1. Creating and destroying objects

- **Static factory methods** when a name clarifies intent (`ofFahrenheit`), when instances can be
  cached or shared, or when the return type can be an interface or subtype (`List.of`,
  `Optional.empty`).
- **Records, or a builder, instead of telescoping constructors** or half-initialized JavaBeans. An
  object should be complete and valid as soon as it exists.
- **Inject dependencies** through the constructor instead of hard-wiring singletons or static access.
  Static mutable state defeats testing and concurrency.
- **Don't create needless objects**: precompile `Pattern`s, avoid autoboxing in hot loops, reuse
  immutable instances. Don't build object pools for cheap objects; the GC handles those.
- **Release resources with try-with-resources.** Finalizers are deprecated for removal, and cleaners
  are a safety net, not a mechanism.
- **Drop obsolete references** from long-lived caches and registries (bounded caches, explicit
  removal) to avoid memory leaks.

```java
public record Temperature(double celsius) {
    private static final double ABSOLUTE_ZERO = -273.15;

    public Temperature {
        if (Double.isNaN(celsius) || celsius < ABSOLUTE_ZERO) {
            throw new IllegalArgumentException("Temperature below absolute zero: " + celsius);
        }
    }

    public static Temperature ofCelsius(double celsius) {
        return new Temperature(celsius);
    }

    public static Temperature ofFahrenheit(double fahrenheit) {
        return new Temperature((fahrenheit - 32) * 5 / 9);
    }
}
```

```java
final class TextFiles {
    private TextFiles() {}

    static List<String> nonBlankLines(Path path) throws IOException {
        try (Stream<String> lines = Files.lines(path, StandardCharsets.UTF_8)) {   // closes the file
            return lines.filter(Predicate.not(String::isBlank)).toList();
        }
    }
}
```

## 2. Equality, hashing, ordering, `toString`

- **Prefer records for value types**; their `equals`, `hashCode`, and `toString` are correct by
  construction.
- When you need a class (for example to hide the representation), override `equals` and `hashCode`
  **together**, using the same fields. `equals` must be reflexive, symmetric, transitive, and
  consistent.
- **Value classes should be `final`** (or records). Inheritance and value equality don't mix:
  symmetry breaks as soon as a subclass adds state.
- **Comparators**: compose with `Comparator.comparing`, `comparingInt`, `thenComparing`, and
  `nullsLast`. Never use `a - b`, which overflows.
- **`toString`** should help debugging and must not leak secrets or personal data. Override the
  generated one on records that hold credentials.

```java
public final class PhoneNumber {
    private final short countryCode;
    private final long number;

    public PhoneNumber(int countryCode, long number) {
        if (countryCode < 1 || countryCode > 999) {
            throw new IllegalArgumentException("Invalid country code: " + countryCode);
        }
        if (number <= 0) {
            throw new IllegalArgumentException("Invalid subscriber number");
        }
        this.countryCode = (short) countryCode;
        this.number = number;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof PhoneNumber other
            && countryCode == other.countryCode
            && number == other.number;
    }

    @Override
    public int hashCode() {
        return 31 * Short.hashCode(countryCode) + Long.hashCode(number);
    }

    @Override
    public String toString() {
        return "+" + countryCode + " " + number;
    }
}
```

```java
public record ApiCredentials(String clientId, String secret) {
    @Override
    public String toString() {
        return "ApiCredentials[clientId=" + clientId + ", secret=****]";   // never print the secret
    }
}
```

```java
record Employee(String department, LocalDate hiredOn, String lastName, int age) {}

final class EmployeeOrdering {
    static final Comparator<Employee> BY_SENIORITY =
        Comparator.comparing(Employee::department)
            .thenComparing(Employee::hiredOn)
            .thenComparing(Employee::lastName, String.CASE_INSENSITIVE_ORDER);

    // Never (a, b) -> a.age() - b.age(): it overflows for extreme values.
    static final Comparator<Employee> BY_AGE = Comparator.comparingInt(Employee::age);

    private EmployeeOrdering() {}
}
```

## 3. Classes and interfaces

- **Minimize accessibility.** Start package-private and make things `public` only for real API. No
  public mutable fields. A `public static final` array is mutable, so expose `List.of(...)` instead.
- **Minimize mutability**: `final` fields, no setters, defensive copies, operations that return new
  instances. Immutable objects are thread-safe and can be shared freely.
- **Prefer composition to inheritance.** Inheriting across ownership boundaries couples you to the
  superclass's implementation (the fragile base class problem). Wrap and forward instead (see
  Decorator in `design-patterns.md`).
- **Design for inheritance or prohibit it**: classes are `final` or `sealed` by default. If a class
  is open, document its self-use, and never call overridable methods from constructors.
- **Interfaces over abstract classes** for defining types. Use default methods sparingly, mainly for
  evolving an API. No "constant interfaces".
- **Static nested classes over inner classes.** A non-static inner class silently holds a reference
  to its outer instance.

```java
public record Itinerary(String travelerId, List<String> stops, Instant departure) {
    public Itinerary {
        Objects.requireNonNull(travelerId, "travelerId");
        Objects.requireNonNull(departure, "departure");
        stops = List.copyOf(stops);   // defensive copy: unmodifiable and rejects null elements
        if (stops.size() < 2) {
            throw new IllegalArgumentException("An itinerary needs at least two stops");
        }
    }

    public Itinerary withExtraStop(String stop) {
        var extended = new ArrayList<>(stops);
        extended.add(Objects.requireNonNull(stop, "stop"));
        return new Itinerary(travelerId, extended, departure);
    }
}
```

## 4. Generics

- **No raw types.** They throw away type safety and only exist for pre-Java-5 compatibility.
- **Eliminate unchecked warnings.** If one is provably safe, put `@SuppressWarnings("unchecked")` on
  the smallest possible declaration, with a comment explaining why it is safe.
- **Prefer lists to arrays.** Arrays are covariant and fail at runtime (`ArrayStoreException`);
  generic lists are invariant and fail at compile time.
- **Bounded wildcards make APIs flexible**: a parameter that *produces* `T` takes `? extends T`, and
  one that *consumes* `T` takes `? super T` (PECS). Return types never use wildcards.
- `@SafeVarargs` only on `static`, `final`, or `private` generic varargs methods that neither store
  nor expose the array.

```java
final class Collections2 {
    private Collections2() {}

    static <T> void copyInto(Collection<? super T> target, Collection<? extends T> source) {
        target.addAll(source);
    }

    static <T extends Comparable<? super T>> Optional<T> max(Collection<? extends T> items) {
        T best = null;
        for (T item : items) {
            if (best == null || item.compareTo(best) > 0) {
                best = item;
            }
        }
        return Optional.ofNullable(best);
    }
}
```

## 5. Enums

- **Enums instead of `int` or `String` constants**: they are type-safe, printable, iterable, and can
  carry behavior.
- **Attach behavior** through fields and lambdas, or constant-specific bodies, rather than a `switch`
  scattered across the codebase.
- **Never use `ordinal()` for logic or persistence**, since reordering constants breaks data. Persist
  the name (`@Enumerated(EnumType.STRING)` in JPA).
- **`EnumSet` and `EnumMap`** are compact and fast; use them instead of bit fields or ordinal-indexed
  arrays.
- Write `switch` over an enum **without `default`**, so adding a constant produces a compile error
  where handling is missing.

```java
public enum Operation {
    PLUS("+", (x, y) -> x + y),
    MINUS("-", (x, y) -> x - y),
    TIMES("*", (x, y) -> x * y),
    DIVIDE("/", (x, y) -> x / y);

    private final String symbol;
    private final DoubleBinaryOperator function;

    Operation(String symbol, DoubleBinaryOperator function) {
        this.symbol = symbol;
        this.function = function;
    }

    public double apply(double x, double y) {
        return function.applyAsDouble(x, y);
    }

    @Override
    public String toString() {
        return symbol;
    }
}
```

```java
enum Status { PENDING, CONFIRMED, SHIPPED, CANCELLED }

record Shipment(String id, Status status) {}

final class ShipmentStats {
    private ShipmentStats() {}

    static Map<Status, Long> countByStatus(List<Shipment> shipments) {
        return shipments.stream().collect(
            Collectors.groupingBy(Shipment::status, () -> new EnumMap<>(Status.class), Collectors.counting()));
    }

    static boolean isFinal(Status status) {
        return switch (status) {          // no default: a new constant forces a decision here
            case SHIPPED, CANCELLED -> true;
            case PENDING, CONFIRMED -> false;
        };
    }
}
```

## 6. Lambdas and streams

- **Lambdas over anonymous classes; method references when they read better.** Keep lambdas to a few
  lines, and extract a named method otherwise.
- **Use `java.util.function` interfaces** before inventing your own. Create a custom
  `@FunctionalInterface` only when a domain name or contract adds meaning.
- **Use streams when they make code clearer.** A loop is better for complex control flow (`break`,
  checked exceptions, updating several locals).
- **Keep pipeline functions side-effect free.** `forEach` is for reporting a result, not for building
  one. Collect with `toList`, `toMap` (with a merge function), `groupingBy`, `partitioningBy`, or
  `teeing`.
- **Return `List`/`Collection` from APIs**, not `Stream`. Callers may iterate more than once. Return a
  `Stream` only for large or lazy sequences consumed once.
- **Parallel streams** only after measuring, for CPU-bound work on splittable sources, with no shared
  mutable state. Never for I/O; use virtual threads or `Gatherers.mapConcurrent`.

```java
final class WordStats {
    private WordStats() {}

    static SortedMap<String, Long> frequencies(List<String> words) {
        return words.stream()
            .map(word -> word.toLowerCase(Locale.ROOT))
            .collect(Collectors.groupingBy(Function.identity(), TreeMap::new, Collectors.counting()));
    }

    static List<String> mostFrequent(Map<String, Long> frequencies, int limit) {
        return frequencies.entrySet().stream()
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .limit(limit)
            .map(Map.Entry::getKey)
            .toList();
    }
}
```

## 7. Methods and API design

- **Check parameters** at the start of public methods and constructors (`Objects.requireNonNull(x,
  "x")`, `Objects.checkIndex`, guard clauses) and document the constraints.
- **Make defensive copies** of mutable inputs *before* validating them (otherwise another thread can
  change them between check and use) and of mutable outputs.
- **Signatures**: verb names; at most 3–4 parameters (else a parameter record); interface types for
  parameters; enums instead of `boolean` flags; avoid confusing overloads with the same arity.
- **Return empty collections or arrays, never `null`.**
- **`Optional` is a return type for "may be absent".** Never use it for fields, parameters, or
  collection elements, and never as a replacement for exceptions. Prefer `orElseThrow()` to `get()`.
- **Document every exported element**: what it does, preconditions, postconditions, exceptions,
  nullness, and thread-safety.

```java
record CustomerId(UUID value) {}
record Customer(CustomerId id, String name) {}

interface CustomerDirectory {
    /** Absence is a normal outcome when looking up by e-mail. */
    Optional<Customer> findByEmail(String email);

    /** Absence is a programming or data error: implementations throw NoSuchElementException. */
    Customer getById(CustomerId id);
}

enum Visibility { PUBLIC, PRIVATE }
enum Notification { NOTIFY_FOLLOWERS, SILENT }

record Document(String title) {}

interface Publisher {
    // Not publish(doc, true, false): two booleans are unreadable at the call site.
    void publish(Document document, Visibility visibility, Notification notification);
}
```

## 8. General programming

- **Minimize the scope of local variables**: declare them where first used, and prefer `for` to
  `while` when the loop variable isn't needed afterwards.
- **For-each over index loops**; `reversed()` for reverse iteration.
- **Know the libraries**: `java.time`, `java.util.concurrent`, `Objects`, `Math` (exact arithmetic),
  `HexFormat`, `HttpClient`.
- **Exact decimals**: never `float` or `double` for money. Use `BigDecimal` created from a `String` or
  via `BigDecimal.valueOf`, set scale and `RoundingMode` explicitly (whatever the business rule
  requires), and compare with `compareTo`. Alternatively use `long` minor units (cents).
- **Primitives over boxed types**: `==` on boxed values compares references, and unboxing `null`
  throws `NullPointerException`.
- **Don't use strings where another type fits**: enums, records/value objects, `UUID`, `Instant`,
  `Path`, `URI`.
- **Build strings in loops with `StringBuilder`**, `String.join`, or `Collectors.joining`.
- **Refer to objects by their interfaces** (`List`, `Map`) unless you need class-specific behavior.
- **Prefer interfaces to reflection**, and avoid native code unless there is no alternative (if
  needed, use the FFM API rather than JNI).
- **Optimize judiciously**: get the architecture, data access, and algorithms right, then measure
  before tuning anything else.

```java
final class MoneyMath {
    private MoneyMath() {}

    static BigDecimal grossTotal(List<BigDecimal> netPrices, BigDecimal vatRate) {
        BigDecimal net = netPrices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return net.multiply(BigDecimal.ONE.add(vatRate)).setScale(2, RoundingMode.HALF_UP);
    }

    static boolean sameAmount(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) == 0;   // new BigDecimal("2.0").equals(new BigDecimal("2.00")) is false
    }

    static BigDecimal sumOfTenths() {
        // With double, 0.1 + 0.2 == 0.30000000000000004. With BigDecimal from String it is exactly 0.3.
        return new BigDecimal("0.1").add(new BigDecimal("0.2"));
    }
}
```

## 9. Exceptions

- **Exceptions are for exceptional conditions**, not control flow. When absence or failure is an
  expected outcome, return `Optional`, a `Result` type, or offer a state-testing method.
- **Checked vs unchecked**: checked only when the caller can reasonably recover *and* must be forced
  to consider it. Application code mostly uses unchecked domain exceptions.
- **Favor standard exceptions**: `IllegalArgumentException`, `IllegalStateException`,
  `NullPointerException` (via `requireNonNull`), `IndexOutOfBoundsException`,
  `UnsupportedOperationException`, `NoSuchElementException`.
- **Translate at layer boundaries** (an `IOException` becomes a domain or `UncheckedIOException`)
  and **always keep the cause**.
- **Detail messages capture the failure** (the values involved) without secrets or personal data.
- **Failure atomicity**: validate before mutating, or work on a copy, so a failed call leaves the
  object unchanged.
- **Never ignore an exception.** If ignoring is truly correct, name the variable `_` and add a comment
  explaining why.
- **Catch narrowly.** Catch-all handlers belong only at boundaries (controller advice, message
  listener, scheduler), and that is where the exception is logged, **once**. Don't log and rethrow.
- **`InterruptedException`**: restore the flag with `Thread.currentThread().interrupt()` before
  translating.
- **Hot-path expected failures** (for example validating user input in a loop) shouldn't pay for
  stack traces; return a `Result` instead.

```java
public final class InsufficientStockException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 1L;

    private final String sku;
    private final int requested;
    private final int available;

    public InsufficientStockException(String sku, int requested, int available) {
        super("Insufficient stock for %s: requested %d, available %d".formatted(sku, requested, available));
        this.sku = sku;
        this.requested = requested;
        this.available = available;
    }

    public String sku() { return sku; }
    public int requested() { return requested; }
    public int available() { return available; }
}
```

```java
final class PriceFeedReader {
    private final Path feed;

    PriceFeedReader(Path feed) {
        this.feed = Objects.requireNonNull(feed, "feed");
    }

    List<String> read() {
        try {
            return Files.readAllLines(feed, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read price feed " + feed.getFileName(), e); // keep cause
        }
    }
}

final class JobQueue {
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>(1_000);

    void submit(String jobId) {
        try {
            queue.put(jobId);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();          // preserve the signal for callers
            throw new IllegalStateException("Interrupted while queueing job " + jobId, e);
        }
    }
}
```

## 10. Concurrency

- **Synchronize all access to shared mutable data**, reads as well as writes. Better: don't share
  (confinement), or share only immutable objects.
- **Avoid excessive synchronization**: never call alien code (callbacks, listeners, overridable
  methods) while holding a lock, and keep critical sections small.
- **Executors and virtual threads instead of raw `new Thread`.** Use `java.util.concurrent` utilities
  instead of `wait`/`notify`.
- **Document thread safety**: immutable, thread-safe, conditionally thread-safe, or not thread-safe.
- **Lazy initialization only when measured necessary.** Use the holder-class idiom for statics and
  `ConcurrentHashMap.computeIfAbsent` for keyed values.
- **Don't depend on the scheduler**: no busy-waiting, `Thread.yield`, or priorities for correctness.
- **`CompletableFuture`**: always handle failures (`exceptionally`, `handle`) and pass an executor for
  blocking work. Often plain blocking code on virtual threads is simpler and clearer.

```java
final class HitCounter {
    private final ConcurrentHashMap<String, LongAdder> hits = new ConcurrentHashMap<>();

    void record(String path) {
        hits.computeIfAbsent(path, _ -> new LongAdder()).increment();
    }

    long count(String path) {
        LongAdder adder = hits.get(path);
        return adder == null ? 0 : adder.sum();
    }
}

final class ExpensiveRegistry {
    private ExpensiveRegistry() {}

    private static final class Holder {             // loaded, and initialized, on first access only
        static final ExpensiveRegistry INSTANCE = new ExpensiveRegistry();
    }

    static ExpensiveRegistry instance() {
        return Holder.INSTANCE;
    }
}
```

## 11. Time, I/O, serialization

- **`java.time` only.** `Instant` for machine time, `LocalDate`/`ZonedDateTime` for human calendars,
  `Duration`/`Period` for amounts. Store timestamps in UTC. Never use `Date`, `Calendar`, or
  `SimpleDateFormat`, which are mutable and not thread-safe.
- **Inject a `Clock`** (in Spring, a `Clock.systemUTC()` bean) so time-dependent code is testable.
- **I/O**: use NIO `Files`/`Path`. The default charset is UTF-8 since Java 18, but state the charset
  explicitly when exchanging data with external systems. Always close resources.
- **Avoid Java native serialization** for persistence or messaging; deserialization of untrusted data
  is a classic attack vector. Use JSON or Protobuf. If you must, records are the safest form because
  deserialization goes through the canonical constructor.

```java
final class SessionPolicy {
    private final Clock clock;
    private final Duration timeToLive;

    SessionPolicy(Clock clock, Duration timeToLive) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.timeToLive = Objects.requireNonNull(timeToLive, "timeToLive");
    }

    Instant expiresAt() {
        return clock.instant().plus(timeToLive);
    }

    boolean isExpired(Instant expiry) {
        return !clock.instant().isBefore(expiry);
    }

    static SessionPolicy forTests() {   // deterministic: fixed instant, UTC
        return new SessionPolicy(Clock.fixed(Instant.parse("2026-01-01T10:00:00Z"), ZoneOffset.UTC),
            Duration.ofMinutes(30));
    }
}
```

## 12. Naming, comments, documentation

- Types are nouns (`PriceComparison`), methods are verbs (`comparePrices`), booleans read as
  predicates (`isActive`, `hasStock`, `canShip`), constants are `UPPER_SNAKE_CASE`, and packages are
  lowercase singular nouns (`order`, `pricing`).
- Use domain words, not `Manager`, `Helper`, `Util`, or `Data` when a better name exists. Don't
  abbreviate (`customerRepository`, not `custRepo`).
- Comments explain **why** (constraints, trade-offs, links to decisions), never restate **what** the
  code says. Delete commented-out code; version control remembers it.
- Javadoc (classic `/** */`, the style this repo uses) on public API only where it adds what the
  signature and names do not: ordering, units, null or empty semantics (or JSpecify annotations),
  side effects, exceptions a caller must handle, thread safety. Skip it on records and methods whose
  names say everything; a summary sentence that restates the name is noise.
