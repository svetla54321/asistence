# Tooling, project layout, and production

## Project layout

```
myproject/
  pyproject.toml
  uv.lock
  .python-version
  src/app/
    __init__.py
    main.py
    settings.py
    <feature>/...
  tests/
  migrations/            # alembic
  Dockerfile
```

`src/` layout prevents tests from importing the working directory by accident.

## uv

```bash
uv init --package myproject        # pyproject + src layout
uv python pin 3.14
uv add fastapi "sqlalchemy>=2.1,<2.2" pydantic-settings httpx
uv add --dev pytest hypothesis ruff ty pip-audit
uv sync --locked                   # CI and Docker: fail if uv.lock is stale
uv run pytest
uv lock --upgrade-package httpx    # targeted upgrade
```

- Commit `uv.lock` and `.python-version`.
- Applications pin exactly via the lock; libraries declare ranges in `pyproject.toml`.
- Scripts: PEP 723 header + `uv run script.py`.

## pyproject.toml essentials

```toml
[project]
name = "app"
version = "0.1.0"
requires-python = ">=3.14"
dependencies = [
  "fastapi>=0.160",
  "pydantic>=2.14",
  "pydantic-settings>=2.6",
  "sqlalchemy>=2.1,<2.2",
  "httpx>=0.28",
]

[dependency-groups]
dev = ["pytest>=9", "hypothesis", "ruff", "ty", "pip-audit", "testcontainers[postgres]", "respx"]

[tool.ruff]
line-length = 100
target-version = "py314"

[tool.ruff.lint]
select = [
  "E", "W", "F",      # pycodestyle, pyflakes
  "I",                # isort
  "UP",               # pyupgrade
  "B",                # bugbear
  "S",                # bandit (security)
  "C4", "SIM", "RET", "PIE", "PERF",
  "DTZ",              # naive datetimes
  "TRY",              # exception anti-patterns
  "ASYNC",            # blocking calls in async code
  "PT",               # pytest style
  "PTH",              # pathlib
  "N", "ANN", "RUF",
]
ignore = ["ANN401"]   # allow Any where justified; review each use

[tool.ruff.lint.per-file-ignores]
"tests/**" = ["S101", "ANN"]       # assert is fine in tests

[tool.ruff.lint.flake8-tidy-imports.banned-api]
"pickle".msg = "Do not use pickle; use JSON + Pydantic."
"os.system".msg = "Use subprocess.run with an argument list."
```

Check the exact Ruff rule codes against the installed version (`ruff rule <code>`).

## Type checking

Pick one and run it in CI:

- **ty 1.x** (Astral, stable since Dec 2026): very fast, good diagnostics; configure in
  `[tool.ty]`.
- **Pyright** (strict mode) or **mypy** (`strict = true`): mature, widest plugin support (mypy has
  plugins for Pydantic and SQLAlchemy).

Rules: no untyped public functions; `# type: ignore[code]  # reason` only; treat new errors as
build failures.

## Pre-commit / CI gates

1. `ruff format --check` and `ruff check`
2. type checker
3. unit tests with branch coverage
4. integration tests (testcontainers)
5. `pip-audit` (vulnerable dependencies) and secret scanning
6. `alembic check` for migration drift
7. Container image scan

## Logging

```python
import logging
import structlog

def configure_logging(level: str = "INFO") -> None:
    logging.basicConfig(level=level, format="%(message)s")
    structlog.configure(
        processors=[
            structlog.contextvars.merge_contextvars,
            structlog.processors.add_log_level,
            structlog.processors.TimeStamper(fmt="iso", utc=True),
            redact_secrets,                       # your processor: drops token/password keys
            structlog.processors.dict_tracebacks,
            structlog.processors.JSONRenderer(),
        ],
    )

log = structlog.get_logger()
log.info("order_created", order_id=str(order.id), total=str(order.total))
```

- Configure logging once at startup, never at import in library code.
- Libraries: `logger = logging.getLogger(__name__)` and no handlers.
- Stdlib: `logger.info("user %s logged in", user_id)` (lazy formatting), not f-strings.
- `logger.exception(...)` inside `except` to keep the traceback; log once.
- Request IDs and trace IDs via `contextvars`.

## Observability

- OpenTelemetry SDK + instrumentations (FastAPI, httpx, SQLAlchemy); export via OTLP.
- Metrics: request latency histograms, error counts, queue depth, external call latency and cost.
- Health: liveness (process up) and readiness (DB reachable, migrations applied) endpoints.

## Containers

```dockerfile
FROM python:3.14-slim AS build
COPY --from=ghcr.io/astral-sh/uv:latest /uv /usr/local/bin/uv
WORKDIR /app
ENV UV_COMPILE_BYTECODE=1 UV_LINK_MODE=copy
COPY pyproject.toml uv.lock ./
RUN uv sync --locked --no-dev --no-install-project
COPY src ./src
RUN uv sync --locked --no-dev

FROM python:3.14-slim
RUN useradd --create-home --uid 10001 app
WORKDIR /app
COPY --from=build --chown=app:app /app /app
USER app
ENV PATH="/app/.venv/bin:$PATH" PYTHONDONTWRITEBYTECODE=1 PYTHONUNBUFFERED=1
EXPOSE 8000
CMD ["uvicorn", "app.main:create_app", "--factory", "--host", "0.0.0.0", "--port", "8000"]
```

- Pin the uv image to a version (or digest) in real builds instead of `latest`.
- Non-root user, slim base, no compilers in the runtime stage, no `.env` copied into the image.
- Handle SIGTERM: uvicorn shuts down gracefully; long jobs check a shutdown flag.

## Packaging libraries

- Build with `uv build`; publish with trusted publishing (GitHub OIDC) and attestations.
- Ship `py.typed` for typed packages.
- Semantic versioning; deprecate with `warnings.deprecated` (3.13+) before removing.
