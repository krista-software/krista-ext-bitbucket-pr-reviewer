package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestInfo;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.DiffParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.FileDiff;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.SkipReason;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.MalformedModelOutputException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageProfile;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentMarkers;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentRenderer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.rank.FindingRanker;

/**
 * The review pipeline, start to finish.
 *
 * Ordering is the safety property: everything is computed first and published last, so a failure
 * anywhere leaves the pull request untouched rather than half-commented. Supersession is polled at
 * each checkpoint so a stale review abandons before it spends money or posts anything.
 */
public final class ReviewOrchestrator {

    private static final Logger LOG = LoggerFactory.getLogger(ReviewOrchestrator.class);
    private static final List<String> RULES_FILES = List.of("CLAUDE.md", "REVIEW.md");

    private final ReviewSettings settings;
    private final BitbucketClient bitbucketClient;
    private final ReviewPlanner planner;
    private final ClaudeReviewer reviewer;
    private final FindingVerifier verifier;
    private final FindingRanker ranker;
    private final CommentPublisher publisher;
    private final ReviewStore reviewStore;
    private final EligibilityChecker eligibility;
    private final BudgetGuard budgetGuard;
    private final DiffParser diffParser;

    public ReviewOrchestrator(ReviewSettings settings,
                              BitbucketClient bitbucketClient,
                              ReviewPlanner planner,
                              ClaudeReviewer reviewer,
                              FindingVerifier verifier,
                              FindingRanker ranker,
                              CommentPublisher publisher,
                              ReviewStore reviewStore,
                              EligibilityChecker eligibility,
                              BudgetGuard budgetGuard,
                              DiffParser diffParser) {

        this.settings = settings;
        this.bitbucketClient = bitbucketClient;
        this.planner = planner;
        this.reviewer = reviewer;
        this.verifier = verifier;
        this.ranker = ranker;
        this.publisher = publisher;
        this.reviewStore = reviewStore;
        this.eligibility = eligibility;
        this.budgetGuard = budgetGuard;
        this.diffParser = diffParser;
    }

    public ReviewOutcome review(ReviewRequest request, ReviewQueue.SupersededCheck supersededCheck) {

        long startedAt = System.currentTimeMillis();
        MDC.put("repo", request.repoFullName());
        MDC.put("prId", String.valueOf(request.prId()));
        MDC.put("commit", String.valueOf(request.sourceCommitHash()));
        try {

            ReviewOutcome outcome = runPipeline(request, supersededCheck, startedAt);
            logOutcome(request, outcome, startedAt);
            return outcome;
        }
        catch (HttpCallException apiFailure) {

            LOG.error("Review failed against the Bitbucket or Anthropic API: {}", apiFailure.getMessage(),
                    apiFailure);
            return recordFailure(request, startedAt, apiFailure.getMessage());
        }
        catch (MalformedModelOutputException unparseable) {

            LOG.error("Review failed: the model's output could not be parsed even after one repair retry.",
                    unparseable);
            return recordFailure(request, startedAt, "Malformed model output: " + unparseable.getMessage());
        }
        catch (RuntimeException unexpected) {

            LOG.error("Review failed with an unexpected error", unexpected);
            return recordFailure(request, startedAt, unexpected.toString());
        }
        finally {

            MDC.remove("repo");
            MDC.remove("prId");
            MDC.remove("commit");
        }
    }

    private ReviewOutcome runPipeline(ReviewRequest request, ReviewQueue.SupersededCheck supersededCheck,
                                      long startedAt)
            throws HttpCallException, MalformedModelOutputException {

        Optional<SkipReason> eventSkip = eligibility.checkEvent(request);
        if (eventSkip.isPresent()) {

            return skip(request, startedAt, eventSkip.get());
        }
        if (budgetGuard.isExceeded(startedAt)) {

            budgetGuard.warnBudgetExceededOncePerDay(startedAt);
            return skip(request, startedAt, SkipReason.BUDGET);
        }

        PullRequestInfo pullRequest = bitbucketClient.getPullRequest(
                settings.workspace(), request.repoSlug(), request.prId());
        ReviewRequest resolved = resolveCommit(request, pullRequest);

        Optional<SkipReason> prSkip = eligibility.checkPullRequest(
                resolved, pullRequest, lastReviewedCommit(resolved));
        if (prSkip.isPresent()) {

            return skip(resolved, startedAt, prSkip.get());
        }
        if (!resolved.force() && reviewStore.isAlreadyReviewed(resolved.key())) {

            LOG.info("Already reviewed at commit {}; nothing to do.", resolved.sourceCommitHash());
            return new ReviewOutcome.SkippedDuplicate(resolved.key(), resolved.sourceCommitHash());
        }
        if (supersededCheck.isSuperseded()) {

            return superseded(resolved, startedAt);
        }

        return analyseAndPublish(resolved, pullRequest, supersededCheck, startedAt);
    }

