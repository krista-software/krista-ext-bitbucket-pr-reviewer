# Get Review Metrics

**Area:** Code Review · **Type:** QUERY_SYSTEM

Aggregates stored reviews for a window and adds the live resolved-comment rate from Bitbucket.

## Inputs

| Name | Type | Required | Notes |
|---|---|---|---|
| Since | Date | Yes | Start of the window. |

## Outputs

| Name | Type |
|---|---|
| Metrics | Entity(Code Review Metrics) |

The entity carries review counts, findings broken down by severity, category and language, skip
counts by reason, comments posted/resolved/open, the resolved rate, spend against budget, and token
totals. Field list: [Entities](pages/entities.md). What each figure means and how to read it:
[Metrics](pages/Metrics.md).

## Behaviour

- Everything except the resolved rate comes from the local store.
- The resolved rate is read **live** from Bitbucket, counting only comments that carry an
  `ai-review:fp` marker, so human discussion does not affect it.
- If Bitbucket cannot be reached, `Resolved Rate Available` is `false` and the percentage is `0`.
  Every other figure is still returned.
- Reading the resolved rate fetches comments for each reviewed pull request in the window, so a
  very wide `Since` is slow. A month is a sensible maximum for routine use.

## Reading the result

| Signal | What it suggests |
|---|---|
| Resolved rate above ~60% | The reviewer is earning its place; widen the allowlist |
| Resolved rate low, findings high | Too noisy — raise Minimum Severity or Minimum Confidence, or tighten the profiles |
| Many `NOTHING_TO_REVIEW` skips | The exclusion globs may be too broad |
| Many `BUDGET` skips | Raise the budget, or switch to `claude-sonnet-5-5` |
