# Overview

**Bitbucket AI PR Reviewer** watches a Bitbucket Cloud workspace through a single workspace-level
webhook and reviews every pull request that is opened or updated, using Claude.

## What it does

1. Bitbucket delivers `pullrequest:created` / `pullrequest:updated` to this extension's
   `/webhook` endpoint, signed with HMAC-SHA256.
2. The signature is verified, the event is parsed, and the work is queued. The endpoint answers
   `202` immediately — Bitbucket gives roughly ten seconds before it considers a delivery failed.
3. The review runs on a virtual thread: fetch the pull request, the diff and the changed files; ask
   Claude for findings; ask Claude again to disprove each one; rank what survives; post.

Details: [How Reviews Work](pages/HowReviewsWork.md).

## What it does **not** do

- **It never approves, merges, or declines a pull request.** There is no code path that can — see
  [Security](pages/Security.md).
- It does not review style, naming, or formatting, unless a repository's own rules file makes it a
  rule. See [Repo Rules](pages/RepoRules.md).
- It does not run or evaluate anything from the pull request.
- It does not comment on lines your change did not touch; such findings go in the summary.

## Where things show up

| Surface | What it shows |
|---|---|
| The pull request | Inline comments on changed lines, plus one summary comment |
| **Reviews** tab | Recent reviews, month-to-date spend against budget, findings and skip breakdowns |
| **Bitbucket Audit** tab | Per-catalog-request triggered / success / failure from the Atlassian SDK |
| Catalog requests | [Get Review](pages/get-review.md), [List Recent Reviews](pages/list-recent-reviews.md), [Get Review Metrics](pages/get-review-metrics.md) |

## Requirements

- A Bitbucket Cloud bot account with an **API token** (not an app password) carrying
  `pullrequest:write`, `repository:read` and `webhook`.
- An Anthropic API key.
- A publicly reachable HTTPS URL for the webhook endpoint.

## Scope of a review

Only files that survive the path-exclusion globs and the Max Diff Lines budget are reviewed. Binary
files, deletions and mode-only changes carry no reviewable new-side content and are skipped. When
the change is larger than the budget, the highest-risk files are reviewed and the summary says so
explicitly rather than quietly reviewing half the change.