    private ReviewOutcome analyseAndPublish(ReviewRequest request, PullRequestInfo pullRequest,
                                            ReviewQueue.SupersededCheck supersededCheck, long startedAt)
            throws HttpCallException, MalformedModelOutputException {

        List<FileDiff> fileDiffs = diffParser.parse(bitbucketClient.getUnifiedDiff(
                settings.workspace(), request.repoSlug(), request.prId()));
        ReviewPlanner.Plan plan = planner.plan(fileDiffs, settings.excludedPaths(), settings.maxDiffLines());
        if (plan.isEmpty()) {

            return skip(request, startedAt, SkipReason.NOTHING_TO_REVIEW);
        }

        String repoRules = loadRepoRules(request, pullRequest);
        Map<String, String> fileContents = loadFileContents(request, plan);
        List<ReviewChunk> chunks = buildChunks(plan, fileContents);

        if (supersededCheck.isSuperseded()) {

            return superseded(request, startedAt);
        }

        FindPhase findPhase = runFindPhase(pullRequest, chunks, repoRules);
        if (supersededCheck.isSuperseded()) {

            return superseded(request, startedAt);
        }

        List<Finding> fingerprinted = withFingerprints(findPhase.findings(), fileContents);
        FindingVerifier.Result verified = verifier.verifyAll(
                ranker.dedup(fingerprinted), finding -> codeFor(finding, fileContents));
        if (supersededCheck.isSuperseded()) {

            return superseded(request, startedAt);
        }

        List<Finding> finalFindings = ranker.rank(verified.confirmed());
        TokenUsage usage = findPhase.usage().plus(verified.usage());
        double costUsd = settings.pricingForModel().costUsd(usage);

        // Harvest the credentials present in the reviewed source BEFORE anything is rendered, so the
        // publisher can strike those exact values out of every body it writes.
        CommentPublisher secretAwarePublisher = publisher.withKnownSecrets(harvestSecrets(fileContents));

        CommentPublisher.Split split = secretAwarePublisher.split(finalFindings, plan.filesToReview());
        CommentRenderer.SummaryContext summary = new CommentRenderer.SummaryContext(
                request.sourceCommitHash(), settings.model(), plan.filesToReview().size(),
                plan.skippedFiles().size(), split.all(), split.summaryOnly(), plan.skippedFiles(),
                plan.truncated(), plan.totalChangedLines());

        CommentPublisher.PublishResult published = secretAwarePublisher.publish(
                settings.workspace(), request.repoSlug(), request.prId(), split, summary);
        secretAwarePublisher.publishCodeInsights(settings.workspace(), request.repoSlug(),
                request.sourceCommitHash(), finalFindings);

        store(request, pullRequest, plan, findPhase, verified, finalFindings, published, usage, costUsd,
                startedAt, "REVIEWED", null, null);

        return new ReviewOutcome.Reviewed(request.key(), findPhase.findings().size(),
                verified.confirmed().size(), published.postedInline().size(), costUsd);
    }

    private FindPhase runFindPhase(PullRequestInfo pullRequest, List<ReviewChunk> chunks, String repoRules)
            throws HttpCallException, MalformedModelOutputException {

        List<Finding> all = new ArrayList<>();
        TokenUsage usage = TokenUsage.ZERO;
        for (ReviewChunk chunk : chunks) {

            List<LanguageProfile> profiles = List.of(chunk.profile());
            ClaudeReviewer.Result result = reviewer.find(pullRequest, chunk, repoRules, profiles);
            all.addAll(result.findings());
            usage = usage.plus(result.usage());
        }
        return new FindPhase(all, usage);
    }

    private List<ReviewChunk> buildChunks(ReviewPlanner.Plan plan, Map<String, String> fileContents) {

        List<ReviewChunk> chunks = new ArrayList<>(plan.filesToReview().size());
        for (FileDiff fileDiff : plan.filesToReview()) {

            chunks.add(planner.toChunk(fileDiff, fileContents.get(fileDiff.path())));
        }
        return chunks;
    }

