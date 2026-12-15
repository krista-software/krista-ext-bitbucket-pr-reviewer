# Implementation Plan — Bitbucket AI PR Reviewer

## 1. Extension summary

| Item | Value | Source |
|---|---|---|
| Title | **Bitbucket AI PR Reviewer** | wizard `extension-name`, verbatim |
| Module / `extension.name` slug | **`bitbucket-pr-reviewer`** | your Naming table, verbatim |
| Version | `1.0.0` | your Naming table |
| Java package | `app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer` | your Naming table, verbatim |
| Extension class | `BitbucketPrReviewerExtension` | your Naming table |
| `jaxrsId` | `bitbucket_pr_reviewer` | your Naming table |
| Ecosystem | **AI** | wizard `ecosystem`, verbatim |
| Domain | **Agentic AI** | wizard `domain`, verbatim |
| Auth pattern | **E** — `krista-atlassian-sdk` | your answer to `bitbucket-credential-location` |
| `krista-apis` / anno-processors | `1.0.126` (pinned identical) | scaffolding `placeholders.md` |

### What it does

A single workspace-level Bitbucket webhook (`pullrequest:created`, `pullrequest:updated`) drives a
two-pass Claude review of every PR in `syncappinc`. Pass 1 finds candidate defects; pass 2
adversarially tries to disprove each one and drops anything not CONFIRMED at or above the confidence
threshold. Survivors are posted as inline comments on changed lines only, plus exactly one summary
comment that is updated in place on re-review. The extension **never approves, merges or declines**
anything, and treats every byte of PR content as untrusted data.

### Three naming notes worth your eye (nothing was silently chosen)

1. **Title vs. slug.** The wizard's name is "Bitbucket AI PR Reviewer"; your Naming table says the
   module directory and git branch are `bitbucket-pr-reviewer` (no "ai"). I kept **both verbatim** —
   title from the wizard, slug/module/branch from your table. Say the word if you'd rather the slug
   be `bitbucket-ai-pr-reviewer`.
2. **Package vs. catalog placement.** Your package names `dev_sec_ops.code_review`, while the wizard
   placed the extension in **AI / Agentic AI**. The Java package is just a namespace and does not have
   to mirror the catalog, so I kept your package verbatim — but the two now disagree on paper.
3. **`authPattern: "E"`.** The `implementation-plan.json` schema you gave enumerates `A|B|C|D|NONE`.
   Pattern **E** (the Atlassian SDK) postdates that enum, and it is the correct, kit-defined value here.
   Writing `A` would describe a hand-rolled Setup-tab token you rejected; writing `D` would mean
   Microsoft. I wrote `E` rather than a letter that is wrong — flagging it in case the tooling needs
   its enum widened.

---

## 2. Authentication — Pattern E (`krista-atlassian-sdk`)

You chose: *Bitbucket credentials move to the SDK Authentication tab and come off the Setup tab; the
Anthropic key, Webhook Secret and every other field stay as Setup attributes.* That is what this plan
builds. The wizard's `authentication` answer was `unsure`, so the mechanism was determined from the
skills, which make Atlassian → Pattern E non-negotiable.

### Classes (per `adding-krista-atlassian-tabs`)

| Piece | Class |
|---|---|
| SPI descriptor + `META-INF/services/app.krista.sdk.atlassian.registry.AtlassianExtensionDescriptor` | `BitbucketPrReviewerExtensionDescriptor` |
| Config: `@AtlassianExtension(product = AtlassianProduct.BITBUCKET, jaxrsId = "bitbucket_pr_reviewer")` + `@OAuthScope` per scope | `BitbucketPrReviewerExtensionConfig` |
| Credential model `extends BaseAtlassianAttributes` (+ Trap 3a snapshot fallback on all five getters) | `BitbucketPrReviewerAttributes` |
| OAuth service `extends AbstractAtlassianOAuthService` | `BitbucketPrReviewerService` |
| Request authenticator `extends AbstractAtlassianRequestAuthenticator` (plain `@Service`) | `BitbucketPrReviewerRequestAuthenticator` |
| Refresh-token store `extends KeyValueRefreshTokenStore` | `SessionManager` |
| Auth tab `extends AbstractAtlassianAuthResource` `@Path("/sdk")` | `BitbucketPrReviewerAuthUiResource` |
| Audit tab `extends AbstractAuditResource` `@Path("/sdk/audit")` + shared `KeyValueAuditStore` | `BitbucketPrReviewerAuditResource` + `BitbucketPrReviewerAuditService` |
| **Root `@Path("/")` `/callback`** (Trap 11 — own-credentials `redirect_uri` is `{jaxrsId}/callback`) | `BitbucketPrReviewerOAuthCallbackResource` |
| JAX-RS `Application` registering all of the above by **class**, never by injected instance (R1) | `BitbucketPrReviewerApplication` |

