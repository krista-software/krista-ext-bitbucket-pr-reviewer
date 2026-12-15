package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestComment;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewMode;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.FileDiff;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentMarkers;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentRenderer;

/**
 * Publishes a finished review. Nothing here runs until every finding is final.
 *
 * Three invariants, all enforced here rather than trusted upstream:
 * 1. An inline comment only ever lands on a line the diff added or modified.
 * 2. A fingerprint already present on the LIVE pull request is never reposted, regardless of what
 *    the local store believes — the live pull request wins, so a lost store cannot duplicate.
 * 3. There is exactly one summary comment, updated in place via PUT.
 */
public final class CommentPublisher {

    private static final Logger LOG = LoggerFactory.getLogger(CommentPublisher.class);
    private static final String INSIGHTS_REPORT_KEY = "ai-review";

    private final BitbucketClient bitbucketClient;
    private final CommentRenderer renderer;
    private final ReviewMode reviewMode;

    public CommentPublisher(BitbucketClient bitbucketClient, CommentRenderer renderer, ReviewMode reviewMode) {

        this.bitbucketClient = bitbucketClient;
        this.renderer = renderer;
        this.reviewMode = reviewMode;
    }

    /**
     * A publisher that additionally strikes the given secret values from every body it writes.
     *
     * Called once per review with the credentials harvested from the reviewed source, so a secret
     * the model quoted back cannot be republished no matter how it phrased it.
     */
    public CommentPublisher withKnownSecrets(java.util.Set<String> secrets) {

        return new CommentPublisher(bitbucketClient, renderer.withKnownSecrets(secrets), reviewMode);
    }

    /** Splits findings into "can be inline" and "must go in the summary" using the diff itself. */
    public Split split(List<Finding> findings, List<FileDiff> reviewedFiles) {

        Map<String, Set<Integer>> commentableByPath = new LinkedHashMap<>();
        for (FileDiff fileDiff : reviewedFiles) {

            commentableByPath.put(fileDiff.path(), fileDiff.commentableLines());
        }
        List<Finding> inline = new ArrayList<>();
        List<Finding> summaryOnly = new ArrayList<>();
        for (Finding finding : findings) {

            Set<Integer> commentable = commentableByPath.get(finding.path());
            if (finding.line() > 0 && commentable != null && commentable.contains(finding.line())) {

                inline.add(finding);
            }
            else {

                summaryOnly.add(finding);
            }
        }
        return new Split(inline, summaryOnly);
    }

    /**
     * Posts the inline comments and upserts the single summary.
     *
     * In DRY_RUN this does nothing at all and returns an empty result — the caller still stores the
     * record, which is the whole point of the pilot mode.
     */
    public PublishResult publish(String workspace, String repoSlug, long prId, Split split,
                                 CommentRenderer.SummaryContext summaryContext) throws HttpCallException {

        if (!reviewMode.postsComments()) {

            LOG.info("DRY_RUN: {} inline comment(s) and a summary were prepared for {}/{} PR {} but nothing "
                    + "was posted.", split.inline().size(), workspace, repoSlug, prId);
            return PublishResult.nothingPosted();
        }

        List<PullRequestComment> existing = bitbucketClient.listComments(workspace, repoSlug, prId);
        Set<String> alreadyPosted = existingFingerprints(existing);
        List<Finding> posted = postInlineComments(workspace, repoSlug, prId, split.inline(), alreadyPosted);
        long summaryCommentId = upsertSummary(workspace, repoSlug, prId, existing, summaryContext);
        return new PublishResult(posted, summaryCommentId);
    }

    private Set<String> existingFingerprints(List<PullRequestComment> existing) {

        List<String> bodies = new ArrayList<>(existing.size());
        for (PullRequestComment comment : existing) {

            if (!comment.deleted()) {

                bodies.add(comment.rawContent());
            }
        }
        return CommentMarkers.extractFingerprints(bodies);
    }

