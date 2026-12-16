# Concurrency and performance

## Choosing a model

| Workload | Use |
|---|---|
| Many network/DB waits | `asyncio` (or threads for sync libraries) |
| Blocking library inside async code | `await asyncio.to_thread(fn, ...)` |
| CPU-bound, independent tasks | `ProcessPoolExecutor`; `InterpreterPoolExecutor` (3.14) when extensions support it |
| CPU-bound with shared memory, C-heavy | free-threaded build (`python3.14t`) only after checking all extensions |
| Simple parallel I/O in sync code | `ThreadPoolExecutor` with bounded `max_workers` |

## asyncio essentials

```python
import asyncio

async def fetch_all(client, urls: list[str], *, limit: int = 10) -> list[dict]:
    semaphore = asyncio.Semaphore(limit)
    results: dict[int, dict] = {}

    async def one(i: int, url: str) -> None:
        async with semaphore:
            async with asyncio.timeout(15):
                response = await client.get(url)
                response.raise_for_status()
                results[i] = response.json()

    async with asyncio.TaskGroup() as tg:
        for i, url in enumerate(urls):
            tg.create_task(one(i, url))
    return [results[i] for i in range(len(urls))]
```

- `asyncio.run(main())` is the only entry point; no manual loop management in app code.
- `TaskGroup` over bare `gather`: a failure cancels siblings and raises an `ExceptionGroup`.
- `asyncio.timeout()` around every external await.
- Bound fan-out with a `Semaphore`; never `gather` over an unbounded, user-sized list.
- Keep references to background tasks (a set) or they may be garbage-collected; better, use a
  `TaskGroup` owned by the app lifespan.
- Never block the loop: no `time.sleep`, `requests`, sync DB drivers, or heavy CPU in `async def`.
  Use `asyncio.to_thread` or a process pool.
- Cancellation is normal: don't swallow `asyncio.CancelledError`; clean up in `finally` and re-raise.
- Debug stuck programs: `python -m asyncio ps PID` / `pstree PID` (3.14).
- Ruff `ASYNC` rules catch common blocking calls.

## Threads

- Protect shared mutable state with `threading.Lock`; prefer queues (`queue.Queue`) and immutable
  messages.
- The GIL never made `x += 1` on shared state safe; under the free-threaded build, data races show
  up as real corruption. Design for explicit synchronization.
- Thread-local caches: `threading.local` is per-thread; with executors that is per worker, not per
  request. Use `contextvars.ContextVar` for request-scoped context (works with asyncio too).

## Processes

- Since 3.14 the default start method on Linux is `forkserver` (macOS and Windows: `spawn`). Code
  must not depend on globals inherited through `fork`; pass everything the worker needs as
  arguments, and keep the worker function importable at module level.
- Send small arguments; large data via shared memory, files, or memory-mapped arrays.
- Always use the executor as a context manager so workers shut down.

## Subinterpreters (3.14)

`concurrent.interpreters` and `concurrent.futures.InterpreterPoolExecutor` give isolated
interpreters in one process with true parallelism. Limitations: higher memory per interpreter,
limited data sharing, and many third-party extensions don't support them yet. Use for pure-Python
or stdlib-only CPU work; measure against `ProcessPoolExecutor`.

## Free-threaded Python

Officially supported since 3.14 (separate `t` build). Before adopting: confirm every C extension
publishes free-threaded wheels, run the test suite under it, and benchmark (single-thread speed is
slightly lower). Libraries: document thread-safety of public objects.

## Performance workflow

1. Define the target (latency p95, throughput, memory).
2. Measure in production-like conditions:
   - 3.15: `python -m profiling.sampling` (Tachyon) — low-overhead sampling; attach to a PID or run a
     script; modes `wall`, `cpu`, `gil`; flame graph output.
   - `cProfile` / `profiling.tracing` for deterministic call counts.
   - py-spy (attach without restart), scalene (CPU + memory), `tracemalloc` for allocations.
3. Fix the biggest cost first: algorithmic complexity, N+1 queries, missing indexes, chatty network
   calls, serialization of huge payloads.
4. Then micro-level: avoid repeated attribute lookups in hot loops, use built-ins and comprehensions,
   `functools.cache` for pure functions, `__slots__`, `array`/NumPy for numeric bulk work.
5. Re-measure; keep a benchmark (pytest-benchmark or pyperf) for hot paths.

Startup time (CLIs, serverless): `python -X importtime`, then `lazy import` (3.15) or deferred
imports for heavy modules.
