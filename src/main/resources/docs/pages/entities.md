# Entities

Four entities. They are named provider-agnostically, so another Git provider's reviewer in the same
domain can reuse them rather than inventing parallel types.

## Code Review

One AI review of one pull request at one commit. Primary key `Key`.

| Field | Type |
|---|---|
| Key | Text — `repository#pullRequestId#commit` |
| Repository | Text |
| Pull Request Id | Number |
| Pull Request Url | Text |
| Pull Request Title | Text |
| Commit Hash | Text |
| Destination Branch | Text |
| Status | Text — `REVIEWED`, `SKIPPED_INELIGIBLE`, `SKIPPED_DUPLICATE`, `SUPERSEDED`, `FAILED` |
| Skip Reason | Text |
| Failure Reason | Text |
| Model | Text |
| Review Mode | Text |
| Files Reviewed / Files Skipped | Number |
| Truncated | Boolean — the change exceeded Max Diff Lines |
| Findings Found / Verified / Posted | Number — the funnel through both passes |
| Findings | Multi-field, see below |
| Summary Comment Id | Number |
| Posted Comment Ids | [ Text ] |
| Input / Output / Cache Read / Cache Write Tokens | Number |
| Cost USD | Number |
| Duration Ms | Number |
| Started At / Completed At | Date |

### Findings

A multi-field list, not a nested entity — a Krista `@Entity` field cannot reference another
`@Entity`.

| Key | Type |
|---|---|
| Path | Text |
| Line | Number — new-side line, `0` when not anchored |
| Severity | Text — `CRITICAL` / `HIGH` / `MEDIUM` / `LOW` |
| Category | Text |
| Title | Text (≤ 80 chars) |
| Explanation | Paragraph |
| FailureScenario | Paragraph |
| SuggestedFix | Paragraph |
| Confidence | Number (0.0–1.0, after verification) |
| Fingerprint | Text — the dedup key embedded in the comment |
| Posted | Boolean — posted inline |
| CommentId | Number |

## Code Review Metrics

Aggregates for a window. Primary key `Window`.

| Field | Type |
|---|---|
| Window | Text — `since=<millis>;repo=<slug or all>` |
| Since | Date |
| Repository | Text |
| Pull Requests Reviewed | Number |
| Reviews Succeeded / Failed / Skipped | Number |
| Findings Total | Number |
| Findings By Severity | [ { Severity: Text, Count: Number } ] |
| Findings By Category | [ { Category: Text, Count: Number } ] |
| Findings By Language | [ { Language: Text, Count: Number } ] |
| Skipped By Reason | [ { Reason: Text, Count: Number } ] |
| Comments Posted / Resolved / Open | Number |
| Resolved Rate Percent | Number |
| Resolved Rate Available | Boolean — `false` when Bitbucket was unreachable |
| Total Cost USD / Month To Date Cost USD | Number |
| Monthly Budget USD / Budget Remaining USD | Number |
| Total Input / Output Tokens | Number |

## Webhook Registration

A workspace-level webhook subscription. Primary key `Uuid`. The shared secret is deliberately not a
field — it is written to Bitbucket and never read back.

| Field | Type |
|---|---|
| Uuid | Text |
| Url | Text |
| Description | Text |
| Active | Boolean |
| Subject Type | Text — `workspace` |
| Workspace | Text |
| Events | [ Text ] |
| Created At | Date |

## Code Review Connection Health

Per-side connectivity. Primary key `Bitbucket Workspace`.

| Field | Type |
|---|---|
| Bitbucket Reachable | Boolean |
| Bitbucket Workspace | Text |
| Bitbucket Message | Text |
| Anthropic Reachable | Boolean |
| Anthropic Model | Text |
| Anthropic Message | Text |
| Review Mode | Text |
| Checked At | Date |

## Persistence

`Code Review` records are persisted under the key `repository#pullRequestId#commit` and retained
**90 days**, purged on write. The other three are computed per call and not stored.
