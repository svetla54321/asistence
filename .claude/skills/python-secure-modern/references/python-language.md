# Python language and typing (3.11 → 3.15)

## Version gates

Read `requires-python` in `pyproject.toml` first. Use a feature only if the floor allows it.

| Floor | You may use |
|---|---|
| 3.11 | `TaskGroup`, `asyncio.timeout`, `ExceptionGroup`/`except*`, `add_note`, `tomllib`, `Self`, `StrEnum`, `datetime.UTC` |
| 3.12 | PEP 695: `def f[T](x: T) -> T`, `class Box[T]:`, `type Alias = ...`; `typing.override`; f-string grammar relaxed (nested quotes) |
| 3.13 | `warnings.deprecated`, `copy.replace`, `TypeIs`, `ReadOnly` in TypedDict, defaults for type params |
| 3.14 | deferred annotations (PEP 649/749, `annotationlib`), t-strings (PEP 750), `except A, B:` without `as` (PEP 758), `SyntaxWarning` for `return`/`break`/`continue` leaving `finally` (PEP 765), `concurrent.interpreters` + `InterpreterPoolExecutor`, `compression.zstd`, `python -m asyncio ps/pstree PID`, free-threaded build officially supported |
| 3.15 | `lazy import` (PEP 810), `frozendict` (PEP 814), `sentinel` builtin (PEP 661), UTF-8 default encoding (PEP 686), `profiling` package with Tachyon sampler (PEP 799), `TypeForm` (PEP 747), TypedDict extra items (PEP 728), disjoint bases (PEP 800) |

End of life: 3.10 since Oct 2026, 3.11 in Oct 2027. Libraries should support the oldest
non-EOL version their users need; applications should run the newest version their dependencies
support.

## Typing rules

- Type every public function, method, and module-level constant. Private helpers may rely on
  inference when obvious.
- `X | None` over `Optional[X]`; built-in generics (`list[str]`, `dict[str, int]`).
- Accept abstract, return concrete: parameters as `Sequence`, `Mapping`, `Iterable` (from
  `collections.abc`); return `list`, `dict`.
- `Protocol` for interfaces you own (structural typing); avoid ABC inheritance for ports.
- `NewType` for IDs that must not be mixed (`UserId = NewType("UserId", int)`).
- `Literal[...]` and `Enum` for closed sets; `TypedDict` only for JSON-shaped dicts you can't turn
  into models.
- `Final` for constants; `@final` for classes not meant for subclassing.
- `TypeIs` (3.13) / `TypeGuard` for custom narrowing functions.
- `Any` only at a boundary you immediately validate; `object` when you mean "anything, unknown".
- `# type: ignore[code]  # reason` — always with the error code and a reason. Never blanket.
- `cast()` is an assertion the checker can't verify; prefer narrowing (`isinstance`, `match`).

```python
from collections.abc import Iterable, Sequence
from typing import Protocol, NewType, Literal

UserId = NewType("UserId", int)
Role = Literal["admin", "editor", "viewer"]


class UserRepository(Protocol):
    def get(self, user_id: UserId) -> "User | None": ...
    def by_role(self, role: Role) -> Sequence["User"]: ...


def emails(users: Iterable["User"]) -> list[str]:
    return [u.email for u in users]
```

### PEP 695 generics (3.12+)

```python
def first[T](items: Sequence[T], default: T) -> T:
    return items[0] if items else default


class Page[T]:
    def __init__(self, items: list[T], next_cursor: str | None) -> None:
        self.items = items
        self.next_cursor = next_cursor


type JsonValue = str | int | float | bool | None | list[JsonValue] | dict[str, JsonValue]
```

### Deferred annotations (3.14)

Annotations are evaluated lazily, so forward references work without quotes or
`from __future__ import annotations`. Libraries that read annotations at runtime should use
`annotationlib.get_annotations(obj, format=Format.FORWARDREF)` instead of `__annotations__`.
On a 3.14+ floor, drop `from __future__ import annotations` in new code (it still works, but changes
semantics to strings).

## Pattern matching

