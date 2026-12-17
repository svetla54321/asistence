---
name: python-secure-modern
description: "Write, review, refactor, and test production-grade, secure Python on Python 3.14/3.15 with the modern toolchain (uv, Ruff, ty or Pyright/mypy, pytest 9) and libraries (Pydantic 2, FastAPI, SQLAlchemy 2.1, httpx). Use this skill for ANY Python task: a script, module, CLI, class, API endpoint, data model, database access, async code, test, packaging, configuration, security review, code review, or refactoring, even casual asks like \"write me a Python script\", \"is this code OK?\" or \"help me with FastAPI\". Also use it when the user mentions type hints, dataclasses, Pydantic, asyncio, TaskGroup, free-threading, lazy imports, t-strings, uv, Ruff, mypy, Pyright, ty, pytest, Hypothesis, SQLAlchemy, Alembic, httpx, secrets handling, injection, deserialization, or asks for secure, modern, best-practice Python. Prefer it over other Python skills whenever Python code quality or security matters."
---

# Secure modern Python (3.14 / 3.15)

Write Python the way a careful senior engineer who tracks the platform would in late 2026: **correct
first, then secure, then clear, then idiomatic, then fast**. This file is the operating guide; the
`references/` files hold the depth. Before writing non-trivial code, read the reference that matches
the task (index at the bottom).

## Target stack

| Layer | Version (Dec 2026) | Notes |
|---|---|---|
| Python | **3.14** (Oct 2025) for production, **3.15** (Oct 2026) for new projects that can adopt it | 3.10 is end-of-life since Oct 2026; floor new libraries at 3.11+ |
| Project / env | **uv** (`pyproject.toml` + `uv.lock`) | One tool for Python versions, venvs, locking, running |
| Lint + format | **Ruff** (lint and format) | Replaces flake8, isort, black, pyupgrade, most of bandit |
| Type check | **ty 1.x** (stable Dec 2026), or Pyright / mypy `--strict` | Pick one per repo and run it in CI |
| Tests | **pytest 9**, Hypothesis, pytest-asyncio or anyio, testcontainers | Native TOML config in `[tool.pytest]` |
| Validation | **Pydantic 2.x** + pydantic-settings | v1 and `pydantic.v1` are gone from current FastAPI |
| Web | **FastAPI** (Pydantic 2 only) or Django 6 | `Annotated` dependencies, lifespan handlers |
| DB | **SQLAlchemy 2.1** (needs Python 3.11+) + Alembic | 2.0-style `select()`, typed `Mapped[...]` |
| HTTP client | **httpx** | Explicit timeouts, one shared client |

## Before writing code

1. **Check the real versions.** Read `pyproject.toml` (`requires-python`, dependencies), `uv.lock`
   or the lockfile, and the CI Python version. Never use 3.15 syntax (`lazy import`, `frozendict`)
   in code that must run on 3.14 or older; never use 3.14 syntax (t-strings, `except A, B:`) below
   3.14. If the floor is older, write compatible code and list upgrade items separately.
2. **Follow the codebase's conventions** (layout, naming, error handling, test style) unless they
   are defective or insecure. Consistency inside one codebase beats importing a different style.
3. **Pick the simplest design that fully meets the requirement.** A function before a class, a
   module before a package, the standard library before a dependency.
4. **Decide the trust boundary and how it will be tested** before writing. Where does untrusted
   data enter? What validates it? What test proves the bad case is rejected?

## Principles behind every rule

- **Correctness → security → clarity → idiom → performance.** Performance work starts from a
  measurement (`profiling.sampling` in 3.15, `cProfile`, py-spy), not from intuition.
- **Type everything that crosses a boundary.** Public functions, return values, data models. A type
  checker in CI catches the bugs tests forget.
- **Parse, don't validate.** Turn untrusted input into typed objects (Pydantic models, dataclasses
  with checks) once, at the edge; trust those types inside.
- **Make illegal states unrepresentable.** `Enum`, `Literal`, frozen dataclasses, `NewType`, and
  tagged unions with `match` instead of loose dicts and string flags.
- **Immutable by default.** `@dataclass(frozen=True, slots=True)`, tuples, `frozendict` (3.15).
- **Explicit over magic.** Explicit dependencies (passed in, not imported globals), explicit
  timeouts, explicit encodings, explicit transactions.
