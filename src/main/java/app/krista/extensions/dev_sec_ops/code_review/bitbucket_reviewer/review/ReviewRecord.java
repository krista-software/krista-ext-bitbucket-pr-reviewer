package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.List;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;

/** The persisted outcome of one review. Retained 90 days; see {@link ReviewStore}. */
public record ReviewRecord(String key,
                           String repoFullName,
                           String repoSlug,
                           long prId,
                           String pullRequestUrl,
                           String pullRequestTitle,
                           String commitHash,
                           String destinationBranch,
                           String status,
                           String skipReason,
                           String failureReason,
                           String model,
                           String reviewMode,
                           int filesReviewed,
                           int filesSkipped,
                           boolean truncated,
                           int findingsFound,
                           int findingsVerified,
                           int findingsPosted,
                           List<Finding> findings,
                           List<String> fingerprints,
                           List<Long> postedCommentIds,
                           Long summaryCommentId,
                           long inputTokens,
                           long outputTokens,
                           long cacheReadTokens,
                           long cacheWriteTokens,
                           double costUsd,
                           long durationMs,
                           long startedAt,
                           long completedAt) {

    public ReviewRecord {

        findings = List.copyOf(findings);
        fingerprints = List.copyOf(fingerprints);
        postedCommentIds = List.copyOf(postedCommentIds);
    }
}
