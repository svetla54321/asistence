# Java 21 → 25: Language, APIs, Runtime

## Contents
1. Standard features by release
2. Data modeling: records, sealed types, pattern matching
3. Everyday API improvements
4. Java 25: constructors, imports, source files
5. Concurrency: virtual threads, JEP 491, scoped values
6. Markdown documentation comments
7. Runtime and JVM facts worth knowing
8. Preview and incubator features: do not ship

## 1. Standard features by release

| Release | Feature | JEP |
|---|---|---|
| 16 | Records | 395 |
| 16 | Pattern matching for `instanceof` | 394 |
| 17 | Sealed classes | 409 |
| 21 | Pattern matching for `switch` | 441 |
| 21 | Record patterns | 440 |
| 21 | Virtual threads | 444 |
| 21 | Sequenced collections | 431 |
| 22 | Unnamed variables and patterns (`_`) | 456 |
| 22 | Foreign Function & Memory API | 454 |
| 22 | Launch multi-file source-code programs | 458 |
| 23 | Markdown documentation comments | 467 |
| 24 | Stream gatherers | 485 |
| 24 | Class-File API | 484 |
| 24 | Synchronize virtual threads without pinning | 491 |
| 25 | Scoped values | 506 |
| 25 | Module import declarations | 511 |
| 25 | Compact source files and instance main methods | 512 |
| 25 | Flexible constructor bodies | 513 |
| 25 | Key Derivation Function API | 510 |

## 2. Data modeling: records, sealed types, pattern matching

Records are transparent, shallowly immutable data carriers. Use the compact constructor to validate
and normalize, so every instance that exists is valid.

```java
public record EmailAddress(String value) {
    private static final Pattern SHAPE = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    public EmailAddress {
        Objects.requireNonNull(value, "value");
        value = value.strip().toLowerCase(Locale.ROOT);   // normalize once, at construction
        if (!SHAPE.matcher(value).matches()) {
            throw new IllegalArgumentException("Not a valid e-mail address"); // don't echo user input
        }
    }
}

public record Range(int low, int high) {
    public Range {
        if (low > high) {
            throw new IllegalArgumentException("low (%d) must not exceed high (%d)".formatted(low, high));
        }
    }

    public Range withHigh(int newHigh) {          // "wither": records are immutable, so return a copy
        return new Range(low, newHigh);
    }

    public boolean contains(int value) {
        return value >= low && value <= high;
    }
}
```

Record caveats:
- Components are *shallowly* immutable. Copy mutable inputs (`List.copyOf`) in the compact constructor.
- A record with an array component compares that array by reference in `equals`. Use a `List`, or
  override `equals`, `hashCode`, and `toString`.
- The generated `toString` prints every component. Override it for records that hold secrets.
- Records cannot be JPA entities (no no-arg constructor, final fields). They are ideal for DTOs,
  value objects, projections, events, and configuration properties.

Sealed hierarchies plus record patterns give exhaustive, compiler-checked branching. Add a subtype
and every non-exhaustive `switch` becomes a compile error instead of a production bug.

```java
sealed interface Shape permits Circle, Rect {}
record Point(double x, double y) {}
record Circle(Point center, double radius) implements Shape {}
record Rect(Point topLeft, Point bottomRight) implements Shape {}

final class Geometry {
    private Geometry() {}

    static double area(Shape shape) {
        return switch (shape) {
            case Circle(_, var radius) -> Math.PI * radius * radius;           // `_` ignores the center
            case Rect(Point(var x1, var y1), Point(var x2, var y2)) ->         // nested deconstruction
                Math.abs(x2 - x1) * Math.abs(y2 - y1);
        };
    }

    static String classify(Object value) {
        return switch (value) {
            case null -> "null";                                               // explicit null case
            case Integer i when i < 0 -> "negative int";                       // guard with `when`
            case Integer i -> "int " + i;
            case String s when s.isBlank() -> "blank string";
            case String s -> "string of length " + s.length();
            default -> "other: " + value.getClass().getSimpleName();
        };
    }
}
```