- **Secure by default.** No `eval`/`exec`/`pickle` on untrusted data, no `shell=True`, no string-built
  SQL, secrets only from the environment or a secret store, least privilege everywhere.
- **Production behavior is part of the design.** Timeouts, retries, logs, metrics, and authorization
  are decided while writing the code, not after the first incident.

## Working modes

**Generating code**
- Deliver complete, runnable code: imports and type hints on all public API. Docstrings only where
  they say what the signature cannot (side effects, raised exceptions, units, ordering), never one
  that repeats the name. No pseudocode and no `pass  # TODO` in the core path.
- Include the `pyproject.toml` fragment when you add a dependency or tool config.
- State the reasoning behind non-obvious decisions in one or two sentences each.
- Include tests for non-trivial logic, including at least one test for the rejected/unsafe input.
- For scripts, prefer a PEP 723 inline-metadata header and `uv run script.py` over ad-hoc
  `pip install`.

**Reviewing code**
- Check all nine areas below, not only the one the user asked about. **Security first.**
- Order findings by severity: **Critical** (vulnerability, data loss, wrong result), **Major**
  (design, reliability, maintainability), **Minor** (idiom, style). Give each a before/after
  snippet and the reason it matters.
- Say what is already good. Flag version-upgrade items as upgrade work, not as bugs.

## 1. Modern Python (3.11 → 3.15)

Use these freely once the project's floor allows them:

| Use | Instead of | Since |
|---|---|---|
| `X \| None`, built-in generics `list[int]` | `Optional[X]`, `typing.List` | 3.10 / 3.9 |
| `match` with class and mapping patterns | `isinstance` chains | 3.10 |
| `asyncio.TaskGroup`, `asyncio.timeout()` | bare `gather`, `wait_for` | 3.11 |
| `ExceptionGroup`, `except*`, `add_note()` | swallowing all but one error | 3.11 |
| `Self`, `typing.override`, `type X = ...` aliases, PEP 695 generics `def f[T](x: T)` | `TypeVar` boilerplate | 3.11–3.12 |
| `tomllib`, `datetime.UTC` | third-party TOML, `pytz` | 3.11 |
| Deferred annotations (no `from __future__ import annotations` needed), `annotationlib` | string annotations | 3.14 |
| Template strings `t"..."` (`string.templatelib`) for safe SQL/HTML/shell building | f-strings into sinks | 3.14 |
| `except TimeoutError, ConnectionError:` (no `as`) | `except (A, B):` | 3.14 |
| `compression.zstd` | third-party zstd | 3.14 |
| `lazy import x` / `lazy from x import y` for startup time | imports inside functions | 3.15 |
| `frozendict` | `MappingProxyType` wrappers | 3.15 |
| UTF-8 as default encoding (still pass `encoding=` explicitly for portability) | locale-dependent I/O | 3.15 |

```python
from dataclasses import dataclass
from decimal import Decimal


@dataclass(frozen=True, slots=True)
class Approved:
    auth_code: str
    amount: Decimal


@dataclass(frozen=True, slots=True)
class Declined:
    reason: str


@dataclass(frozen=True, slots=True)
class NeedsReview:
    flag: str


type PaymentResult = Approved | Declined | NeedsReview


def describe(result: PaymentResult) -> str:
    match result:
        case Approved(auth_code=code, amount=amount):
            return f"Approved {code} for {amount}"
        case Declined(reason=reason):
            return f"Declined: {reason}"
        case NeedsReview(flag=flag):
            return f"Needs review: {flag}"
    # A type checker flags a missing case; at runtime this is unreachable.
    raise AssertionError(f"unhandled result: {result!r}")
```

Full feature table, typing rules, and version gates: `references/python-language.md`.

## 2. Effective Python essentials

The rules that prevent most real bugs (all rules with examples: `references/effective-python.md`):

- **Data**: `@dataclass(frozen=True, slots=True)` for internal value objects; Pydantic models at
  I/O boundaries; `Enum`/`StrEnum`/`Literal` instead of magic strings; `Decimal` (from `str`) or
  integer minor units for money, never `float`.
- **Functions**: keyword-only arguments (`*`) after the first one or two; no mutable default
  arguments; return empty collections, not `None`; small functions with one job; type hints on
  everything public.
- **Resources**: `with` for every file, lock, connection, client, and temp dir; `contextlib.ExitStack`
  for dynamic sets; `pathlib.Path` instead of string paths; always pass `encoding="utf-8"`.
