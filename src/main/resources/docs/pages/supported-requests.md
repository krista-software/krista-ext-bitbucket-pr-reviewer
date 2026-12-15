# Supported Requests

Six catalog requests across three areas.

## Setup

| Request | Type | Inputs | Output |
|---|---|---|---|
| [Check System Health](pages/check-system-health.md) | QUERY_SYSTEM | — | Entity(Code Review Connection Health) + Healthy + Message |

## Code Review

| Request | Type | Inputs | Output |
|---|---|---|---|
| [Review Pull Request](pages/review-pull-request.md) | CHANGE_SYSTEM | Repository Slug, Pull Request Id, Force | Entity(Code Review) + Status + Findings Posted + Cost USD |
| [Get Review](pages/get-review.md) | QUERY_SYSTEM | Repository Slug, Pull Request Id | Entity(Code Review) + Found |
| [List Recent Reviews](pages/list-recent-reviews.md) | QUERY_SYSTEM | Since, Repository Slug (optional) | [ Entity(Code Review) ] + Count |
| [Get Review Metrics](pages/get-review-metrics.md) | QUERY_SYSTEM | Since | Entity(Code Review Metrics) |

## Webhook Administration

| Request | Type | Inputs | Output |
|---|---|---|---|
| [Register Workspace Webhook](pages/register-workspace-webhook.md) | CHANGE_SYSTEM | Callback URL | Entity(Webhook Registration) + Was Updated |

## Which ones reach out

| Request | Bitbucket | Anthropic |
|---|---|---|
| Check System Health | yes | yes |
| Review Pull Request | yes | yes |
| Get Review | no | no |
| List Recent Reviews | no | no |
| Get Review Metrics | yes (comment state only) | no |
| Register Workspace Webhook | yes | no |

The three read-only requests that touch nothing external are safe to call freely.

## Not catalog requests

Most of the work is not triggered from the catalog at all: the workspace webhook drives reviews
automatically. `Review Pull Request` exists for manual runs and reruns, and uses the identical
pipeline. See [How Reviews Work](pages/HowReviewsWork.md).
