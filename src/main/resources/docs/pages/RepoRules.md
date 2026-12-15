# Repo Rules

A repository can steer its own reviews by committing a `CLAUDE.md` or a `REVIEW.md` at the root of
its **destination branch** (the branch the pull request targets, usually `main`).

Both files are read before every review. A 404 is the normal case and costs nothing.

## How the rules are used

The rules are passed to the model as **trusted configuration**, in a separate block from the pull
request content — which is always marked untrusted. A violation of a stated rule is a finding with
category `project-rule`.

This is also the only way to bring style into scope. By default the reviewer ignores formatting and
naming; a rule makes a specific convention reportable.

Because the rules block is static per repository, it is sent as a cacheable prompt block.

## Writing rules that work

- **Be specific and checkable.** "Never use `java.util.Date` in new code" is a rule. "Write clean
  code" is not.
- **Say what to do instead.** The model puts your alternative into `suggested_fix`.
- **Keep it short.** A page of rules competes with the language checklist for the model's attention.
  Ten sharp rules beat fifty vague ones.
- **Do not put secrets in it.** The file is sent to Anthropic.

## Example — a Java service repository

```markdown
# Review rules for global-services

## Hard rules
- Never use `java.util.Date` or `Calendar`. Use `java.time`.
- Every public API method validates its arguments and throws `IllegalArgumentException` with the
  offending field name. A silent null return is a defect.
- No `synchronized` around blocking I/O. We run on virtual threads; use `ReentrantLock`.
- All outbound HTTP goes through `RestClientProvider`. A bare `HttpClient` in business logic is a
  defect.
- Infinispan caches are obtained from `CacheRegistry`, never constructed per call.

## Conventions
- Catalog-request inputs are typed `@Field` parameters. A bare `Map` parameter is a defect.
- A new table migration must add an index on every new foreign key in the same migration.
```

## Example — an Angular repository

```markdown
# Review rules for webmono

## Hard rules
- Every component subscription is torn down: `takeUntilDestroyed()`, `takeUntil(destroy$)`, or the
  `async` pipe. A bare `.subscribe()` in a component is a defect.
- No `any` on an `@Input`, an `@Output`, or an exported service method.
- No `innerHTML` binding to anything derived from user input.
- All components are `ChangeDetectionStrategy.OnPush`. Mutating a bound object in place is a defect.

## Conventions
- Feature state lives in a service, not in a component field.
- Templates call no functions; bind to a field or a pipe instead.
```

## Precedence

Both files are included if both exist, `CLAUDE.md` first. Repository rules sit alongside the
language checklist rather than replacing it — you narrow the review by editing the profile, not by
writing a rules file. See [Language Profiles](pages/LanguageProfiles.md).
