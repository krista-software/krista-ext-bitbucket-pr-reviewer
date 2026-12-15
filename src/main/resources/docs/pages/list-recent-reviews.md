# List Recent Reviews

**Area:** Code Review · **Type:** QUERY_SYSTEM

Lists stored reviews started on or after a date, newest first. Reads the local store only.

## Inputs

| Name | Type | Required | Notes |
|---|---|---|---|
| Since | Date | Yes | Only reviews started at or after this instant. |
| Repository Slug | Text | No | Narrows to one repository. Blank means every repository. |

## Outputs

| Name | Type | Notes |
|---|---|---|
| Reviews | [ Entity(Code Review) ] | Newest first |
| Count | Number | Size of the list |

## Behaviour

- Includes every outcome, not only successes: skipped and failed reviews appear with their
  `Status` and `Skip Reason`, which is what makes this useful for diagnosing "why was my pull
  request not reviewed".
- An empty result is a success with `Count = 0`, not an error.
- Limited by the 90-day retention window.

## See also

- [Get Review Metrics](pages/get-review-metrics.md) for aggregates rather than rows
- [Metrics](pages/Metrics.md) for what the figures mean
