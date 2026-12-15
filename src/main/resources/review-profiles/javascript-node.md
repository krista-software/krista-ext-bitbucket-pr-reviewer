### JavaScript / Node checklist

- **Async error handling** — an `await` with no try/catch on a path that can reject; a promise created
  and never awaited or caught; an `async` function passed where a callback is expected; an error
  swallowed by an empty `.catch()`.
- **Unvalidated input** — a request body, query parameter, or header used directly in a query, a file
  path, a shell command, or a redirect without validation or escaping.
- **Path traversal** — a user-supplied segment joined into a filesystem path without normalising and
  confirming the result stays inside the intended root.
- **Prototype pollution** — a recursive merge, `Object.assign` into a shared object, or a bracket
  assignment from user-controlled keys without rejecting `__proto__`, `constructor`, and `prototype`.
- **Command injection** — `child_process.exec` with an interpolated string instead of `execFile`/
  `spawn` with an argument array.
- **Resource handling** — a file handle, socket, or stream opened without a matching close on every
  path; an unbounded concurrent fan-out over an incoming array.