- **Errors**: raise specific exceptions (subclass a project base exception); never bare `except:` or
  `except Exception: pass`; `raise ... from err` to keep the cause; log once where handled; use
  `add_note()` for context.
- **Time**: timezone-aware `datetime` only (`datetime.now(UTC)`); inject a clock (a callable) where
  logic depends on "now"; `zoneinfo` for zones.
- **Iteration**: comprehensions and generators for transformation; `itertools`/`functools` before
  hand-written loops; `enumerate`/`zip(strict=True)` instead of index math.
- **Modules**: no import-time side effects (no I/O, no network, no config reads at import); an
  explicit `main()` behind `if __name__ == "__main__":`.

## 3. Security (read `references/security.md` for every review)

- **Injection**: parameterized queries only (SQLAlchemy `select()`/bound params, DB-API `%s`/`?`
  placeholders); never f-strings or `%` into SQL, shell, HTML, LDAP, or XPath. t-strings (3.14) are
  for libraries that escape them, not a sanitizer by themselves.
- **Commands**: `subprocess.run([...], check=True, timeout=...)` with an argument list; never
  `shell=True` with any external input; never `os.system`.
- **Deserialization**: never `pickle`, `marshal`, `shelve`, or `yaml.load` on untrusted data; use
  JSON + Pydantic, or `yaml.safe_load`. XML from outside goes through `defusedxml`.
- **Code execution**: no `eval`, `exec`, `compile`, or `__import__` on user input; `ast.literal_eval`
  only for literal parsing, with size limits.
- **Files and paths**: resolve and check containment (`path.resolve().is_relative_to(base)`) before
  opening user-supplied paths; safe archive extraction (`tarfile` `filter="data"`, zip member
  checks); create temp files with `tempfile`, never predictable names.
- **Secrets**: from environment or a secret manager via `pydantic-settings` with `SecretStr`; never
  in code, logs, exceptions, or `repr`; `secrets` module (not `random`) for tokens;
  `hmac.compare_digest` for comparisons.
- **Crypto**: never hand-rolled; `cryptography` for encryption, argon2/bcrypt (`argon2-cffi`) for
  passwords, `hashlib` SHA-256+ for integrity only; TLS verification always on.
- **Network**: timeouts on every call; SSRF guards (allow-list hosts/schemes, block private ranges)
  when fetching user-supplied URLs; size limits on request bodies and downloads.
- **Web**: authN at the edge, **authZ per object** in the service layer; CORS allow-list, not `*`
  with credentials; rate limits; security headers; no debug mode or tracebacks in production.
- **Supply chain**: locked, hashed dependencies (`uv.lock`, `uv sync --locked`); `pip-audit` or an
  equivalent scanner in CI; Dependabot/Renovate; pin GitHub Actions by SHA; trusted publishing for
  packages; review new dependencies before adding them.
- **LLM / AI code paths**: treat model output and retrieved documents as untrusted input; validate
  model JSON with Pydantic; never pass model output to `eval`, shell, SQL, or file paths unchecked.

## 4. Design and architecture

- **Package by feature** under a `src/` layout (`src/app/orders/...`). Keep internals private with a
  leading underscore and an explicit public API (`__all__` or re-exports in `__init__.py`).
- **Functional core, imperative shell**: pure domain logic with no I/O; adapters (DB, HTTP, queue)
  at the edges behind small `Protocol` interfaces you own.
- **Dependency injection by parameters**, not global singletons. FastAPI `Depends` at the web edge;
  plain constructor/function arguments elsewhere.
- **Configuration** in one `Settings(BaseSettings)` object loaded at startup, validated, passed down.
- **Enforce boundaries** with `import-linter` contracts or Ruff's banned-import rules in CI.
- Patterns and templates: `references/effective-python.md`; layout and boundaries: see "Project
  layout" in `references/tooling-production.md`.

## 5. Concurrency and performance

- **I/O-bound**: `asyncio` with `TaskGroup` and `asyncio.timeout()`; one async HTTP/DB client per
  app lifetime; never call blocking code in the event loop (use `asyncio.to_thread`).
