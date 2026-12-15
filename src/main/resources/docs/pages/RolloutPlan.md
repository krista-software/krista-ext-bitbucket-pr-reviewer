# Rollout Plan

A staged rollout. Each stage has an exit condition; do not skip ahead on enthusiasm.

> This page documents the plan. It is not executed by the extension.

## Stage 1 — Pilot in DRY_RUN (one week)

**Configuration**

| Field | Value |
|---|---|
| Review Mode | `DRY_RUN` |
| Repository Allowlist | `global-services, webmono` |
| Minimum Severity To Post | `MEDIUM` |
| Minimum Confidence | `0.7` |
| Max Findings Per PR | `10` |

`global-services` is Java and `webmono` is Angular, so both sides of the checklist get exercised.

Nothing is posted. Reviews are stored and visible on the **Reviews** tab and through
[List Recent Reviews](pages/list-recent-reviews.md).

**What to do during the week**

Compare the stored findings against what human reviewers actually raised on the same pull requests:

- Findings the reviewer caught that a human also raised → it is pulling its weight.
- Findings a human raised that the reviewer missed → a gap in the profile.
- Findings the reviewer raised that nobody cared about → noise, the thing to fix first.

**Exit condition:** you have read a week of findings and can say which category each falls into.

## Stage 2 — Tune, then switch the pilot repos to COMMENT

**Tune first**, in this order:

1. Edit the language profiles — the highest-leverage change. Delete checklist entries that
   generated noise; add ones for the misses. See [Language Profiles](pages/LanguageProfiles.md).
2. Adjust `Minimum Confidence` (0.7 → 0.8 is the usual first move if it is chatty).
3. Adjust `Minimum Severity To Post` (`MEDIUM` → `HIGH` if still chatty).
4. Add noisy paths to `Excluded Path Globs`.
5. Add a `CLAUDE.md` to each pilot repository for conventions the generic checklist cannot know.
   See [Repo Rules](pages/RepoRules.md).

Re-run a handful of pull requests with
[Review Pull Request](pages/review-pull-request.md) (`Force = true`) and read the new output.

**Then** set `Review Mode` to `COMMENT`, keeping the allowlist at the two pilot repositories.

Also fill in the USD/MTok rate fields and set a `Monthly Token Budget` before real posting starts,
so the cap is actually live — see [Configuration](pages/ExtensionConfiguration.md).

**Exit condition:** the pilot repositories are receiving comments and the team is reading them.

## Stage 3 — Track the resolved rate, then widen

Watch **Resolved Rate Percent** on the Reviews tab or via
[Get Review Metrics](pages/get-review-metrics.md). It is the share of AI comments a human has
resolved, and it is the closest thing to a precision measurement available — see
[Metrics](pages/Metrics.md).

| Rate | Read it as | Action |
|---|---|---|
| Below ~40% | Mostly ignored | Return to Stage 2 tuning; do not widen |
| 40–60% | Mixed | Tune the categories doing worst, give it another week |
| Above ~60%, sustained | Being acted on | Widen |

Give it at least two weeks of data before concluding anything; a handful of pull requests is noise.

**To widen:** clear `Repository Allowlist`, which covers the whole workspace. The webhook is
already workspace-level, so nothing else changes.

**Exit condition:** the rate stays above roughly 60% with the allowlist cleared.

## Rolling back

Every stage reverses by changing one field:

| Problem | Immediate action |
|---|---|
| Too noisy across the workspace | Put the pilot repositories back in `Repository Allowlist` |
| Comments are actively wrong | Set `Review Mode` to `DRY_RUN` — reviews continue, nothing is posted |
| Spending too much | Lower `Monthly Token Budget`, or switch `Model` to `claude-sonnet-5-5` |
| One repository is a problem | Add it to `Repository Denylist` |

All take effect without a restart. No rollback requires removing comments already posted; they stay
until someone resolves them, which is also how they get counted.

## Ongoing

- Review the resolved rate monthly.
- Revisit the profiles when the rate drifts down — it usually means a new pattern of noise.
- Re-check the USD/MTok rates whenever Anthropic pricing changes; the budget is only as correct as
  those fields.
