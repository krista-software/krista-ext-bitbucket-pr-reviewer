### Python checklist

- **Mutable default arguments** — `def f(x=[])` / `={}` / `=set()`; the default is created once and
  shared across every call.
- **Broad `except`** — a bare `except:` or `except Exception` that hides a real failure, swallows
  `KeyboardInterrupt`/`SystemExit`, or continues with an object left in a half-built state.
- **Resource handling** — a file, socket, lock, or database connection opened without a `with` block
  or a `try/finally`; a generator holding a resource open past its last use.
- **Injection** — an SQL query built with `%`/f-string interpolation instead of bound parameters;
  `subprocess` with `shell=True` and interpolated input; `eval`/`exec`/`pickle.loads` on untrusted
  data.
- **Typing at boundaries** — a public function, API handler, or module-level export with no
  annotations, or one whose annotation contradicts what it actually returns (e.g. declared non-
  optional but returns `None` on a reachable path).
- **Concurrency** — shared state mutated from several threads without a lock; `asyncio` code calling
  a blocking function without `run_in_executor`.
