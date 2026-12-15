# Get Review

**Area:** Code Review · **Type:** QUERY_SYSTEM

Returns the most recent stored review for a pull request. Reads the local store only — no Bitbucket
or Anthropic call, so it is cheap and safe to poll.

## Inputs

| Name | Type | Required | Notes |
|---|---|---|---|
| Repository Slug | Text | Yes | Repository name only. |
| Pull Request Id | Number | Yes | The pull request number. |

## Outputs

| Name | Type | Notes |
|---|---|---|
| Review | Entity(Code Review) | Absent when nothing is stored |
| Found | Boolean | `false` when the pull request has no retained review |

## Behaviour

- Returns the newest record by start time when a pull request has been reviewed at several commits.
- A pull request never reviewed, or whose records have aged past the 90-day retention window,
  returns `Found = false` rather than an error.
- The record includes every verified finding with its severity, category, explanation, failure
  scenario, suggested fix, confidence, fingerprint and posted comment id — see
  [Entities](pages/entities.md).

## See also

- [List Recent Reviews](pages/list-recent-reviews.md) for several pull requests at once
- [Review Pull Request](pages/review-pull-request.md) to produce a fresh record
