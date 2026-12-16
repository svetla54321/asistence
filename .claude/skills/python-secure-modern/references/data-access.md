# Data access: SQLAlchemy 2.1 and Alembic

SQLAlchemy 2.1 (Sept 2026) is the default install and needs Python 3.11+. 2.0 is still maintained;
pin `sqlalchemy>=2.0,<2.1` if you haven't tested 2.1 yet. Read the 2.1 migration guide before
upgrading.

## Models

```python
from datetime import datetime
from decimal import Decimal
from uuid import UUID, uuid4

from sqlalchemy import ForeignKey, Numeric, String, func
from sqlalchemy.orm import DeclarativeBase, Mapped, mapped_column, relationship


class Base(DeclarativeBase):
    pass


class Customer(Base):
    __tablename__ = "customers"

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    email: Mapped[str] = mapped_column(String(320), unique=True)
    orders: Mapped[list["Order"]] = relationship(back_populates="customer", lazy="raise")


class Order(Base):
    __tablename__ = "orders"

    id: Mapped[UUID] = mapped_column(primary_key=True, default=uuid4)
    customer_id: Mapped[UUID] = mapped_column(ForeignKey("customers.id"), index=True)
    total: Mapped[Decimal] = mapped_column(Numeric(12, 2))
    created_at: Mapped[datetime] = mapped_column(server_default=func.now())
    version: Mapped[int] = mapped_column(default=1)

    customer: Mapped[Customer] = relationship(back_populates="orders", lazy="raise")

    __mapper_args__ = {"version_id_col": version}   # optimistic locking
```

- `lazy="raise"` makes accidental lazy loads (N+1) fail loudly; load explicitly per query.
- `Numeric` + `Decimal` for money; timezone-aware timestamps (`DateTime(timezone=True)`) for
  anything compared across zones.
- Indexes for every foreign key and query filter you actually use.

## Engine and sessions

```python
from sqlalchemy import create_engine
from sqlalchemy.orm import sessionmaker

engine = create_engine(
    settings.database_url.unicode_string(),
    pool_size=10, max_overflow=5, pool_pre_ping=True, pool_recycle=1800,
)
SessionFactory = sessionmaker(engine, expire_on_commit=False)

def place_order(cmd: OrderCreate, user: User) -> Order:
    with SessionFactory() as session, session.begin():     # commit on success, rollback on error
        order = Order(customer_id=user.customer_id, total=price_for(cmd))
        session.add(order)
        return order
```

- One session per unit of work (request or job); never a global session.
- Transactions at the service layer; no network calls to other services inside a transaction.
- Async: `create_async_engine` + `async_sessionmaker` with an async driver (`asyncpg`,
  `psycopg` async); never share an `AsyncSession` across concurrent tasks.

## Queries

```python
from sqlalchemy import select
from sqlalchemy.orm import selectinload

stmt = (
    select(Customer)
    .where(Customer.email == email)
    .options(selectinload(Customer.orders))
)
customer = session.scalars(stmt).one_or_none()
```

- 2.0-style `select()` only; no legacy `session.query()` in new code.
- `scalars(...).all()` / `.one()` / `.one_or_none()`; `session.get(Model, pk)` for primary keys.
- Avoid N+1: `selectinload` for collections, `joinedload` for many-to-one.
- Keyset pagination for large tables:

```python
stmt = (
    select(Order)
    .where(Order.customer_id == customer_id, Order.created_at < cursor)
    .order_by(Order.created_at.desc())
    .limit(limit)
)
```

- Bulk work: Core `insert()`/`update()` with lists of dicts, or `session.execute(insert(Model), rows)`.
- Raw SQL: `text("... :param")` with bound parameters only (see `security.md`).

## Alembic

- `alembic revision --autogenerate -m "add orders"` then **read and edit** the generated script.
- Migrations are append-only after release; fix with a new migration.
- Expand/contract for zero-downtime: add nullable column → backfill → switch code → add constraint
  → drop old column in a later release.
- Large backfills in batches, outside the schema migration if they take long.
- CI: run `alembic upgrade head` against a fresh Postgres (testcontainers) and check
  `alembic check` (no pending autogenerate diff).

## Mapping at the boundary

Services return domain objects or Pydantic models, not ORM instances, to the web layer or other
modules. This keeps lazy-loading and session lifetime problems out of serialization.
