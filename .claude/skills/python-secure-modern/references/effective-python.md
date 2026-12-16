# Effective Python: rules with examples

## Data modeling

**Value objects: frozen, slotted dataclasses with validation in `__post_init__`.**

```python
from dataclasses import dataclass
from decimal import Decimal


@dataclass(frozen=True, slots=True)
class Money:
    amount: Decimal
    currency: str

    def __post_init__(self) -> None:
        if self.amount.as_tuple().exponent < -2:
            raise ValueError("at most 2 decimal places")
        if len(self.currency) != 3 or not self.currency.isupper():
            raise ValueError(f"invalid currency: {self.currency!r}")

    def __add__(self, other: "Money") -> "Money":
        if other.currency != self.currency:
            raise ValueError("currency mismatch")
        return Money(self.amount + other.amount, self.currency)


price = Money(Decimal("19.99"), "EUR")   # Decimal from str, never from float
```

**Boundaries: Pydantic models.** Parse external input once; pass typed objects inward.

```python
from pydantic import BaseModel, ConfigDict, Field, EmailStr


class CreateUser(BaseModel):
    model_config = ConfigDict(extra="forbid", str_strip_whitespace=True, frozen=True)

    email: EmailStr
    display_name: str = Field(min_length=1, max_length=80)
    age: int | None = Field(default=None, ge=13, le=130)
```

`extra="forbid"` rejects unknown fields (mass-assignment protection). Use `EmailStr` only with the
`email` extra installed (`pydantic[email]`).

**Closed sets: `StrEnum` / `Literal`.**

```python
from enum import StrEnum

class Status(StrEnum):
    PENDING = "pending"
    PAID = "paid"
    CANCELLED = "cancelled"
```

**Choosing a container**

| Need | Use |
|---|---|
| Internal immutable record | `@dataclass(frozen=True, slots=True)` |
| Validated external data | Pydantic `BaseModel` |
| Tiny positional record | `NamedTuple` |
| JSON-shaped dict you don't own | `TypedDict` |
| Constant mapping | `frozendict` (3.15) or `types.MappingProxyType` |

## Functions

- Keyword-only parameters after the first one or two: `def send(to: str, *, subject: str, retries: int = 3)`.
- No mutable defaults: `def f(items: list[str] | None = None)` then `items = [] if items is None else items`.
- Return empty collections, not `None`, for "nothing found".
- One responsibility; if you need "and" to describe it, split it.
- Boolean flag parameters that change behavior → two functions or an `Enum`.
- Prefer pure functions; pass dependencies (`clock`, `repo`, `client`) as parameters.

```python
from collections.abc import Callable
from datetime import datetime, UTC

Clock = Callable[[], datetime]

def is_expired(expires_at: datetime, *, now: Clock = lambda: datetime.now(UTC)) -> bool:
    return now() >= expires_at
```

## Errors

```python
class AppError(Exception):
    """Base for all expected application errors."""

class NotFoundError(AppError): ...
class PermissionDeniedError(AppError): ...
class ValidationFailedError(AppError): ...
```

- Raise the most specific exception; catch the narrowest one you can handle.
- `raise NewError(...) from err` when translating; `from None` only to hide irrelevant internals.
- Never `except:` or `except Exception: pass`. If you must catch broadly at a top-level boundary,
  log with `logger.exception(...)` and re-raise or return a controlled error.
- Don't log and re-raise at every layer; log once where it's handled.
- Error messages must not contain secrets, tokens, or full personal data.
- `assert` is for invariants during development only; it is stripped with `-O`. Never use it for
  input validation or security checks.

## Resources and I/O

```python
from contextlib import ExitStack
from pathlib import Path

def merge(paths: list[Path], out: Path) -> None:
    with ExitStack() as stack, out.open("w", encoding="utf-8") as dst:
        files = [stack.enter_context(p.open(encoding="utf-8")) for p in paths]
        for f in files:
            dst.writelines(f)
```

- `pathlib.Path` for paths; `Path.read_text(encoding="utf-8")` for small files; stream big ones.
- Always `encoding="utf-8"` on text I/O (default on 3.15, still explicit for portability).
- Atomic writes: write to a temp file in the same directory, then `os.replace`.

```python
import os, tempfile
from pathlib import Path

def write_atomic(path: Path, data: str) -> None:
    fd, tmp = tempfile.mkstemp(dir=path.parent, prefix=path.name, suffix=".tmp")
    try:
        with os.fdopen(fd, "w", encoding="utf-8") as f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, path)
    except BaseException:
        Path(tmp).unlink(missing_ok=True)
        raise
```

## Classes

- Prefer composition and `Protocol`s over inheritance hierarchies.
- `__slots__` (or `slots=True`) on classes created in large numbers.
- `@property` only for cheap, side-effect-free attribute access.
- `__repr__` that helps debugging but never prints secrets (`SecretStr`, or `field(repr=False)`).
- `@functools.cached_property` for expensive derived values on immutable-ish objects (not thread-safe
  for concurrent first access).
- `typing.override` on overriding methods so renames are caught.

## Iteration and collections

```python
for i, row in enumerate(rows, start=1): ...
for a, b in zip(xs, ys, strict=True): ...          # fails loudly on length mismatch
totals = {k: sum(v) for k, v in groups.items()}
first_admin = next((u for u in users if u.is_admin), None)
```

- `itertools.batched` (3.12) for chunking; `itertools.pairwise`, `groupby` (after sorting).
- `collections.Counter`, `defaultdict`, `deque(maxlen=...)` before hand-written equivalents.
- `sorted(items, key=attrgetter("created_at"))` over lambda when possible.
- Generators for large or streaming data; materialize with `list()` only when needed.

## Patterns that fit Python

| Pattern | Python form |
|---|---|
| Strategy | pass a function or a `Protocol` implementation |
| Factory | a classmethod (`Money.of("19.99", "EUR")`) or a plain function |
| Adapter / port | `Protocol` + a class per external system |
| State machine | `Enum` states + a transition table (`frozendict`/dict of allowed moves) |
| Result type | tagged union of frozen dataclasses + `match` |
| Decorator | `functools.wraps`, keep signatures typed with `ParamSpec` |
| Singleton | a module-level instance created in an explicit `setup()`, not at import |

```python
import logging
import time
from collections.abc import Callable
from functools import wraps

logger = logging.getLogger(__name__)

def timed[**P, R](fn: Callable[P, R]) -> Callable[P, R]:
    @wraps(fn)
    def wrapper(*args: P.args, **kwargs: P.kwargs) -> R:
        start = time.perf_counter()
        try:
            return fn(*args, **kwargs)
        finally:
            logger.debug("%s took %.3fs", fn.__qualname__, time.perf_counter() - start)
    return wrapper
```

## Modules and scripts

- No side effects at import: no network, file reads, config parsing, logging config, or DB
  connections. Do them in `main()` or an app factory.
- `if __name__ == "__main__": raise SystemExit(main())` with `main() -> int`.
- CLI: `argparse` for small tools, Typer/Click for bigger ones; validate arguments into typed objects.
- Single-file scripts with dependencies: PEP 723 header, run with `uv run`:

```python
# /// script
# requires-python = ">=3.14"
# dependencies = ["httpx>=0.28"]
# ///
```
