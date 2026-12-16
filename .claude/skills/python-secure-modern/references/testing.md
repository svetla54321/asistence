# Testing with pytest 9

## Configuration (`pyproject.toml`)

pytest 9 reads native TOML from `[tool.pytest]` (or a separate `pytest.toml`).

```toml
[tool.pytest]
minversion = "9.0"
testpaths = ["tests"]
addopts = ["-ra", "--strict-markers", "--strict-config"]
xfail_strict = true
filterwarnings = ["error"]          # warnings fail tests; add explicit ignores when needed
markers = ["integration: needs Docker (testcontainers)"]

[tool.coverage.run]
branch = true
source = ["src/app"]
```

## Layout

```
tests/
  conftest.py          # shared fixtures
  unit/                # pure logic, no I/O, milliseconds
  integration/         # real Postgres via testcontainers, HTTP via the app
  security/            # one test per rejected-input class
```

## Style

```python
import pytest
from decimal import Decimal

from app.money import Money


@pytest.mark.parametrize(
    ("raw", "expected"),
    [("19.99", Decimal("19.99")), ("0.10", Decimal("0.10"))],
)
def test_accepts_two_decimal_places(raw: str, expected: Decimal) -> None:
    assert Money(Decimal(raw), "EUR").amount == expected


def test_rejects_three_decimal_places() -> None:
    with pytest.raises(ValueError, match="2 decimal places"):
        Money(Decimal("1.234"), "EUR")
```

- Plain `assert`; `pytest.raises(..., match=...)` to pin the error.
- Names describe behavior; Arrange-Act-Assert with blank lines between.
- One behavior per test; parametrize tables of cases (pytest 9.2+: `ids`/`indirect`/`scope` are
  keyword-only).
- Fixtures over setup methods; narrowest scope that works; `yield` fixtures for teardown.
- `tmp_path` for files, `monkeypatch` for env vars, `caplog` for log assertions.

## Fakes over mocks

```python
class FakeClock:
    def __init__(self, now: datetime) -> None:
        self.now = now
    def __call__(self) -> datetime:
        return self.now


class InMemoryOrders:
    def __init__(self) -> None:
        self.items: dict[UUID, Order] = {}
    def add(self, order: Order) -> None:
        self.items[order.id] = order
    def get(self, order_id: UUID) -> Order | None:
        return self.items.get(order_id)
```

- Fakes implement the same `Protocol` as the real adapter; the type checker keeps them honest.
- `unittest.mock` only at true boundaries; `autospec=True` so signatures are enforced.
- HTTP: `respx` for httpx, or a `MockTransport`:

```python
import httpx

def handler(request: httpx.Request) -> httpx.Response:
    assert request.url.path == "/v1/rates"
    return httpx.Response(200, json={"EUR": "1.0"})

client = httpx.Client(transport=httpx.MockTransport(handler), base_url="https://api.test")
```

## Property-based tests (Hypothesis)

```python
from hypothesis import given, strategies as st

@given(st.decimals(min_value=0, max_value=10**9, places=2), st.decimals(min_value=0, max_value=10**9, places=2))
def test_addition_is_commutative(a, b) -> None:
    assert Money(a, "EUR") + Money(b, "EUR") == Money(b, "EUR") + Money(a, "EUR")

@given(st.text())
def test_parser_never_crashes_unexpectedly(raw: str) -> None:
    try:
        parse_command(raw)
    except ValidationFailedError:
        pass   # the only allowed failure
```

Use for parsers, validators, serializers (round-trip), and math.

## Async tests

- `pytest-asyncio` (`asyncio_mode = "auto"` in config) or `anyio`'s pytest plugin.
- Use `httpx.AsyncClient(transport=httpx.ASGITransport(app=app), base_url="http://test")` to call a
  FastAPI app in-process.

## Integration tests with testcontainers

```python
import pytest
from sqlalchemy import create_engine
from testcontainers.postgres import PostgresContainer

@pytest.fixture(scope="session")
def engine():
    with PostgresContainer("pgvector/pgvector:pg17") as pg:
        engine = create_engine(pg.get_connection_url())
        run_migrations(engine)            # alembic upgrade head
        yield engine
        engine.dispose()

@pytest.fixture
def session(engine):
    with engine.connect() as conn:
        trans = conn.begin()
        with Session(bind=conn, join_transaction_mode="create_savepoint") as s:
            yield s
        trans.rollback()                  # each test starts clean
```

Test against the same database engine as production. SQLite does not behave like Postgres.

## Security tests

One test per class of rejected input, for example:

```python
@pytest.mark.parametrize("name", ["../etc/passwd", "/abs/path", "a/../../b"])
def test_rejects_path_traversal(name: str) -> None:
    with pytest.raises(PermissionDeniedError):
        safe_path(name)

def test_user_cannot_read_other_users_order(client, alice_token, bobs_order_id) -> None:
    response = client.get(f"/api/orders/{bobs_order_id}", headers={"Authorization": f"Bearer {alice_token}"})
    assert response.status_code == 404
```

## Determinism

- Inject clocks and random generators (`random.Random(seed)`); freeze time with a fake clock, not
  global patching, where possible.
- No `time.sleep`; poll with a timeout helper or use events.
- No network in unit tests (`pytest-socket` can enforce it).
- Tests must pass in any order (`pytest-randomly` in CI) and in parallel (`pytest-xdist`).

## CI

```bash
uv run ruff check .
uv run ruff format --check .
uv run ty check            # or: pyright / mypy --strict
uv run pytest -m "not integration" --cov
uv run pytest -m integration
uv run pip-audit
```