- Match on class patterns of dataclasses/tagged unions, mapping patterns for parsed JSON.
- Always end with a branch that fails loudly (`case _: raise ...` or an `assert_never`).

```python
from typing import assert_never

def handle(event: Created | Deleted) -> None:
    match event:
        case Created(id=id_, payload=payload):
            create(id_, payload)
        case Deleted(id=id_):
            delete(id_)
        case _:
            assert_never(event)
```

## Exceptions (3.11+)

```python
try:
    result = parse(raw)
except ValueError as err:
    err.add_note(f"while parsing record {record_id}")
    raise
```

```python
async with asyncio.TaskGroup() as tg:  # failures arrive as an ExceptionGroup
    tg.create_task(fetch_a())
    tg.create_task(fetch_b())
# handle selectively
try:
    ...
except* TimeoutError as group:
    log_timeouts(group.exceptions)
```

3.14: `except TimeoutError, ConnectionError:` is allowed **only without** `as`. With a name, keep
the parentheses: `except (TimeoutError, ConnectionError) as err:`.

3.14: `return`, `break`, or `continue` that leaves a `finally` block emits `SyntaxWarning`. It
silently discards an in-flight exception; restructure the code.

## Template strings (3.14)

`t"..."` produces a `string.templatelib.Template` (static strings + `Interpolation` objects),
not a `str`. A consumer function decides how to escape each interpolation. Use t-strings only with
a library or function that processes them safely; passing an f-string to a SQL or shell API is
still an injection bug.

```python
from html import escape
from string.templatelib import Template, Interpolation

def html(template: Template) -> str:
    parts: list[str] = []
    for item in template:
        if isinstance(item, Interpolation):
            parts.append(escape(str(item.value)))
        else:
            parts.append(item)
    return "".join(parts)

name = "<script>alert(1)</script>"
safe = html(t"<p>Hello {name}</p>")  # <p>Hello &lt;script&gt;...</p>
```

## Lazy imports (3.15)

```python
lazy import json
lazy from pathlib import Path
```

- Module scope only; `SyntaxError` inside functions, classes, or `try`/`except`.
- Not allowed: `lazy from x import *`, `lazy from __future__ import ...`.
- Global control: `-X lazy_imports=all` or `PYTHON_LAZY_IMPORTS=all`; filter with
  `sys.set_lazy_imports_filter(fn)`.
- For code that must also run on older versions: module-level `__lazy_modules__ = ["json"]`
  makes plain `import json` lazy on 3.15.
- Use for CLI startup time and heavy optional modules. Import errors now surface at first use, so
  test the paths that use lazily imported modules.

## frozendict and sentinel (3.15)

- `frozendict(x=1)` is immutable, hashable if its contents are, not a `dict` subclass. Check with
  `isinstance(v, (dict, frozendict))` or `collections.abc.Mapping`. Use for constant lookup tables
  and cache keys.
- `sentinel` is a builtin for unique marker values (e.g. "argument not given" distinct from
  `None`). Check the 3.15 docs for its constructor before using it; on older floors use a private
  `object()` or an `Enum` member.

## Encoding (3.15)

`open()` and friends default to UTF-8 regardless of locale on 3.15. Still pass
`encoding="utf-8"` explicitly in any code that may run on 3.14 or older, and to make intent visible.
`encoding="locale"` restores the old behavior; `PYTHONUTF8=0` opts out globally.

## Idioms that changed

| Old | Now |
|---|---|
| `datetime.utcnow()` | `datetime.now(UTC)` |
| `pytz` | `zoneinfo.ZoneInfo` |
| `typing.List`, `Dict`, `Optional` | `list`, `dict`, `X \| None` |
| `TypeVar("T")` + `Generic[T]` | `class Box[T]:` (3.12+) |
| `asyncio.get_event_loop()` in app code | `asyncio.run(main())` |
| `asyncio.wait_for(...)` | `async with asyncio.timeout(s):` |
| `cProfile` only | `python -m profiling.sampling` (3.15) for production-like profiling |
| `re.match` | `re.prefixmatch` (3.15, `match` soft-deprecated) |
| `__cached__` | `__spec__.cached` (3.15 removed `__cached__`) |
