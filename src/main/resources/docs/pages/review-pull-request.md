# Review Pull Request

**Area:** Code Review · **Type:** CHANGE_SYSTEM

Reviews a pull request now, through exactly the same pipeline the webhook uses. Use it to re-run a
review after changing a setting, to review a pull request that predates the webhook, or to retry
one that failed.

> It never approves, merges or declines. It only comments — and in `DRY_RUN` it does not even do
> that. See [Security](pages/Security.md).

## Inputs

| Name | Type | Required | Notes |
|---|---|---|---|
| Repository Slug | Text | Yes | Repository name only, not `workspace/repo`. The workspace comes from the Setup tab. |
| Pull Request Id | Number | Yes | The pull request number. |
| Force | Boolean | No | Ignore the duplicate check and review this commit again. |

## Outputs

| Name | Type | Notes |
|---|---|---|
| Review | Entity(Code Review) | The stored record — see [Entities](pages/entities.md) |
| Status | Text | `REVIEWED`, `SKIPPED_INELIGIBLE`, `SKIPPED_DUPLICATE`, `SUPERSEDED` or `FAILED` |
| Findings Posted | Number | Inline comments actually posted (always `0` in `DRY_RUN`) |
| Cost USD | Number | Cost of this review, `0.00` until the rate fields are filled in |

## Behaviour

- Runs synchronously, unlike the webhook path, so the caller gets the finished outcome.
- Every eligibility filter still applies. A draft, a bot-authored pull request or a denylisted
  repository returns `SKIPPED_INELIGIBLE` with the reason on the record.
- Without `Force`, a commit already reviewed returns `SKIPPED_DUPLICATE` and posts nothing.
- A failure returns a FAILURE response and posts nothing partial.

## Typical uses

| Situation | What to do |
|---|---|
| Tuned a profile and want to re-review | `Force = true` |
| A review failed on an Anthropic outage | Run it again; `Force` not needed if the record is `FAILED` |
| Checking a setting change before enabling `COMMENT` | Set `DRY_RUN`, run, then read [Get Review](pages/get-review.md) |

## Errors

| Message | Cause |
|---|---|
| `Repository Slug is required.` | Blank input |
| `Pull Request Id must be a positive number.` | Zero or negative |
| `Bitbucket rejected the request with HTTP 401…` | Credentials — see [Authentication](pages/Authentication.md) |
| `Review failed: Malformed model output…` | The model returned unparseable JSON twice; nothing was posted |
