# Configuration

All fields below are on the **Setup** tab. The Bitbucket bot credentials are **not** here — they
live on the [Authentication](pages/Authentication.md) tab.

## Connection

| Field | Type | Default | Notes |
|---|---|---|---|
| Bitbucket Workspace | Text, required | `syncappinc` | The workspace whose pull requests are reviewed. |
| Webhook Secret | Text, secured, required | — | The HMAC-SHA256 shared secret. Generate a long random string; put the same value here and on the webhook. With this blank **every inbound delivery is rejected**. |
| Anthropic API Key | Text, secured, required | — | Used for both review passes. |
| Model | Text, required | `claude-opus-5-5` | `claude-sonnet-5-5` is also supported, for cost. |

## Review behaviour

| Field | Type | Default | Notes |
|---|---|---|---|
| Review Mode | Picklist, required | `DRY_RUN` | `DRY_RUN` reviews and stores but posts nothing. `COMMENT` posts inline comments and the summary. `COMMENT_AND_INSIGHTS` also publishes a Code Insights report and annotations. |
| Minimum Severity To Post | Picklist | `MEDIUM` | `CRITICAL` / `HIGH` / `MEDIUM` / `LOW`. Anything below the floor is dropped. |
| Minimum Confidence | Number | `0.7` | 0.0–1.0. A finding confirmed below this is dropped. |
| Max Findings Per PR | Number | `10` | Hard cap after ranking by severity then confidence. |
| Max Diff Lines | Number | `3000` | Above this only the highest-risk files are reviewed, and the summary says so. |

## Scope

| Field | Type | Default | Notes |
|---|---|---|---|
| Repository Allowlist | Text | empty | Comma-separated slugs. **Empty means every repository.** Use this for the pilot. |
| Repository Denylist | Text | empty | Comma-separated slugs. The denylist always beats the allowlist. |
| Excluded Path Globs | Text | see below | Comma-separated globs. Invalid syntax is rejected when you save. |

Default excluded globs:

```
**/package-lock.json, **/yarn.lock, **/*.min.js, **/generated/**, **/build/**, **/dist/**,
**/*.svg, **/*.snap
```

A pattern is matched at any depth and also at the repository root, so `**/*.gradle` style entries
catch a root-level `build.gradle` too.

## Budget and pricing

| Field | Type | Default | Notes |
|---|---|---|---|
| Monthly Token Budget (USD) | Number | `0` | Hard stop. Once month-to-date spend reaches it, reviews are skipped with reason `BUDGET` and one WARN is logged per day. `0` disables the cap. |
| Opus Input / Output / Cache Write / Cache Read USD Per MTok | Number | `0` | Rates for `claude-opus-5-5`. |
| Sonnet Input / Output / Cache Write / Cache Read USD Per MTok | Number | `0` | Rates for `claude-sonnet-5-5`. |

> **The eight rate fields default to `0`, and you must fill them in.**
>
> This extension deliberately ships no built-in price list: a hard-coded rate silently goes stale
> the moment published pricing changes, and a stale rate makes the budget hard stop wrong in a way
> nobody notices. While every rate is `0`, each review is costed at `$0.00`, so **the Monthly Token
> Budget can never trip**. Saving a budget with no rates behind it logs a WARN saying exactly that.
>
> Take the current per-million-token prices for your models from Anthropic's pricing page and enter
> them. Month-to-date spend is recomputed from stored records, so correcting a rate immediately
> corrects the figures on the Reviews tab.

## Validation

`VALIDATE_ATTRIBUTES` checks required fields, numeric ranges (confidence 0.0–1.0, positive caps) and
compiles every glob. Problems are reported **all at once**, so you fix them in one pass.

## Changing configuration

`INVOKER_UPDATED` rebuilds the clients and filters in place — no restart. A review already in flight
keeps the configuration it started with.
