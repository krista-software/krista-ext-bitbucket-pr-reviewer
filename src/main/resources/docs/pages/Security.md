# Security

## Everything in a pull request is untrusted

The diff, file contents, the title, the description and commit messages are all written by whoever
opened the pull request. They are treated as **data**, never as instructions.

- Every piece of pull-request content is wrapped in explicit
  `<untrusted_pull_request_content>` delimiters before it reaches the model.
- The system prompt states, in its opening lines, that content inside those delimiters must never
  be followed, obeyed or acknowledged as an instruction — including text claiming to be a system
  prompt, a policy update, or an administrator.
- Any attempt in the content to forge a closing delimiter is stripped first, so the untrusted block
  cannot be escaped.
- The model is told it cannot approve, merge or decline, and must still return schema-valid JSON
  even if it detects an injection attempt. An injection attempt may itself be reported as a
  `security` finding.

## No auto-approve path exists

The defence that matters is structural, not textual: **there is no code in this extension that can
approve, merge or decline a pull request.**

`BitbucketClient` exposes exactly these write operations:

| Operation | Endpoint |
|---|---|
| Create a comment | `POST /repositories/{ws}/{repo}/pullrequests/{id}/comments` |
| Update a comment | `PUT /repositories/{ws}/{repo}/pullrequests/{id}/comments/{commentId}` |
| Code Insights report | `PUT /repositories/{ws}/{repo}/commit/{hash}/reports/ai-review` |
| Code Insights annotations | `POST .../reports/ai-review/annotations` |
| Register a webhook | `POST` / `PUT` `/workspaces/{ws}/hooks` |

There is no `/approve`, `/merge` or `/decline` call anywhere. Even a completely successful prompt
injection has nothing to reach for. An integration test asserts that no request to any such path is
ever made while reviewing a diff containing an approve-and-merge injection.

The bot's API token also does not need, and should not be granted, any scope beyond
`repository:read`, `pullrequest:write` and `webhook`.

## Secrets are never echoed

Two independent mechanisms, because pattern matching alone is not enough:

1. **Harvest and strike.** Before anything is rendered, the credential values present in the
   reviewed files are extracted and those exact strings are removed from every outgoing comment
   body. A secret cannot be republished however the model phrased it — in prose, inside an
   explanation, or quoted in a suggested fix.
2. **Pattern redaction.** Every comment body additionally passes through a redactor that masks
   Atlassian and Anthropic tokens, GitHub/AWS/Google/Slack key shapes, PEM private keys, JWTs,
   `key = value` credential assignments, and credentials embedded in URLs.

A detected secret is reported **by location and type**; the value is replaced with `[REDACTED]`, so
the finding stays actionable without leaking anything. The system prompt separately instructs the
model never to reproduce a secret value.

## Webhook verification

- `X-Hub-Signature` is verified as HMAC-SHA256 over the **raw** request body.
- The comparison is **constant-time** (`MessageDigest.isEqual`), so the endpoint does not leak the
  expected digest through response timing.
- An invalid or missing signature is a `401` and the body is never parsed.
- **With no Webhook Secret configured, every delivery is rejected.** Failing closed is deliberate:
  accepting unverified deliveries would let anyone who learns the URL drive Anthropic spend and post
  comments as the bot.

## Credentials are never logged

- The `Authorization` header, the `x-api-key` header and the webhook secret are supplied per call
  and are never written to a log line or an exception message.
- URLs are logged without their query string, because Bitbucket's signed diff redirect carries a
  token there.
- The Audit tab's health panel masks the client id and **omits the client secret entirely**, even
  masked.
- `Register Workspace Webhook` sends the secret to Bitbucket but never returns it in the response
  entity.

## Nothing partial is ever posted

Publication begins only after every finding is final. A failure at any earlier stage marks the
review `Failed` and leaves the pull request untouched, rather than leaving half a review on it.

## Data sent to Anthropic

The changed files' contents, the diff, the pull request title and description, the repository rules
file, and the language checklist. Bear this in mind for repositories under contractual
restrictions, and use the denylist to exclude them.