`jaxrsId = "bitbucket_pr_reviewer"` must appear in four places (Trap 1): `@Extension`,
`@AtlassianExtension`, `getJaxrsId()`, and the `customTabs()` URL prefixes.

Outbound Bitbucket calls use the extension's **own** `HttpClient` (Java 21), re-sourcing credentials
through the SDK seam described in Trap 8 — basic auth from `getUserName()`/`getAuthToken()`, or
`"Bearer " + tokenSource.getToken()` for 3LO/2LO. `MustAuthorizeException` is allowed to propagate.

> **A skills conflict I resolved in your favour, flagged here.**
> `adding-krista-atlassian-tabs` Trap 10 shows the five credential `@Field.Text`s declared *on* the
> `@Extension` class, while `krista-extension-builder` and `authentication-patterns.md` say a Pattern-E
> extension declares **zero** credential fields (and call the jira reference's copies an
> un-cleaned-up exception). Your answer matches the latter, so **no Bitbucket credential `@Field`
> goes on the extension class.** This makes the Trap 3a `cred.<invokerId>.<field>` snapshot fallback
> mandatory, not optional — without it, credentials saved only via the Auth tab are invisible to
> `RestClientSelector` and every catalog request picks the wrong client.

### Setup-tab attributes (non-Bitbucket-credential fields only)

| Field | Type | Default |
|---|---|---|
| Bitbucket Workspace | Text | `syncappinc` |
| Webhook Secret | Text, secured | — |
| Anthropic API Key | Text, secured | — |
| Model | Text | `claude-opus-5-5` (`claude-sonnet-5-5` also allowed) |
| Review Mode | PickOne | `DRY_RUN` \| `COMMENT` \| `COMMENT_AND_INSIGHTS` — default **`DRY_RUN`** |
| Minimum Severity To Post | PickOne | `CRITICAL` \| `HIGH` \| `MEDIUM` \| `LOW` — default `MEDIUM` |
| Minimum Confidence | Number | `0.7` |
| Max Findings Per PR | Number | `10` |
| Repository Allowlist | Text | empty = all |
| Repository Denylist | Text | empty |
| Excluded Path Globs | Text | `**/package-lock.json, **/yarn.lock, **/*.min.js, **/generated/**, **/build/**, **/dist/**, **/*.svg, **/*.snap` |
| Max Diff Lines | Number | `3000` |
| Monthly Token Budget (USD) | Number | — |
| Input $/MTok, Output $/MTok, Cache Write $/MTok, Cache Read $/MTok — **per model** (8 fields) | Number | **`0`** |

The eight pricing fields come from your `token-cost-rates` answer: configurable, defaults `0`, and the
docs will state plainly that the budget hard stop does nothing until they are filled in.

`VALIDATE_ATTRIBUTES` checks required fields, numeric ranges (confidence 0.0–1.0, positive caps) and
compiles every glob to catch syntax errors. `TEST_CONNECTION` is implemented on **both** surfaces
(Setup hook + Auth tab) and names which side failed. `INVOKER_UPDATED` rebuilds clients and filters
in place.

---

## 3. Areas, requests and entities

### Area: Setup

| Request | Type | Inputs | Output | External endpoint | Reused / new |
|---|---|---|---|---|---|
| Check System Health | QUERY_SYSTEM | — | `Entity(Code Review Connection Health)` + Healthy (Boolean) + Message (Text) | `GET /2.0/workspaces/{workspace}` + minimal `POST /v1/messages` | **new** |

### Area: Code Review

| Request | Type | Inputs | Output | External endpoint | Reused / new |
|---|---|---|---|---|---|
| Review Pull Request | CHANGE_SYSTEM | Repository Slug (Text, req), Pull Request Id (Number, req), Force (Boolean, opt) | `Entity(Code Review)` + Status (Text) + Findings Posted (Number) + Cost USD (Number) | the full pipeline — PR, diffstat, diff, src-at-commit, rules file, comments GET/POST/PUT, Code Insights, Anthropic ×2 | **new** |
| Get Review | QUERY_SYSTEM | Repository Slug (Text, req), Pull Request Id (Number, req) | `Entity(Code Review)` + Found (Boolean) | local `ReviewStore` only | **new** |
| List Recent Reviews | QUERY_SYSTEM | Since (Date, req), Repository Slug (Text, opt) | `[ Entity(Code Review) ]` + Count (Number) | local `ReviewStore` only | **new** |
| Get Review Metrics | QUERY_SYSTEM | Since (Date, req) | `Entity(Code Review Metrics)` | store aggregation + `GET .../pullrequests/{id}/comments` for `resolution` | **new** |

### Area: Webhook Administration

