# How Reviews Work

## The pipeline

```
Bitbucket Cloud (workspace webhook: pullrequest:created, pullrequest:updated)
        │  POST + X-Hub-Signature (HMAC-SHA256)
        ▼
WebhookResource  →  WebhookGateway
  • verify signature (constant-time compare); 401 if bad, and the body is never parsed
  • parse the event into a ReviewRequest
  • enqueue and return 202 immediately
        ▼
ReviewQueue  (bounded, virtual threads, serialised per pull request)
        ▼
ReviewOrchestrator
  1. BitbucketClient  — PR metadata, diff, changed files at the source commit, repo rules
  2. DiffParser       — per-file hunks with exact new-side line numbers
  3. LanguageDetector — each file to its checklist
  4. ReviewPlanner    — what to review, and how much context fits
  5. ClaudeReviewer   — pass 1 "find": structured JSON findings per chunk
  6. FindingVerifier  — pass 2 "verify": try to disprove each one
  7. FindingRanker    — dedup, threshold, rank, cap
  8. CommentPublisher — inline comments + one summary (+ optional Code Insights)
  9. ReviewStore      — persist the record
```

The outcome is one of five cases: `Reviewed`, `SkippedIneligible`, `SkippedDuplicate`,
`Superseded`, `Failed`.

## Eligibility — skipped silently, logged at INFO with the reason

| Reason | When |
|---|---|
| `UNSUPPORTED_EVENT` | Not `pullrequest:created` or `pullrequest:updated` |
| `TITLE_ONLY_UPDATE` | A `pullrequest:updated` whose source commit has not changed |
| `DRAFT` | The pull request is a draft |
| `BOT_AUTHOR` | The pull request was opened by the reviewer bot itself |
| `SKIP_MARKER` | The title contains `[skip-review]` |
| `REPO_FILTER` | Not in the allowlist, or in the denylist |
| `NOTHING_TO_REVIEW` | Everything was excluded by the path globs |
| `BUDGET` | The monthly token budget is spent |
| `PR_NOT_OPEN` | The pull request is merged, declined or superseded |

Dedup is separate: a commit already reviewed produces `SkippedDuplicate`. `Force` on
[Review Pull Request](pages/review-pull-request.md) bypasses it.

## The two passes

**Pass 1 — find.** One call per file chunk. The model receives:

- the system prompt (role, untrusted-data rules, output schema, severity definitions)
- the repository's `CLAUDE.md` / `REVIEW.md`, if present — see [Repo Rules](pages/RepoRules.md)
- the checklist for that file's language — see [Language Profiles](pages/LanguageProfiles.md)
- the pull request title and description, clearly delimited as untrusted
- the diff hunks plus context: the whole file when it is under ~800 lines, otherwise the hunks with
  about 60 lines either side

The first three are sent as cacheable prompt blocks, so re-reviews and multi-file pull requests pay
for them once.

**Pass 2 — verify.** Each candidate goes back on its own with the relevant code and the instruction
to *try to disprove it*. Only `CONFIRMED` findings at or above Minimum Confidence survive. A verify
call that returns unparseable output **drops** the finding — unproven means unpublished.

## Malformed model output

Output that does not parse gets exactly **one** repair retry. If that also fails, the review is
`Failed` and nothing is posted. Raw model output never reaches a comment: either it parses into
typed records the renderer formats itself, or nothing is published.

## Anti-noise rules

- **Inline only on changed lines.** `DiffParser` produces the set of new-side lines this change
  added or modified. A finding anywhere else goes into the summary under *Findings not on a changed
  line*.
- **Fingerprints.** Every inline comment carries
  `<!-- ai-review:fp=<16 hex> -->`, a hash of path + normalised title + code snippet. Before
  posting, the live pull request is read and known fingerprints are skipped. The check reads the
  live pull request **as well as** the local store, and the live pull request wins — so a lost store
  costs an extra review, never a duplicate comment.
- **One summary.** Identified by `<!-- ai-review:summary -->` and updated with `PUT` on every
  re-review. Never a second one.
- **Caps.** Minimum severity, minimum confidence, Max Findings Per PR, applied in that order after
  dedup.

## What the summary contains

Reviewed commit hash · model · files reviewed and skipped · a findings table (severity,
`file:line`, title) · findings that could not be posted inline · anything truncated · and the line
*"Automated review — a human reviewer is still required."*

With nothing to report it says **No issues found** and posts no inline comments.

## Comment format

A severity badge, a one-line title, why it is a bug, the concrete failure scenario, and a suggested
fix (in a code block when short), then the confidence and category.

## Failure handling

- Any failure marks the review `Failed`, logs at ERROR with `repo`, `prId` and `commit` in the MDC,
  and **posts nothing partial** — publication only begins once every finding is final.
- Bitbucket `429`/`5xx` and Anthropic `429`/`529` back off with jitter, honour `Retry-After`, and
  retry up to five attempts.
- `401`/`403` fail fast with an actionable message and no retry.
- One INFO line per review: repo, PR, commit, findings found → verified → posted, cost, duration.

## Supersession

A newer commit on the same pull request marks any in-flight review for that pull request as
superseded. The older review checks at each stage boundary and abandons before spending more money
or posting onto lines that have moved.