- **Bound concurrency** with `asyncio.Semaphore` in front of rate-limited APIs and DB pools.
- **CPU-bound**: `ProcessPoolExecutor`, or `InterpreterPoolExecutor` (3.14) for isolated parallel
  work; the free-threaded build (`python3.14t`, officially supported since 3.14) only after checking
  that every C extension supports it.
- **multiprocessing on Linux defaults to `forkserver` since 3.14**: code must not rely on
  fork-inherited globals; pass state explicitly.
- **Shared mutable state** needs a `threading.Lock` (or redesign); the GIL never made compound
  operations atomic, and free-threading removes the illusion entirely.
- **Performance**: measure first (`python -m profiling.sampling` in 3.15, `cProfile`, py-spy, scalene).
  Fix algorithms, N+1 queries, and chatty network calls before micro-optimizing.

Details: `references/concurrency-performance.md`.

## 6. Web and APIs (FastAPI)

- Request and response **Pydantic models** for every endpoint; `response_model` so internal fields
  never leak; `Field` constraints (lengths, ranges, patterns) on every input.
- `Annotated[..., Depends(...)]` dependencies; a `lifespan` context manager for startup/shutdown
  (clients, pools); no work at import time.
- Errors as RFC 9457 problem details via exception handlers; correct status codes; paginate every
  collection; never return ORM objects directly.
- Sync DB drivers → sync `def` endpoints (run in a threadpool); async drivers → `async def`. Never
  block inside `async def`.
- Outbound HTTP via one `httpx.AsyncClient` with explicit `Timeout`, connection limits, and retries
  only for idempotent requests (with backoff and jitter).

Details: `references/web-api.md`.

## 7. Data access

- SQLAlchemy 2.1: `DeclarativeBase`, `Mapped[...]`/`mapped_column`, `select()` statements, a session
  per unit of work (`with Session(engine) as s, s.begin():`), `expire_on_commit=False` where
  objects outlive the session.
- Eager-load deliberately (`selectinload`, `joinedload`) to avoid N+1; paginate with keysets for big
  tables; never load unbounded result sets.
- Alembic owns the schema; migrations are reviewed, reversible where possible, and never edited
  after release.
- No ORM objects across layer boundaries; map to Pydantic/dataclasses at the edge.

Details: `references/data-access.md`.

## 8. Testing

- pytest 9 with plain `assert`; fixtures for setup; `@pytest.mark.parametrize` for tables of cases;
  names like `test_rejects_order_when_stock_is_insufficient`; Arrange-Act-Assert.
- **Property-based tests** (Hypothesis) for parsers, validators, serializers, and money math.
- Mock only at boundaries you own (`Protocol` fakes beat `mock.patch` deep in the code);
  `respx` for httpx; real databases via **testcontainers**, not SQLite stand-ins for Postgres.
- Deterministic tests: inject clocks and random seeds; no `time.sleep`; no order dependence;
  `pytest -p no:randomly` only when debugging.
- Security tests: one test per rejected input class (injection payload, path traversal, oversize
  body, unauthorized object access).
- Coverage as a guide (branch coverage in CI), not a target.

Details and copy-paste setups: `references/testing.md`.

## 9. Production readiness and toolchain

- **Tooling**: `uv` for env/lock/run; Ruff with a strict rule set (including `S` security, `B`
  bugbear, `UP` pyupgrade, `PT`, `ASYNC`, `DTZ`, `TRY`); a type checker in strict mode; pre-commit
  or CI gates on all of them plus `pip-audit`.
- **Logging**: `logging` or `structlog` with JSON output; `logger.info("x %s", y)` (lazy args) or
  structured fields; never log secrets or personal data; log an exception once, where handled
  (`logger.exception`).
- **Observability**: OpenTelemetry tracing and metrics; health and readiness endpoints; request IDs
  propagated.
- **Runtime**: timeouts on every outbound call; graceful shutdown on SIGTERM; containers as a
  non-root user with a slim base image and only runtime dependencies (`uv sync --no-dev --locked`).

Details: `references/tooling-production.md`.

## Review checklist

- **Security**: no injection sinks fed by input; no unsafe deserialization; no `shell=True`; secrets
  only from settings; authZ per object; timeouts and size limits; dependencies locked and scanned.
- **Correctness**: explicit `None` handling; `Decimal` for money; aware datetimes; `encoding=` on
  I/O; `zip(strict=True)`; no mutable defaults; exhaustive `match` over unions.