| Request | Type | Inputs | Output | External endpoint | Reused / new |
|---|---|---|---|---|---|
| Register Workspace Webhook | CHANGE_SYSTEM | Callback URL (Text, req) | `Entity(Webhook Registration)` + Was Updated (Boolean) | `GET`/`POST` `/2.0/workspaces/{ws}/hooks`, `PUT .../hooks/{uid}` | **new** |

### Entities (4, all new)

`Code Review` · `Code Review Metrics` · `Webhook Registration` · `Code Review Connection Health`

Findings live **inside** `Code Review` as a multi-field
`[ { Path: Text, Line: Number, Severity: Text, Category: Text, Title: Text, Explanation: Paragraph,
FailureScenario: Paragraph, SuggestedFix: Paragraph, Confidence: Number, Fingerprint: Text,
Posted: Boolean, PostedInline: Boolean, CommentId: Number } ]` — deliberately **not** a nested
`[ Entity(Finding) ]`, which `field-types.md` documents as a confirmed defect (an `@Entity` field can
never reference another `@Entity`).

---

## 4. Domain reuse

**Consulted: yes.** `domain-catalog.json` reports AI / Agentic AI as `found: true` with:

- areas: `CAMHook`
- entities: **none**
- requests: **one** — `enhance` (`localDomainRequest_9ae32c9b-c6ad-4055-830f-9f29397e052d`),
  CHANGE_SYSTEM, *"This request will enhance the information that is provided from CAM"*, taking
  `CurrentVariables/PreviousVariables/Action/ToolDefinitions/SessionId/…` and returning
  `CurrentVariables: Composite`.

That is a conversational-agent variable enhancer. It shares no business concept with pull-request code
review — not the same operation under a different name, not a generalisable parent. There is therefore
**no genuine semantic match**, so no `domain-reuse-review` question was raised and every request and
entity is `new`.

**Nothing was avoided or excluded from scope.**

Per the generalise-for-the-next-extension rule, the new items are named provider-agnostically —
`Code Review`, `Code Review Metrics`, `Webhook Registration`, `Code Review Connection Health`, not
`Bitbucket Review` / `Bitbucket Webhook`. A future GitHub or GitLab reviewer in this domain can reuse
them as-is.

---

## 5. Capabilities

| Capability | Enabled | Why |
|---|---|---|
| Inbound webhooks | **yes** | `POST {jaxrsId}/webhook` JAX-RS resource; HMAC-SHA256 `X-Hub-Signature` verified with a constant-time compare, 401 on mismatch, 202 on enqueue (Bitbucket times out ≈10 s) |
| Entity search | no | reviews are internal records, not first-class searchable external objects; not requested |
| MCP (`tool = true`) | no | not requested — trivially added later on `Get Review` / `List Recent Reviews` |
| Solutions tab | no | not requested |
| Files (`@Field.File`) | no | diffs and file contents are fetched as text over HTTP; nothing is uploaded or downloaded as a Krista `File` |

### Custom tabs

`Documentation` → `static/docs` · `Authentication` → `bitbucket_pr_reviewer/sdk/auth/` ·
`Bitbucket Audit` → `bitbucket_pr_reviewer/sdk/audit/` (SDK-supplied) · **`Reviews`** →
`bitbucket_pr_reviewer/reviews/` (own read-only dashboard: recent reviews, MTD spend vs budget, metrics).

> The SDK's **Bitbucket Audit** tab and your **Reviews** tab overlap a little — Audit shows
> catalog-request triggered/success/failure, Reviews shows per-PR review outcomes and cost. Both are
> kept; they answer different questions.

---

## 6. Pipeline (internal classes, not catalog requests)

`WebhookResource` → signature verify → parse → `ReviewRequest` record → eligibility filters → dedup on
`(repoFullName, prId, sourceCommitHash)` → **202** → `ReviewQueue` (bounded, virtual-thread executor,
per-PR serialization; a newer commit supersedes an in-flight older review) → `ReviewOrchestrator`:
`BitbucketClient` → `DiffParser` → `LanguageDetector` → `ReviewPlanner` → `ClaudeReviewer` (pass 1) →
`FindingVerifier` (pass 2) → `FindingRanker` → `CommentPublisher` → `ReviewStore`.

Outcome is a **sealed interface**: `Reviewed | SkippedIneligible | SkippedDuplicate | Superseded |
Failed`, consumed with pattern matching. Java 21 records, sealed types, virtual threads throughout;
blank line after every `{`, `}` on its own line; no swallowed exceptions.

Language profiles ship as editable resources under `src/main/resources/review-profiles/` (Java,
TypeScript/Angular, JavaScript/Node, Python, Gradle, Dockerfile, SQL, YAML/config, generic fallback).