    private List<Finding> postInlineComments(String workspace, String repoSlug, long prId,
                                             List<Finding> inline, Set<String> alreadyPosted)
            throws HttpCallException {

        List<Finding> posted = new ArrayList<>();
        for (Finding finding : inline) {

            if (alreadyPosted.contains(finding.fingerprint())) {

                LOG.info("Skipping '{}' at {}:{} — fingerprint {} is already on the pull request.",
                        finding.title(), finding.path(), finding.line(), finding.fingerprint());
                continue;
            }
            PullRequestComment created = bitbucketClient.createInlineComment(
                    workspace, repoSlug, prId, renderer.renderInline(finding), finding.path(), finding.line());
            posted.add(finding.withPosted(true, created.id()));
        }
        return posted;
    }

    private long upsertSummary(String workspace, String repoSlug, long prId, List<PullRequestComment> existing,
                               CommentRenderer.SummaryContext summaryContext) throws HttpCallException {

        String body = renderer.renderSummary(summaryContext);
        Optional<PullRequestComment> current = findSummaryComment(existing);
        if (current.isPresent()) {

            PullRequestComment updated = bitbucketClient.updateComment(
                    workspace, repoSlug, prId, current.get().id(), body);
            return updated.id();
        }
        PullRequestComment created = bitbucketClient.createComment(workspace, repoSlug, prId, body);
        return created.id();
    }

    private Optional<PullRequestComment> findSummaryComment(List<PullRequestComment> existing) {

        for (PullRequestComment comment : existing) {

            if (!comment.deleted() && CommentMarkers.isSummaryComment(comment.rawContent())) {

                return Optional.of(comment);
            }
        }
        return Optional.empty();
    }

    /** COMMENT_AND_INSIGHTS only. Failures here are logged, never fatal to an otherwise good review. */
    public void publishCodeInsights(String workspace, String repoSlug, String commitHash, List<Finding> findings) {

        if (!reviewMode.publishesInsights()) {

            return;
        }
        try {

            String result = findings.isEmpty() ? "PASSED" : "FAILED";
            bitbucketClient.putCodeInsightsReport(workspace, repoSlug, commitHash, INSIGHTS_REPORT_KEY,
                    "Krista AI code review", CommentRenderer.HUMAN_REVIEW_NOTICE, result, findings.size());
            bitbucketClient.postCodeInsightsAnnotations(workspace, repoSlug, commitHash, INSIGHTS_REPORT_KEY,
                    toAnnotations(findings));
        }
        catch (HttpCallException insightsFailure) {

            LOG.error("Code Insights publication failed for {}/{} at {} — the comments were still posted.",
                    workspace, repoSlug, commitHash, insightsFailure);
        }
    }

    private List<Map<String, Object>> toAnnotations(List<Finding> findings) {

        List<Map<String, Object>> annotations = new ArrayList<>(findings.size());
        for (Finding finding : findings) {

            Map<String, Object> annotation = new LinkedHashMap<>();
            annotation.put("external_id", "ai-review-" + finding.fingerprint());
            annotation.put("annotation_type", "security".equals(finding.category()) ? "VULNERABILITY" : "BUG");
            annotation.put("summary", finding.title());
            annotation.put("details", finding.explanation());
            annotation.put("severity", finding.severity().name());
            annotation.put("path", finding.path());
            if (finding.line() > 0) {

                annotation.put("line", finding.line());
            }
            annotations.add(annotation);
        }
        return annotations;
    }

    /** Findings partitioned by whether they may be posted inline. */
    public record Split(List<Finding> inline, List<Finding> summaryOnly) {

        public Split {

            inline = List.copyOf(inline);
            summaryOnly = List.copyOf(summaryOnly);
        }

        public List<Finding> all() {

            List<Finding> combined = new ArrayList<>(inline);
            combined.addAll(summaryOnly);
            return combined;
        }
    }

    public record PublishResult(List<Finding> postedInline, long summaryCommentId) {

        public PublishResult {

            postedInline = List.copyOf(postedInline);
        }

        public static PublishResult nothingPosted() {

            return new PublishResult(List.of(), 0L);
        }
    }
}