Rules of thumb:
- Over a sealed type, write the `switch` **without `default`** so the compiler can check exhaustiveness.
- Put specific cases (with guards) before general ones; the compiler rejects dominated cases.
- Prefer a `switch` on a sealed type to virtual methods when the operation is *about* the data
  (rendering, mapping, pricing rules), and virtual methods when the behavior *belongs to* each type.

## 3. Everyday API improvements

```java
final class ApiExamples {
    private ApiExamples() {}

    record Quote(String sku, int cents) {}

    static Quote fetchQuote(String sku) {              // stands in for a blocking HTTP call
        return new Quote(sku, sku.length() * 100);
    }

    /** Up to 16 concurrent calls on virtual threads; the result keeps the input order. */
    static List<Quote> quotes(List<String> skus) {
        return skus.stream()
            .gather(Gatherers.mapConcurrent(16, ApiExamples::fetchQuote))
            .toList();
    }

    static List<List<Integer>> slidingPairs(List<Integer> values) {
        return values.stream().gather(Gatherers.windowSliding(2)).toList();  // [[1,2],[2,3],...]
    }

    static String sequencedCollections() {
        List<String> stops = new ArrayList<>(List.of("Zagreb", "Karlovac", "Split"));
        String first = stops.getFirst();
        String last = stops.getLast();
        List<String> backwards = stops.reversed();     // a view, not a copy

        LinkedHashMap<String, Integer> visits = new LinkedHashMap<>();
        visits.put("Zagreb", 3);
        visits.put("Split", 1);
        Map.Entry<String, Integer> oldest = visits.firstEntry();

        return "%s -> %s, reversed=%s, oldest=%s".formatted(first, last, backwards, oldest);
    }

    static Map<String, Integer> presizedMap(int expectedEntries) {
        return HashMap.newHashMap(expectedEntries);    // sized for N entries without load-factor math
    }

    static int percentage(int raw) {
        return Math.clamp(raw, 0, 100);
    }
}
```

Other APIs worth knowing:
- `Stream.toList()` returns an unmodifiable list. Prefer it over `collect(Collectors.toList())`.
- `Collectors.teeing` combines two collectors in one pass.
- `String.formatted`, `stripIndent`, `repeat`, `isBlank`, `lines` (11–15), and `StringBuilder.repeat` (21).
- `Math.addExact` / `multiplyExact` throw on overflow instead of wrapping silently.
- `HexFormat` (17) for hex encoding; `java.net.http.HttpClient` (11) for plain HTTP.

## 4. Java 25: constructors, imports, source files

**Flexible constructor bodies (JEP 513).** Statements may run before `super(...)` or `this(...)` as long
as they don't read the instance under construction. Fields of the class being constructed may be
assigned early, which also prevents a superclass constructor from observing them uninitialized.

```java
abstract class Shipment {
    private final String trackingCode;

    protected Shipment(String trackingCode) {
        this.trackingCode = trackingCode;
    }

    String trackingCode() {
        return trackingCode;
    }
}

final class ExpressShipment extends Shipment {
    private final Duration promise;

    ExpressShipment(String rawCode, Duration promise) {
        var code = rawCode.strip().toUpperCase(Locale.ROOT);
        if (!code.startsWith("EX-")) {
            throw new IllegalArgumentException("Express tracking codes start with EX-");
        }
        this.promise = Objects.requireNonNull(promise, "promise");
        super(code);
    }

    Duration promise() {
        return promise;
    }
}
```

**Module import declarations (JEP 511).** `import module java.base;` imports every package exported
by that module. It is handy in scripts, tests, and modular code. In ordinary application code,
explicit single-type imports remain clearer and are what IDEs and formatters manage. A single-type
import wins over a module import when a simple name is ambiguous.

**Compact source files and instance main methods (JEP 512).** Good for scripts, tooling, and teaching.
Not for application code.

```java
void main() {
    IO.println("Hello from a compact source file");
}
```

## 5. Concurrency: virtual threads, JEP 491, scoped values

- Virtual threads make blocking code scale. Write straightforward blocking code; don't reach for
  reactive or callback styles just for throughput.
- One virtual thread per task. **Never pool virtual threads.** To limit concurrency against a
  resource, use a `Semaphore`, `@ConcurrencyLimit`, or `Gatherers.mapConcurrent(n, ...)`.
