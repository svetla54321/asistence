# Web and APIs: FastAPI, Pydantic, httpx

## Application structure

```
src/app/
  main.py            # create_app(), lifespan
  settings.py        # Settings(BaseSettings)
  deps.py            # shared dependencies (db session, current user, clients)
  errors.py          # AppError hierarchy + exception handlers
  orders/
    api.py           # APIRouter: thin HTTP layer
    schemas.py       # request/response models
    service.py       # use cases, authorization
    repository.py    # data access
```

## App factory and lifespan

```python
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

import httpx
from fastapi import FastAPI

from app.settings import Settings
from app.errors import register_error_handlers
from app.orders.api import router as orders_router


def create_app(settings: Settings | None = None) -> FastAPI:
    settings = settings or Settings()

    @asynccontextmanager
    async def lifespan(app: FastAPI) -> AsyncIterator[None]:
        async with httpx.AsyncClient(
            timeout=httpx.Timeout(10.0, connect=3.0),
            limits=httpx.Limits(max_connections=50, max_keepalive_connections=10),
        ) as client:
            app.state.http = client
            app.state.settings = settings
            yield

    app = FastAPI(
        lifespan=lifespan,
        docs_url="/docs" if settings.debug else None,   # no public docs in production
        redoc_url=None,
    )
    register_error_handlers(app)
    app.include_router(orders_router, prefix="/api/orders")
    return app
```

Nothing happens at import time; tests call `create_app(test_settings)`.

## Schemas

```python
from datetime import datetime
from decimal import Decimal
from uuid import UUID

from pydantic import BaseModel, ConfigDict, Field


class OrderCreate(BaseModel):
    model_config = ConfigDict(extra="forbid", frozen=True)

    product_id: UUID
    quantity: int = Field(ge=1, le=100)
    note: str | None = Field(default=None, max_length=500)


class OrderOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: UUID
    product_id: UUID
    quantity: int
    total: Decimal
    created_at: datetime
```

- Separate input and output models; never echo internal fields (hashes, internal flags, owner IDs
  the caller shouldn't see).
- `extra="forbid"` on inputs; constraints on every field (length, range, pattern).
- `from_attributes=True` on output models built from ORM objects, mapped in the service layer.

## Dependencies with `Annotated`

```python
from typing import Annotated
from fastapi import Depends, Request
from sqlalchemy.orm import Session


def get_session(request: Request):
    with request.app.state.session_factory() as session:
        yield session

SessionDep = Annotated[Session, Depends(get_session)]
CurrentUser = Annotated["User", Depends(get_current_user)]
```

## Thin endpoints, authorization in the service

```python
from fastapi import APIRouter, status

router = APIRouter(tags=["orders"])


@router.post("", status_code=status.HTTP_201_CREATED, response_model=OrderOut)
def create_order(body: OrderCreate, user: CurrentUser, session: SessionDep) -> OrderOut:
    order = order_service.create(session, user=user, command=body)
    return OrderOut.model_validate(order)


@router.get("/{order_id}", response_model=OrderOut)
def get_order(order_id: UUID, user: CurrentUser, session: SessionDep) -> OrderOut:
    order = order_service.get_for_user(session, user=user, order_id=order_id)  # 404 if not owner
    return OrderOut.model_validate(order)
```

```python
def get_for_user(session: Session, *, user: User, order_id: UUID) -> Order:
    order = session.get(Order, order_id)
    if order is None or (order.owner_id != user.id and not user.is_admin):
        raise NotFoundError("order not found")   # same answer for "missing" and "not yours"
    return order
```

`def` endpoints run in a threadpool (right for sync DB drivers); `async def` endpoints must never
block.

## Errors as problem details

```python
import logging

from fastapi import FastAPI, Request
from fastapi.responses import JSONResponse

logger = logging.getLogger(__name__)

def register_error_handlers(app: FastAPI) -> None:
    @app.exception_handler(NotFoundError)
    async def not_found(request: Request, exc: NotFoundError) -> JSONResponse:
        return JSONResponse(
            status_code=404,
            media_type="application/problem+json",
            content={"type": "about:blank", "title": "Not Found", "status": 404, "detail": str(exc)},
        )

    @app.exception_handler(Exception)
    async def unexpected(request: Request, exc: Exception) -> JSONResponse:
        logger.exception("unhandled error", extra={"path": request.url.path})
        return JSONResponse(
            status_code=500,
            media_type="application/problem+json",
            content={"type": "about:blank", "title": "Internal Server Error", "status": 500},
        )
```

Never return exception text or tracebacks for 500s.

## Pagination

Every collection endpoint is paginated with a hard maximum (`limit: int = Query(20, ge=1, le=100)`).
Prefer cursor (keyset) pagination for large or changing tables.

## Authentication

- OAuth2/OIDC with a proven library (Authlib, `fastapi.security` + PyJWT with pinned algorithms,
  audience, issuer, expiry, and JWKS caching).
- Cookie sessions: `Secure`, `HttpOnly`, `SameSite=Lax` or `Strict`, CSRF tokens for state changes.
- Password login: argon2 hashing, rate limiting, generic error messages.

## Middleware and hardening

- CORS: `CORSMiddleware(allow_origins=[...explicit...], allow_credentials=True)` only with explicit
  origins.
- `TrustedHostMiddleware` with allowed hosts.
- Request size limits at the proxy (and in-app for uploads).
- Security headers at the proxy or a small middleware.
- Run behind a production server (uvicorn with workers, or gunicorn + uvicorn workers); no
  `--reload` in production.

## Outbound HTTP with httpx

```python
import asyncio
import random

import httpx

RETRYABLE = {429, 502, 503, 504}

async def get_json(client: httpx.AsyncClient, url: str, *, attempts: int = 3) -> dict:
    for attempt in range(1, attempts + 1):
        try:
            response = await client.get(url)
            if response.status_code in RETRYABLE and attempt < attempts:
                raise httpx.HTTPStatusError("retryable", request=response.request, response=response)
            response.raise_for_status()
            return response.json()
        except (httpx.TransportError, httpx.HTTPStatusError) as err:
            retryable = isinstance(err, httpx.TransportError) or err.response.status_code in RETRYABLE
            if not retryable or attempt == attempts:
                raise
            await asyncio.sleep(min(2 ** attempt, 10) * random.uniform(0.5, 1.0))
    raise AssertionError("unreachable")
```

- One client per app (connection pooling); explicit `Timeout` and `Limits`.
- Retry only idempotent requests (GET, PUT with idempotency keys); honor `Retry-After`.
- Or use `tenacity` for retry policy instead of hand-written loops.
- Validate responses with Pydantic before use.

## Settings

See `security.md` → Secrets. Load `Settings()` once in `create_app`, store on `app.state`, and
expose through a dependency. Never read `os.environ` deep inside business code.
