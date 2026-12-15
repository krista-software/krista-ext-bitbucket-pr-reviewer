# Check System Health

**Area:** Setup · **Type:** QUERY_SYSTEM

Checks both sides of the pipeline independently and reports **which one** failed.

## Inputs

None.

## Outputs

| Name | Type | Notes |
|---|---|---|
| Health | Entity(Code Review Connection Health) | Per-side status |
| Healthy | Boolean | True only when both sides answered |
| Message | Text | A one-line summary naming the failing side |

## What it calls

| Side | Call | Proves |
|---|---|---|
| Bitbucket | `GET /2.0/workspaces/{workspace}` | The credentials work **and** can see the workspace being reviewed |
| Anthropic | `POST /v1/messages` with `max_tokens: 1` | The API key and the configured model id are both usable |

The Bitbucket probe deliberately targets the configured workspace rather than a generic identity
endpoint, so a token that is valid but cannot see your workspace fails here rather than later.

## Reading the result

| Message | Likely cause |
|---|---|
| `Bitbucket and Anthropic are both reachable.` | Good |
| `Bitbucket failed: … HTTP 401 …` | Bot email or API token — [Authentication](pages/Authentication.md) |
| `Bitbucket failed: … HTTP 404 …` | `Bitbucket Workspace` is misspelled, or the bot is not a member |
| `Anthropic failed: … HTTP 401 …` | `Anthropic API Key` |
| `Anthropic failed: … HTTP 404 …` | The `Model` id is not one this key can use |
| `No Anthropic API Key is configured…` | The Setup field is blank |
| `Both sides failed. …` | Usually no outbound network access from the appliance |

The response also echoes the active `Review Mode`, which is a quick way to confirm an invoker is
still in `DRY_RUN`.

## Related

The Setup tab's **Test Connection** button runs the same Bitbucket check against saved
configuration. The Authentication tab has its own button for credentials not yet saved — both
exist, and both are implemented.