- **JEP 491 (Java 24):** blocking inside `synchronized`, or in `Object.wait()`, no longer pins the
  carrier thread. The Java 21 advice "replace `synchronized` with `ReentrantLock`" no longer applies.
  Remaining pinning cases involve native frames (JNI or FFM upcalls). JFR's `jdk.VirtualThreadPinned`
  event shows them.
- `ThreadLocal` still works, but caching expensive objects in it is pointless with virtual threads.

**Scoped values (JEP 506, final in 25)** replace `ThreadLocal` for immutable context:

```java
final class TenantContext {
    static final ScopedValue<String> TENANT = ScopedValue.newInstance();

    private TenantContext() {}

    static String currentTenant() {
        return TENANT.orElse("public");     // or TENANT.get() when a binding is mandatory
    }

    static String reportFor(String tenant) {
        return ScopedValue.where(TENANT, tenant).call(TenantContext::buildReport);
    }

    private static String buildReport() {
        return "report for " + currentTenant();  // no tenant parameter threaded through the call chain
    }
}
```

The binding lasts exactly as long as the `run`/`call` invocation. Nested `where` calls can rebind it
for an inner scope, and nothing leaks into the next request handled by the same carrier thread.

## 6. Markdown documentation comments

Since Java 23 (JEP 467), `///` comments are Javadoc written in Markdown. Use them where the team
prefers Markdown; classic `/** */` remains fully supported.

```java
final class Pricing {
    private Pricing() {}

    /// Returns the unit price in cents for `quantity` items.
    ///
    /// - `totalCents` must be zero or positive
    /// - `quantity` must be positive
    ///
    /// @throws IllegalArgumentException if `quantity` is not positive
    static long unitPriceCents(long totalCents, int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("quantity must be positive");
        }
        return totalCents / quantity;
    }
}
```

## 7. Runtime and JVM facts worth knowing

These were checked directly on an OpenJDK 25 runtime with `-XX:+PrintFlagsFinal`:

- **Compact object headers (JEP 519)** are a *product* option but **off by default**. Enable them with
  `-XX:+UseCompactObjectHeaders` and measure memory and throughput before rolling out.
- **GC ergonomics**: on a machine or container with fewer than 2 CPUs (or under about 1.8 GB of
  memory), the JVM picks **Serial GC**, not G1. In containers, give at least 2 CPUs or set the
  collector explicitly (`-XX:+UseG1GC`, or ZGC for very low pause requirements).
- **ZGC** is generational by default since Java 23, and the non-generational mode was removed in 24.
- **Generational Shenandoah (JEP 521)** is a product mode in 25:
  `-XX:+UseShenandoahGC -XX:ShenandoahGCMode=generational`.
- **AOT cache (JEP 483/514/515)** improves startup and warm-up. A training run writes the cache with
  `-XX:AOTCacheOutput=app.aot`, and production runs use `-XX:AOTCache=app.aot`. For Spring Boot, see
  the Spring Framework reference "JVM AOT Cache"; the training run can exit right after context
  refresh with `-Dspring.context.exit=onRefresh`.
- **Default charset is UTF-8** everywhere since Java 18 (JEP 400).
- In containers, size the heap relative to the limit (`-XX:MaxRAMPercentage=75`) and fail fast on
  heap exhaustion (`-XX:+ExitOnOutOfMemoryError`) so the orchestrator restarts the instance.

## 8. Preview and incubator features: do not ship

On JDK 25, javac rejects these APIs or syntax without `--enable-preview`. Mention them only when the
user explicitly asks about upcoming Java.

| Feature | Status (JDK 25 → 26) |
|---|---|
| Structured concurrency (`StructuredTaskScope`) | 5th preview (JEP 505) → 6th preview (JEP 525) |
| Primitive types in patterns, `instanceof`, `switch` | 3rd preview (JEP 507) → 4th preview |
| Stable values (`StableValue`) | preview (JEP 502) |
| PEM encodings of cryptographic objects | preview (JEP 470) → 2nd preview |
| Vector API | incubator (JEP 508) |
| String templates | withdrawn; never shipped |
| Value classes (Valhalla) | early-access builds only |

Java 26 (March 2026) is a short-lived non-LTS release. Production code targets 25 until the next LTS.
