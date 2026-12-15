package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.LinkedHashMap;
import java.util.Map;

/** Aggregated review statistics for a window, including the resolved-comment precision proxy. */
public record ReviewMetrics(long since,
                            String repository,
                            int pullRequestsReviewed,
                            int reviewsSucceeded,
                            int reviewsFailed,
                            int reviewsSkipped,
                            int findingsTotal,
                            Map<String, Integer> findingsBySeverity,
                            Map<String, Integer> findingsByCategory,
                            Map<String, Integer> findingsByLanguage,
                            Map<String, Integer> skippedByReason,
                            int commentsPosted,
                            int commentsResolved,
                            int commentsOpen,
                            double resolvedRatePercent,
                            boolean resolvedRateAvailable,
                            double totalCostUsd,
                            double monthToDateCostUsd,
                            double monthlyBudgetUsd,
                            double budgetRemainingUsd,
                            long totalInputTokens,
                            long totalOutputTokens) {

    public ReviewMetrics {

        findingsBySeverity = new LinkedHashMap<>(findingsBySeverity);
        findingsByCategory = new LinkedHashMap<>(findingsByCategory);
        findingsByLanguage = new LinkedHashMap<>(findingsByLanguage);
        skippedByReason = new LinkedHashMap<>(skippedByReason);
    }
}
