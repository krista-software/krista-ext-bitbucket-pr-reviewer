# Bitbucket AI PR Reviewer

**Version 1.0.0**

Reviews every pull request opened or updated in a Bitbucket Cloud workspace with Claude, and posts
the findings back to the pull request as inline comments plus one summary comment.

One workspace-level webhook covers **every repository**. No per-repository pipeline changes.

> **The extension never approves, merges, or declines a pull request.** It only comments (and
> optionally publishes a Code Insights report). A human reviewer stays the gate.

## What makes it quiet enough to keep

A reviewer that cries wolf gets muted, so the pipeline is built around throwing findings away:

- **Two passes.** Pass 1 looks for defects. Pass 2 is handed each candidate and told to *disprove*
  it; anything not CONFIRMED, or confirmed below your confidence floor, is dropped.
- **Inline only on changed lines.** A finding that does not sit on a line this change added or
  modified goes into the summary instead of onto someone else's code.
- **No repeats.** Every comment carries a hidden fingerprint. On re-review the live pull request is
  read back and known fingerprints are not reposted.
- **One summary, updated in place.** Never a second one.
- **Caps.** Minimum severity, minimum confidence, maximum findings per pull request.

## 5-minute setup

### 1. Create the bot account and API token

Create (or pick) a dedicated Bitbucket account to review as — reviews should not appear under a
person's name. In **Atlassian account settings → Security → API tokens**, create a token with the
`pullrequest:write`, `repository:read` and `webhook` scopes.

> Use an **API token**, not an app password. Atlassian has deprecated app passwords and this
> extension does not support them.

Invite the bot account to the workspace with write access to the repositories it will review.

### 2. Install the extension and fill in the fields

Add the extension to a Krista workspace, then:

- On the **Authentication** tab, under *Your Own Credentials*, enter the bot account email and the
  API token. These live here, not on the Setup tab — see [Authentication](pages/Authentication.md).
- On the **Setup** tab, set at minimum `Bitbucket Workspace`, `Webhook Secret` (any long random
  string you generate), `Anthropic API Key`, and `Model`. Leave `Review Mode` on `DRY_RUN`.
- Press **Test Connection**. It reports which side failed, if either does.

Full field list: [Configuration](pages/ExtensionConfiguration.md).

### 3. Run "Register Workspace Webhook"

Run the [Register Workspace Webhook](pages/register-workspace-webhook.md) catalog request with the
public HTTPS URL of this extension's webhook endpoint:

```
https://<your-krista-host>/extension/api/<invokerId>/bitbucket_pr_reviewer/webhook
```

It is idempotent — running it again updates the existing hook instead of creating a second one.

### 4. Pilot with the allowlist and DRY_RUN

Set `Repository Allowlist` to one or two repositories and leave `Review Mode` on `DRY_RUN`. Nothing
is posted; reviews are stored and visible on the **Reviews** tab and through
[Get Review Metrics](pages/get-review-metrics.md). Compare what the reviewer found against what your
human reviewers found on the same pull requests.

### 5. Switch to COMMENT

When the stored findings look worth reading, change `Review Mode` to `COMMENT`. Keep watching the
resolved-comment rate on the Reviews tab — see [Metrics](pages/Metrics.md) and the
[Rollout Plan](pages/RolloutPlan.md).

## Where to go next

| Page | What it covers |
|---|---|
| [Overview](pages/overview.md) | What the extension is and what it is not |
| [How Reviews Work](pages/HowReviewsWork.md) | The pipeline, and every anti-noise rule |
| [Configuration](pages/ExtensionConfiguration.md) | Every Setup-tab field |
| [Authentication](pages/Authentication.md) | Credentials, scopes, and the two Test Connection buttons |
| [Language Profiles](pages/LanguageProfiles.md) | The checklists, and how to edit them |
| [Repo Rules](pages/RepoRules.md) | Steering the review from a repository's own `CLAUDE.md` |
| [Supported Requests](pages/supported-requests.md) | The catalog requests |
| [Metrics](pages/Metrics.md) | What is measured and how to read it |
| [Security](pages/Security.md) | Untrusted input, no auto-approve, secret handling |
| [Troubleshooting](pages/Troubleshooting.md) | When something does not work |
| [Rollout Plan](pages/RolloutPlan.md) | The staged rollout |
| [Release Notes](pages/ReleaseNotes.md) | Version history |