- **Types**: public API fully typed; no `Any` leaking from boundaries; type checker clean in strict
  mode; `Protocol` for interfaces.
- **Design**: small functions, feature packages, no import-time side effects, dependencies passed
  in, configuration in one validated settings object.
- **Async/concurrency**: no blocking calls in `async def`; `TaskGroup` + `timeout`; bounded
  concurrency; no shared mutable state without locks.
- **Data**: parameterized queries, no N+1, paginated reads, Alembic-owned schema.
- **Errors and logs**: specific exceptions, causes kept, no swallowed errors, no secrets in logs.
- **Tests**: behavior-named, deterministic, boundary fakes, real DB via testcontainers, one test per
  rejected-input class, Hypothesis where inputs are wide.
- **Tooling**: Ruff + type checker + tests + `pip-audit` in CI; lockfile committed.

## Red flags to always call out

- `eval`/`exec` on input; `pickle.loads`/`yaml.load`/`marshal` on untrusted data; `xml.etree` on
  external XML without `defusedxml`.
- `subprocess` with `shell=True` or `os.system`; f-string/`%`/`.format` SQL.
- `verify=False`, disabled TLS checks, `random` for tokens or passwords, MD5/SHA1 for security,
  hand-written crypto, hard-coded secrets, secrets in logs or exception messages.
- `tarfile.extractall()` without `filter="data"`; user-controlled paths opened without a
  containment check; `tempfile.mktemp`.
- Bare `except:`, `except Exception: pass`, `print` debugging left in, log-and-reraise everywhere.
- Mutable default arguments; `float` for money; naive `datetime.now()`/`utcnow()`; `open()` without
  `encoding=` in code that must run on 3.14 or older.
- Blocking I/O (`requests`, `time.sleep`, sync DB) inside `async def`; HTTP calls without timeouts;
  retries on non-idempotent requests; unbounded `gather` over user-sized lists.
- Global mutable state, import-time I/O, `from module import *`, circular imports.
- `Any` everywhere, `# type: ignore` without a code and reason, untyped public functions.
- Unpinned dependencies, no lockfile, `pip install` in production images, running as root.
- Tests that hit the network or real clock, depend on order, or use `time.sleep`.

## Version reference

**Python**

| Feature | Version | Status |
|---|---|---|
| `match`, `X \| Y` unions | 3.10 | Standard (3.10 itself is EOL) |
| `TaskGroup`, `timeout()`, `ExceptionGroup`, `tomllib`, `Self` | 3.11 | Standard |
| PEP 695 generics and `type` aliases, `override` | 3.12 | Standard |
| Free-threaded build (experimental), improved REPL | 3.13 | Experimental there |
| Deferred annotations, t-strings, `except A, B:`, `concurrent.interpreters`, `compression.zstd`, free-threading officially supported, `forkserver` default on Linux | 3.14 | Standard |
| `lazy import`, `frozendict`, `sentinel`, UTF-8 default, `profiling` package (Tachyon), `TypeForm`, TypedDict extra items | 3.15 | Standard |

**Libraries (Dec 2026)**

| Library | Current line | Note |
|---|---|---|
| Pydantic | 2.14 | v1 API gone from current FastAPI |
| FastAPI | 0.16x | requires Pydantic 2 |
| SQLAlchemy | 2.1 (2.0 still maintained) | 2.1 needs Python 3.11+ |
| pytest | 9.x | native `[tool.pytest]` TOML config, subtests |
| ty | 1.x | stable since Dec 2026 |

## Reference files

| File | Read when |
|---|---|
| `references/python-language.md` | choosing language features, typing, version gates, 3.14/3.15 specifics |
| `references/effective-python.md` | writing or reviewing any function, class, data model, error handling, I/O |
| `references/security.md` | **every review**, and any code touching input, files, subprocess, SQL, secrets, crypto, network, auth, dependencies, LLM output |
| `references/web-api.md` | FastAPI endpoints, Pydantic models, settings, httpx clients, auth |
| `references/data-access.md` | SQLAlchemy models, sessions, queries, transactions, Alembic |
| `references/concurrency-performance.md` | asyncio, threads, processes, interpreters, free-threading, profiling |
| `references/testing.md` | pytest setup, fixtures, Hypothesis, fakes, testcontainers, async tests |
| `references/tooling-production.md` | uv, Ruff, type checkers, project layout, CI, logging, observability, Docker |