    private Map<String, String> loadFileContents(ReviewRequest request, ReviewPlanner.Plan plan)
            throws HttpCallException {

        Map<String, String> contents = new LinkedHashMap<>();
        for (FileDiff fileDiff : plan.filesToReview()) {

            Optional<String> content = bitbucketClient.getFileAtCommit(
                    settings.workspace(), request.repoSlug(), request.sourceCommitHash(), fileDiff.path());
            content.ifPresent(text -> contents.put(fileDiff.path(), text));
        }
        return contents;
    }

    private String loadRepoRules(ReviewRequest request, PullRequestInfo pullRequest) throws HttpCallException {

        StringBuilder rules = new StringBuilder();
        String branch = pullRequest.destinationBranch();
        if (branch == null || branch.isBlank()) {

            return "";
        }
        for (String fileName : RULES_FILES) {

            Optional<String> content = bitbucketClient.getRepoRulesFile(
                    settings.workspace(), request.repoSlug(), branch, fileName);
            if (content.isPresent() && !content.get().isBlank()) {

                rules.append("<!-- ").append(fileName).append(" -->\n").append(content.get()).append("\n\n");
            }
        }
        return rules.toString();
    }

    /** Every credential value visible in the reviewed files, so none can be echoed into a comment. */
    private java.util.Set<String> harvestSecrets(Map<String, String> fileContents) {

        java.util.Set<String> secrets = new java.util.LinkedHashSet<>();
        for (String content : fileContents.values()) {

            secrets.addAll(
                    app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security
                            .SecretRedactor.findSecretValues(content));
        }
        return secrets;
    }

    private List<Finding> withFingerprints(List<Finding> findings, Map<String, String> fileContents) {

        List<Finding> result = new ArrayList<>(findings.size());
        for (Finding finding : findings) {

            String snippet = lineSnippet(fileContents.get(finding.path()), finding.line(), 1);
            result.add(finding.withFingerprint(CommentMarkers.fingerprintOf(finding, snippet)));
        }
        return result;
    }

    private String codeFor(Finding finding, Map<String, String> fileContents) {

        String content = fileContents.get(finding.path());
        if (content == null) {

            return "(file contents unavailable for " + finding.path() + ")";
        }
        return "File: " + finding.path() + "\n" + lineSnippet(content, finding.line(), 40);
    }

    /** {@code radius} lines either side of {@code line}, 1-based and numbered. */
    private String lineSnippet(String content, int line, int radius) {

        if (content == null || content.isBlank()) {

            return "";
        }
        String[] lines = content.split("\n", -1);
        int centre = Math.max(1, Math.min(line, lines.length));
        int from = Math.max(1, centre - radius);
        int to = Math.min(lines.length, centre + radius);
        StringBuilder out = new StringBuilder();
        for (int i = from; i <= to; i++) {

            out.append(i).append(": ").append(lines[i - 1]).append('\n');
        }
        return out.toString();
    }

    private String lastReviewedCommit(ReviewRequest request) {

        List<ReviewRecord> history = reviewStore.findByPullRequest(request.repoFullName(), request.prId());
        for (ReviewRecord record : history) {

            if ("REVIEWED".equals(record.status())) {

                return record.commitHash();
            }
        }
        return null;
    }

    /** A webhook event may not carry the head commit; the fetched pull request is authoritative. */
    private ReviewRequest resolveCommit(ReviewRequest request, PullRequestInfo pullRequest) {

        if (request.sourceCommitHash() != null && !request.sourceCommitHash().isBlank()) {

            return request;
        }
        return request.withCommit(pullRequest.sourceCommitHash());
    }

    private ReviewOutcome skip(ReviewRequest request, long startedAt, SkipReason reason) {

        LOG.info("Skipping {}: {} ({})", request.key(), reason, reason.description());
        storeMinimal(request, startedAt, "SKIPPED_INELIGIBLE", reason.name(), null);
        return new ReviewOutcome.SkippedIneligible(request.key(), reason);
    }

    private ReviewOutcome superseded(ReviewRequest request, long startedAt) {

        LOG.info("Review of {} superseded by a newer commit; abandoning before publication.", request.key());
        storeMinimal(request, startedAt, "SUPERSEDED", null, null);
        return new ReviewOutcome.Superseded(request.key(), null);
    }

