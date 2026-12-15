# Language Profiles

A profile is a focused checklist of things that cause **real bugs**. Style is out of scope unless a
repository's own rules make it a rule — see [Repo Rules](pages/RepoRules.md).

Each profile is a plain Markdown file in the jar under `review-profiles/`, so tuning what the
reviewer looks for does not require a code change.

## The profiles

| Profile | File | Patterns | Covers |
|---|---|---|---|
| Java | `java.md` | `*.java` | null handling, `Optional` misuse, resource leaks, exception swallowing, concurrency, virtual-thread pinning, `equals`/`hashCode`, stream misuse, SQL injection, sensitive data in logs, Infinispan/Artemis client misuse, transaction boundaries |
| TypeScript / Angular | `typescript-angular.md` | `*.ts`, `*.html` | RxJS subscription leaks, missing `takeUntil` / `async` pipe, change-detection pitfalls, `any` in public APIs, unsafe `innerHTML`, unhandled rejections, wrong lifecycle hooks |
| JavaScript / Node | `javascript-node.md` | `*.js`, `*.mjs`, `*.cjs` | async error handling, unvalidated input, path traversal, prototype pollution, command injection |
| Python | `python.md` | `*.py` | mutable default args, broad `except`, resource handling, injection, typing at boundaries |
| Gradle (Groovy) | `gradle.md` | `*.gradle` | dependency scope mistakes, unpinned/dynamic versions, duplicate or conflicting deps |
| Dockerfile | `dockerfile.md` | `Dockerfile*` | base image pinning, running as root, secrets in layers, cache-busting order |
| SQL / migrations | `sql.md` | `*.sql` | destructive migrations, missing index on a new FK, locking on large tables, non-reversible changes |
| YAML / config | `yaml-config.md` | `*.yml`, `*.yaml`, `*.properties`, `*.json` | committed secrets, wrong environment values, broken pipeline syntax |
| Generic fallback | `generic.md` | everything else | correctness and security only |

The first matching profile wins, in the order above. Every pattern matches at any depth **and** at
the repository root, so a top-level `build.gradle` or `Dockerfile` gets its own profile rather than
the generic one.

## Editing a profile

1. Open `src/main/resources/review-profiles/<id>.md`.
2. Edit the bullet list. Keep each entry concrete — name the failure, not the preference. "An empty
   `catch` that hides a real failure" earns its place; "prefer descriptive variable names" does not.
3. Rebuild and redeploy the jar.

The checklist text is sent verbatim as a cacheable system block, so a longer checklist costs very
little after the first call of a review.

## Adding a profile

1. Add `src/main/resources/review-profiles/<id>.md`.
2. Add one `ProfileSpec` entry to `LanguageDetector.SPECS`, above the generic fallback, with the
   bare glob patterns (for example `expand("*.kt")`).
3. Add a row to the table above.

`LanguageDetector` fails fast at construction if a declared profile has no resource file, so a
missing file surfaces at startup rather than halfway through a review.

## Writing a good checklist entry

- **Name the defect, not the style.** "A `Closeable` opened outside try-with-resources" is checkable;
  "use try-with-resources" is a preference.
- **Say what goes wrong.** Entries that describe the failure give the model something to put in
  `failure_scenario`, which is what the verify pass then tests.
- **Leave out what a compiler or linter already catches.** Those findings are noise here.
