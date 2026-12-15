### Java checklist

Look for defects that actually break at runtime. Ignore formatting and naming.

- **Null handling** — a dereference of a value that a reachable path can leave null; a method
  documented or annotated as nullable whose result is used unguarded.
- **`Optional` misuse** — `get()` without `isPresent()`, `Optional` as a field or parameter,
  `orElse` evaluating an expensive or side-effecting expression eagerly.
- **Resource leaks** — a `Closeable`/`AutoCloseable` (stream, reader, `HttpClient` response body,
  JDBC `Connection`/`Statement`/`ResultSet`, `ExecutorService`) opened outside try-with-resources, or
  closed only on the happy path.
- **Exception swallowing** — an empty `catch`, a `catch` that only logs when the caller needed to
  know, a caught `InterruptedException` that does not restore the interrupt flag, or a `catch` that
  loses the original cause.
- **Concurrency** — shared mutable state without synchronisation or a concurrent collection;
  check-then-act races; a non-atomic compound operation on an `Atomic*`; a `HashMap` mutated from
  several threads.
- **Virtual-thread pinning** — a `synchronized` block that performs blocking I/O or otherwise parks
  while holding the monitor. On a virtual thread this pins the carrier; a `ReentrantLock` is the fix.
- **`equals`/`hashCode`** — one overridden without the other, a mutable field used in either, or a
  type used as a map key without both.
- **Stream misuse** — a stream consumed twice, a side effect inside `map`, an unbounded `parallel()`,
  `Collectors.toMap` with duplicate keys (which throws), or an infinite stream without a limit.
- **SQL injection** — a query assembled by string concatenation with caller-supplied input instead of
  a prepared statement with bound parameters.
- **Sensitive data in logs** — a token, password, key, full request header, or personal data passed
  to a logger or an exception message.
- **Infinispan / Artemis client misuse** — a cache or session/connection created per call instead of
  reused; a missing `close()` on a JMS session or consumer; an unbounded cache with no eviction or
  expiry; a blocking call made on a listener callback thread.
- **Transaction boundaries** — work that must be atomic split across two transactions; an external
  call (HTTP, message send) made inside a transaction that can roll back after it; a transaction left
  open on an error path.
