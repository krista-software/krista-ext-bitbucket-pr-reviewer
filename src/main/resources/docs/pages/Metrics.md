# Metrics

Two surfaces show the same figures: the read-only **Reviews** tab, and the
[Get Review Metrics](pages/get-review-metrics.md) catalog request.

## What is measured

| Figure | Meaning |
|---|---|
| Pull Requests Reviewed | Distinct pull requests with at least one completed review in the window |
| Reviews Succeeded / Failed / Skipped | Outcome counts |
| Findings Total | Verified findings across the window |
| Findings By Severity | `CRITICAL` / `HIGH` / `MEDIUM` / `LOW` |
| Findings By Category | `correctness`, `security`, `concurrency`, `resource-leak`, `error-handling`, `performance`, `api-contract`, `test-gap`, `project-rule` |
| Findings By Language | Grouped by the profile that matched the file |
| Skipped By Reason | `DRAFT`, `BOT_AUTHOR`, `SKIP_MARKER`, `REPO_FILTER`, `TITLE_ONLY_UPDATE`, `NOTHING_TO_REVIEW`, `BUDGET`, `PR_NOT_OPEN`, `UNSUPPORTED_EVENT` |
| Comments Posted / Resolved / Open | AI comments on the pull requests in the window |
| Resolved Rate Percent | Resolved ÷ posted — the precision proxy |
| Total Cost USD | Sum of per-review cost in the window |
| Month To Date Cost USD | Calendar month to date, UTC |
| Monthly Budget USD / Budget Remaining USD | The configured cap and what is left |
| Total Input / Output Tokens | Across both passes |

## The resolved-comment rate

This is the one number worth steering by, and the only one not computed from the store: whether a
human resolved an AI comment is state that lives on the pull request. It is read live from
Bitbucket.

Only comments carrying an `ai-review:fp` marker are counted, so human discussion never moves the
number.

**Read it as a precision proxy.** A resolved comment usually means someone agreed it was worth
acting on; a comment left open usually means it was not. Treat roughly **60%** as the bar for
widening the rollout — see the [Rollout Plan](pages/RolloutPlan.md).

Caveats worth keeping in mind:

- Teams that do not habitually resolve comments will show a low rate regardless of quality.
- A comment can be resolved by dismissing it, not only by fixing it.
- Computing it reads every relevant pull request's comments, so a very wide window is slow.

If Bitbucket cannot be reached, `Resolved Rate Available` comes back **false** and the percentage
is reported as `0` — distinguishing "we could not measure" from "nobody resolved anything". Every
other figure still comes back from the store.

## Cost

Cost is `tokens ÷ 1,000,000 × rate`, summed over input, output, cache-write and cache-read, using
the rate fields for the configured model.

> **Every rate defaults to `0`, so until you fill them in, every review costs `$0.00` and the
> Monthly Token Budget can never trip.** This is deliberate — see
> [Configuration](pages/ExtensionConfiguration.md). Correcting a rate immediately corrects the
> historical figures, because spend is recomputed from stored token counts rather than from a
> running total.

## The budget hard stop

When month-to-date spend reaches the budget, reviews are skipped with reason `BUDGET`, no model
call is made, and one WARN is logged per day. The window is the calendar month in UTC, and it is
recomputed from the store, so restarting the extension does not reset it.

## Retention

Review records are retained **90 days** and purged on write. Metrics and
[List Recent Reviews](pages/list-recent-reviews.md) only see that window.
