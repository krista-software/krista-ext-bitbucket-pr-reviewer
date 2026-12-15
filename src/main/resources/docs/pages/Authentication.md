# Authentication

This extension uses the **krista-atlassian-sdk** (Krista auth pattern E), so Bitbucket credentials
are entered on its own **Authentication** tab — not on the Setup tab.

> There is exactly one place to type the bot credentials. That is deliberate: two copies drift apart
> and the unused one silently becomes wrong.

## What to enter

Open the **Authentication** tab and choose **Your Own Credentials**.

| Field | Value |
|---|---|
| Bitbucket Base Url | `https://api.bitbucket.org/2.0` (the default; change only for a proxy) |
| Bitbucket Auth Email | The bot account's Atlassian email address |
| Bitbucket API Token | The bot account's API token |

The OAuth client id / secret fields may be left empty. This extension authenticates with HTTP Basic
(email + API token), which is the documented mode; the OAuth fields exist because the SDK offers
them and are only used if you deliberately configure an OAuth app instead.

## Required scopes

Create the token in **Atlassian account settings → Security → API tokens**.

| Scope | Why it is needed |
|---|---|
| `repository:read` | Read the pull request, its diffstat, the unified diff, changed file contents, and the repository's `CLAUDE.md` / `REVIEW.md` |
| `pullrequest:write` | Post inline comments and the summary comment, and update the summary in place |
| `webhook` | Create and update the workspace-level webhook from [Register Workspace Webhook](pages/register-workspace-webhook.md) |

Notably **not** required: anything that could approve, merge or decline. The extension has no code
path for those operations — see [Security](pages/Security.md).

## App passwords are not supported

Atlassian has deprecated Bitbucket app passwords. Use an API token. Test Connection says so
explicitly if the credentials look like an app password setup.

## Two Test Connection buttons, and why both exist

| Button | Checks |
|---|---|
| **Authentication** tab → Test Connection | The credentials currently typed into the form, before they are saved |
| **Setup** tab → Test Connection | The configuration already saved, plus the Anthropic side |

Both are implemented. The Authentication-tab test calls `GET /2.0/workspaces/{workspace}` — one
cheap, real call that proves the credential works *and* that it can see the workspace you are about
to review, rather than merely proving some token exists. The Setup-tab test additionally sends a
one-token probe to Anthropic and reports **which side failed**:

- `Bitbucket failed: …` — the token, the email, or the workspace name
- `Anthropic failed: …` — the Anthropic API key or the model id
- `Both sides failed. …` — usually no outbound network access

## Krista Managed / Quick Setup

Not enabled. `atlassian-managed-credentials.properties` ships with placeholders only, so the SDK
hides the *Krista Managed* card and defaults to *Your Own Credentials*. That is correct here: this
extension authenticates as your bot account, not through a shared Atlassian OAuth app.

## The OAuth callback

If you do configure OAuth client credentials, the redirect URI the SDK sends is:

```
https://<host>/extension/api/<invokerId>/bitbucket_pr_reviewer/callback
```

It is **per-invoker** — a new connection means a new callback URL to register in the Atlassian
Developer Console. The Authentication tab shows the exact resolved value; copy it from there rather
than assembling it by hand.

## Anthropic

The Anthropic API key is a Setup-tab field, because the Atlassian SDK knows nothing about it. See
[Configuration](pages/ExtensionConfiguration.md).
