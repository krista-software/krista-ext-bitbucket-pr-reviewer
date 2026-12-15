# Release Notes

## Version 1.0.0

First release. Built against Krista Service APIs **1.0.126** and `krista-atlassian-sdk` **1.0.5**.

### Features

- **Workspace-level review.** A single Bitbucket Cloud webhook covers every repository in the
  workspace. No per-repository pipeline changes.
- **Two-pass review.** Pass 1 finds candidate defects; pass 2 is handed each one and told to
  disprove it. Only `CONFIRMED` findings at or above the confidence floor survive. See
  [How Reviews Work](pages/HowReviewsWork.md).
- **Anti-noise posting.** Inline comments only on lines the change added or modified; everything
  else goes into the summary. Fingerprinted comments are never reposted on re-review, and there is
  exactly one summary comment, updated in place.
- **Nine language profiles** shipped as editable resources — Java, TypeScript/Angular,
  JavaScript/Node, Python, Gradle, Dockerfile, SQL, YAML/config, and a generic fallback. See
  [Language Profiles](pages/LanguageProfiles.md).
- **Repository-steered reviews.** A repo's own `CLAUDE.md` or `REVIEW.md` on the destination branch
  becomes trusted project rules; violations are reported as `project-rule`. See
  [Repo Rules](pages/RepoRules.md).
- **Three review modes** — `DRY_RUN` (the default, posts nothing), `COMMENT`, and
  `COMMENT_AND_INSIGHTS` (adds a Code Insights report and annotations).
- **Cost accounting and a monthly budget hard stop**, with prompt caching on the static prompt
  blocks. See [Metrics](pages/Metrics.md).
- **Six catalog requests** — see [Supported Requests](pages/supported-requests.md).
- **Four tabs** — Documentation, the SDK Authentication tab, the SDK Bitbucket Audit tab, and a
  read-only Reviews dashboard.

### Safety

- The extension has **no code path that can approve, merge or decline** a pull request.
- All pull-request content is passed to the model inside explicit untrusted-data delimiters, with a
  system prompt that refuses instructions found there.
- Detected secrets are reported by location only; the value is harvested from the source and struck
  from every outgoing comment, then pattern-redacted as a second layer.
- Webhook signatures are verified with a constant-time compare, and an unconfigured secret rejects
  every delivery rather than accepting unverified ones.

See [Security](pages/Security.md) for the full picture.

### Known limitations

- **The USD/MTok rate fields default to `0`**, so until an operator fills them in every review is
  costed at `$0.00` and the Monthly Token Budget can never trip. This is deliberate — a hard-coded
  price list goes stale silently. See [Configuration](pages/ExtensionConfiguration.md).
- The resolved-comment rate reads every relevant pull request's comments live, so a very wide
  `Since` window on [Get Review Metrics](pages/get-review-metrics.md) is slow.
- Review records are retained 90 days; metrics and listings only see that window.
- `krista-atlassian-sdk` 1.0.5 has no `AtlassianProduct.BITBUCKET` constant, so this extension does
  not register itself with the SDK's extension registry. The Authentication and Audit tabs work;
  the registry's scope-metadata endpoint simply has nothing to advertise, which does not affect
  the HTTP Basic (email + API token) mode this extension uses. See
  [Authentication](pages/Authentication.md).