    private ReviewOutcome recordFailure(ReviewRequest request, long startedAt, String reason) {

        storeMinimal(request, startedAt, "FAILED", null, reason);
        return new ReviewOutcome.Failed(request.key(), reason);
    }

    private void storeMinimal(ReviewRequest request, long startedAt, String status, String skipReason,
                              String failureReason) {

        long now = System.currentTimeMillis();
        reviewStore.save(new ReviewRecord(
                request.key(), request.repoFullName(), request.repoSlug(), request.prId(), null, null,
                request.sourceCommitHash(), null, status, skipReason, failureReason, settings.model(),
                settings.reviewMode().name(), 0, 0, false, 0, 0, 0, List.of(), List.of(), List.of(), null,
                0L, 0L, 0L, 0L, 0.0d, now - startedAt, startedAt, now));
    }

    private void store(ReviewRequest request, PullRequestInfo pullRequest, ReviewPlanner.Plan plan,
                       FindPhase findPhase, FindingVerifier.Result verified, List<Finding> finalFindings,
                       CommentPublisher.PublishResult published, TokenUsage usage, double costUsd,
                       long startedAt, String status, String skipReason, String failureReason) {

        long now = System.currentTimeMillis();
        List<String> fingerprints = new ArrayList<>(finalFindings.size());
        for (Finding finding : finalFindings) {

            fingerprints.add(finding.fingerprint());
        }
        List<Long> commentIds = new ArrayList<>(published.postedInline().size());
        for (Finding finding : published.postedInline()) {

            if (finding.commentId() != null) {

                commentIds.add(finding.commentId());
            }
        }
        reviewStore.save(new ReviewRecord(
                request.key(), request.repoFullName(), request.repoSlug(), request.prId(),
                pullRequest.htmlUrl(), pullRequest.title(), request.sourceCommitHash(),
                pullRequest.destinationBranch(), status, skipReason, failureReason, settings.model(),
                settings.reviewMode().name(), plan.filesToReview().size(), plan.skippedFiles().size(),
                plan.truncated(), findPhase.findings().size(), verified.confirmed().size(),
                published.postedInline().size(), finalFindings, fingerprints, commentIds,
                published.summaryCommentId() == 0L ? null : published.summaryCommentId(),
                usage.inputTokens(), usage.outputTokens(), usage.cacheReadInputTokens(),
                usage.cacheCreationInputTokens(), costUsd, now - startedAt, startedAt, now));
    }

    /** The single INFO line per review the requirement asks for. */
    private void logOutcome(ReviewRequest request, ReviewOutcome outcome, long startedAt) {

        long durationMs = System.currentTimeMillis() - startedAt;
        switch (outcome) {

            case ReviewOutcome.Reviewed reviewed -> LOG.info(
                    "Review complete: repo={} pr={} commit={} findings found={} verified={} posted={} "
                            + "tokens-cost=${} duration={}ms mode={}",
                    request.repoFullName(), request.prId(), request.sourceCommitHash(),
                    reviewed.findingsFound(), reviewed.findingsVerified(), reviewed.posted(),
                    String.format(java.util.Locale.ROOT, "%.4f", reviewed.costUsd()), durationMs,
                    settings.reviewMode());
            case ReviewOutcome.SkippedIneligible skipped -> LOG.info(
                    "Review skipped: repo={} pr={} commit={} reason={} duration={}ms",
                    request.repoFullName(), request.prId(), request.sourceCommitHash(),
                    skipped.reason(), durationMs);
            case ReviewOutcome.SkippedDuplicate duplicate -> LOG.info(
                    "Review skipped as duplicate: repo={} pr={} commit={} duration={}ms",
                    request.repoFullName(), request.prId(), duplicate.alreadyReviewedCommit(), durationMs);
            case ReviewOutcome.Superseded superseded -> LOG.info(
                    "Review superseded: repo={} pr={} commit={} duration={}ms",
                    request.repoFullName(), request.prId(), request.sourceCommitHash(), durationMs);
            case ReviewOutcome.Failed failed -> LOG.error(
                    "Review failed: repo={} pr={} commit={} reason={} duration={}ms",
                    request.repoFullName(), request.prId(), request.sourceCommitHash(),
                    failed.reason(), durationMs);
        }
    }

    private record FindPhase(List<Finding> findings, TokenUsage usage) { }
}
