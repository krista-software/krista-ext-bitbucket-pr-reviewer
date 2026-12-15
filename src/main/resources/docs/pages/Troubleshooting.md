# Troubleshooting

Start with [Check System Health](pages/check-system-health.md) — it names the failing side.

## Nothing happens when a pull request is opened

| Check | How |
|---|---|
| Is the webhook registered? | Bitbucket → Workspace settings → Webhooks. Or re-run [Register Workspace Webhook](pages/register-workspace-webhook.md) — it is idempotent. |
| Are deliveries arriving? | Bitbucket's webhook page shows recent deliveries and their response codes. |
| Is every delivery `401`? | The `Webhook Secret` on the Setup tab does not match the one on the hook. Update the field, then re-run Register Workspace Webhook. |
| Is the delivery `202` but nothing posted? | Check the review record with [Get Review](pages/get-review.md) — the `Status` and `Skip Reason` say why. |
| Is `Review Mode` still `DRY_RUN`? | That is the default. Nothing is ever posted in `DRY_RUN`. |

## It reviewed, but posted nothing

Read the `Skip Reason` or the funnel on the record (`Findings Found → Verified → Posted`).

| Pattern | Meaning |
|---|---|
| Found > 0, Verified 0 | The verify pass disproved everything. Working as intended. |
| Verified > 0, Posted 0 | Below Minimum Severity, or the findings were not on changed lines so they went to the summary. |
| Found 0 | The model found nothing. The summary says "No issues found". |
| Status `SKIPPED_DUPLICATE` | This commit was already reviewed. Use `Force`. |
| Status `SKIPPED_INELIGIBLE`, reason `BUDGET` | The monthly budget is spent — see [Metrics](pages/Metrics.md). |

## Every delivery is rejected with 401

Either the signature does not verify, or no `Webhook Secret` is configured. With the field blank
the extension **rejects everything by design** — it cannot verify anything, and accepting
unverified deliveries would let anyone who learns the URL spend your Anthropic budget. Set the
field and re-register.

## Bitbucket 401 / 403

The message names what to fix. Check, in order: the bot email and API token on the
[Authentication](pages/Authentication.md) tab; that the token is an **API token** and not a
deprecated app password; that it carries `pullrequest:write`, `repository:read` and `webhook`; and
that the bot has access to the repository.

These are never retried — retrying a credential problem just delays an error you need to see.

## Reviews fail with "Malformed model output"

The model returned unparseable JSON twice (one repair retry is automatic). Usually transient.
Nothing is posted. The next commit, or a manual [Review Pull Request](pages/review-pull-request.md),
retries. Persistent failures usually mean the `Model` id is wrong.

## Comments are duplicated

They should not be: fingerprints are checked against the live pull request before posting. If you
do see duplicates, check whether someone edited an AI comment and removed its hidden
`<!-- ai-review:fp=... -->` marker — that is what makes it recognisable.

## There are two summary comments

Same cause: the `<!-- ai-review:summary -->` marker was edited out of one of them. Delete the
stray; the next review updates the remaining one in place.

## Too noisy

In order of bluntness:

1. Raise `Minimum Confidence` (0.7 → 0.8).
2. Raise `Minimum Severity To Post` (`MEDIUM` → `HIGH`).
3. Lower `Max Findings Per PR`.
4. Tighten the checklist for the language that is producing the noise — see
   [Language Profiles](pages/LanguageProfiles.md).
5. Add the noisy paths to `Excluded Path Globs`.

Check the resolved-comment rate before and after — see [Metrics](pages/Metrics.md).

## Too quiet

Lower `Minimum Confidence`, lower `Minimum Severity To Post` to `LOW`, raise `Max Diff Lines` if
reviews are coming back `Truncated`, and check that the paths you care about are not excluded.

## Costs look wrong, or are always $0.00

The eight USD/MTok rate fields default to `0`, and until you fill them in every review is costed at
`$0.00` and the Monthly Token Budget can never trip. Saving a budget with no rates logs a WARN
saying exactly that. See [Configuration](pages/ExtensionConfiguration.md).

## The Reviews tab or the Authentication tab is blank

A tab rendering nothing is almost always wiring, not data. Confirm the extension version deployed
is the one you built, and check the appliance log at invoker-add time for an
`UnsatisfiedDependencyException`.

## Useful log lines

Every line during a review carries `repo`, `prId` and `commit` in the MDC.

| Line | Meaning |
|---|---|
| `Review complete: … findings found=… verified=… posted=… tokens-cost=$… duration=…ms` | The one INFO line per review |
| `Skipping …: <REASON> (<description>)` | An eligibility filter fired |
| `Review of … superseded by a newer commit` | A newer commit arrived mid-review |
| `Skipping '<title>' … fingerprint … is already on the pull request` | Re-review suppression working |
| `Monthly token budget of $… exceeded` | Once per day while the budget is spent |