Anti-noise rules are enforced in `CommentPublisher`: inline only on added/modified new-side lines;
`<!-- ai-review:fp=… -->` fingerprints checked against **both** the store and the live PR comments
(live wins); exactly one `<!-- ai-review:summary -->` comment, updated via `PUT`; nothing published
until every finding is final.

---

## 7. Testing

Integration-style, real HTTP, no Mockito — a JDK `HttpServer` (or OkHttp `MockWebServer`) plays both
Bitbucket and Anthropic, with recorded payloads in `src/test/resources/fixtures/`. All 14 required
scenarios are enumerated in `implementation-plan.json` under **Review Pull Request** (42 test names),
covering signature handling, every skip reason, dedup, supersede, in-place summary update, fingerprint
suppression, unchanged-line demotion, verify-pass rejection, malformed-JSON repair, 429/401 handling,
DRY_RUN, budget stop, prompt injection, and secret redaction — plus five `DiffParser` cases
(multi-hunk, `\ No newline at end of file`, renames, mode changes, binary/deletion) and the
`@Tag("live")` opt-in DRY_RUN test. Per-request suites cover Setup (4), Get Review (4), List Recent
Reviews (4), Metrics (6) and Register Webhook (5).

---

## 8. ⚠ Placeholder IDs — must be replaced before deploy

`placeholderIds: true`. These compile but the extension **will not bind** to the real catalog until the
registered values replace them:

| Placeholder | Needed value |
|---|---|
| `{{DOMAIN_ID}}` on every `@Domain`/Area/Entity | the registered id for domain **Agentic AI** |
| `{{ECOSYSTEM_ID}}` on every `@Domain`/Area/Entity | the registered id for ecosystem **AI** |
| `{{ECOSYSTEM_VERSION}}` | the registered ecosystem version |

`domain-catalog.json` gives the area and request ids for AI / Agentic AI but **not** the domain or
ecosystem ids. The fastest fix is to copy them from the existing `AgenticAI` extension's
`CamHookExtension` / its Area class — which is also one of the four references I still cannot reach
(below). `localDomainRequest_*` / `localDomainEntity_*` ids are extension-local and will be minted as
stable `uuid5` of `"<ext>.<area>.<method>"` — those are correct as generated.

Also placeholder-only, never real values: `atlassian-managed-credentials.properties` (Trap 9 — Ops
provisions the managed client id/secret per deployment; left commented out, so the "Krista Managed"
option stays hidden).

---

## 9. ⚠ One open item from your answers

You chose **"Give me a git clone URL / credentials for `krista-global-catalog` and fetch the reference
branches yourself"** for `reference-extensions-access`, but no URL or credentials came through with the
answer. The skills themselves name the repo — `git@bitbucket.org:syncappinc/krista-global-catalog.git`
— and it is private, so I cannot fetch `release/bitbucket`, `release/claude-skill-agent-executor`,
`release/claude` or `release/AgenticAI` without a credential. Network commands in this sandbox also
require per-command approval.

**This does not block the plan** — nothing above depends on reading those branches. It affects the
BUILD phase, where I'd otherwise copy `RestClientProvider`, the attribute/token store pattern,
`AnthropicHttpExecutor`, `RetryHelper`, `PromptBuilder` and the dashboard-tab code verbatim. Without
them I will build those from the skills-kit templates and flag each spot where the house pattern could
not be confirmed.

To unblock it, either paste an HTTPS clone URL with an app password / access token, or drop the four
extension folders into `./resources`.

Your other three answers are already folded in: Pattern E (§2), configurable `0`-default pricing
fields (§2), and a **local git repo on branch `release/bitbucket-pr-reviewer`, committed but with no
remote and no push** (`git-flow-access`).

---

## 10. Build & delivery

Module at `./bitbucket-pr-reviewer/`, Gradle (Groovy), Java 21, JUnit 5, SLF4J, no Spring/Quarkus,
self-contained (no dependency on the reference extensions). Deps: `krista-atlassian-sdk:1.0.5`,
`krista-apis:1.0.126` + `extension-impl-anno-processors:1.0.126` (identical versions),
`scribejava-apis:8.3.3`, plus the `sdkUi` configuration and `extractSDKResources` Copy task wired into
`classes` (Trap 10 — both SDK tabs render blank without it). Docsify docs under
`src/main/resources/docs/`. Phase 7 ends at `gradle clean jar` → `build/libs/bitbucket-pr-reviewer-1.0.0.jar`.

**Build-time risk to call out now:** the SDK and `krista-apis` resolve from the Krista Artifactory
(`packages.cicd.in.antbrains.com`). If that is unreachable from this sandbox and the jars are not
already in `~/.gradle`, Phase 7 falls back to a `-proc:none` compile to prove the sources are green,
and I will say so plainly rather than claim a jar that does not exist.
