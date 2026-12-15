# Register Workspace Webhook

**Area:** Webhook Administration · **Type:** CHANGE_SYSTEM

Creates or updates the single workspace-level webhook that delivers pull-request events to this
extension. One hook covers **every repository** in the workspace; no per-repository configuration.

## Inputs

| Name | Type | Required | Notes |
|---|---|---|---|
| Callback URL | Text | Yes | The public HTTPS URL of this extension's `/webhook` endpoint. |

The URL has the shape:

```
https://<your-krista-host>/extension/api/<invokerId>/bitbucket_pr_reviewer/webhook
```

## Outputs

| Name | Type | Notes |
|---|---|---|
| Webhook | Entity(Webhook Registration) | UUID, URL, active flag, subject type, events, workspace |
| Was Updated | Boolean | `true` when an existing hook with the same URL was updated in place |

## Behaviour

- **Idempotent.** Existing hooks are listed (following pagination) and one with the same URL is
  updated via `PUT` rather than duplicated. Running this repeatedly is safe.
- Subscribes to exactly `pullrequest:created` and `pullrequest:updated`.
- Sends the `Webhook Secret` from the Setup tab so Bitbucket signs every delivery. The secret is
  **never returned** in the response.

## Validation

| Message | Cause |
|---|---|
| `Callback URL is required.` | Blank input |
| `Callback URL must be an HTTPS URL…` | Plain HTTP; Bitbucket will not deliver a signed webhook over it |
| `Set the Webhook Secret on the Setup tab before registering the webhook…` | Without a secret every inbound delivery is rejected, so registering would be pointless |

## Required scope

The bot's API token needs `webhook`. A `401` or `403` here almost always means that scope is
missing — see [Authentication](pages/Authentication.md).

## Changing the secret

Update `Webhook Secret` on the Setup tab, then run this request again. It rewrites the secret on
the existing hook. Until both sides match, deliveries fail signature verification and are rejected
with `401` — see [Troubleshooting](pages/Troubleshooting.md).
