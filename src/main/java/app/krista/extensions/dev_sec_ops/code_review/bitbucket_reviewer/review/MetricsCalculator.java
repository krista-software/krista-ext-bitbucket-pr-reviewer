package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestComment;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentMarkers;

/**
 * Aggregates stored records into {@link ReviewMetrics}.
 *
 * The resolved-vs-open rate is the one figure that cannot come from the store: whether a human
 * resolved an AI comment is state that only lives on the pull request. It is read live, and if
 * Bitbucket is unreachable the rate is reported as unavailable rather than as a misleading zero.
 */
public final class MetricsCalculator {

    private static final Logger LOG = LoggerFactory.getLogger(MetricsCalculator.class);

    private final ReviewStore reviewStore;
    private final BitbucketClient bitbucketClient;
    private final LanguageDetector languageDetector;
    private final String workspace;
    private final double monthlyBudgetUsd;

    public MetricsCalculator(ReviewStore reviewStore, BitbucketClient bitbucketClient,
                             LanguageDetector languageDetector, String workspace, double monthlyBudgetUsd) {

        this.reviewStore = reviewStore;
        this.bitbucketClient = bitbucketClient;
        this.languageDetector = languageDetector;
        this.workspace = workspace;
        this.monthlyBudgetUsd = monthlyBudgetUsd;
    }

    public ReviewMetrics calculate(long sinceEpochMillis, String repositorySlugFilter) {

        List<ReviewRecord> records = filter(reviewStore.findSince(sinceEpochMillis), repositorySlugFilter);

        Counters counters = new Counters();
        for (ReviewRecord record : records) {

            counters.accept(record, languageDetector);
        }

        ResolvedRate resolved = resolvedRate(records);
        double monthToDate = monthToDateCost();

        return new ReviewMetrics(
                sinceEpochMillis,
                repositorySlugFilter,
                counters.distinctPullRequests.size(),
                counters.succeeded,
                counters.failed,
                counters.skipped,
                counters.findingsTotal,
                counters.bySeverity,
                counters.byCategory,
                counters.byLanguage,
                counters.bySkipReason,
                resolved.posted(),
                resolved.resolved(),
                resolved.posted() - resolved.resolved(),
                resolved.percent(),
                resolved.available(),
                counters.totalCostUsd,
                monthToDate,
                monthlyBudgetUsd,
                monthlyBudgetUsd > 0.0d ? Math.max(0.0d, monthlyBudgetUsd - monthToDate) : 0.0d,
                counters.inputTokens,
                counters.outputTokens);
    }

    private double monthToDateCost() {

        long startOfMonth = BudgetGuard.startOfMonthUtc(System.currentTimeMillis());
        double total = 0.0d;
        for (ReviewRecord record : reviewStore.findSince(startOfMonth)) {

            total += record.costUsd();
        }
        return total;
    }

    private List<ReviewRecord> filter(List<ReviewRecord> records, String repositorySlugFilter) {

        if (repositorySlugFilter == null || repositorySlugFilter.isBlank()) {

            return records;
        }
        return records.stream()
                .filter(record -> repositorySlugFilter.equalsIgnoreCase(record.repoSlug()))
                .toList();
    }

    /**
     * Counts how many of the bot's own fingerprinted comments a human has resolved.
     *
     * Only comments carrying an {@code ai-review:fp} marker count, so unrelated human discussion
     * never inflates or deflates the number.
     */
    private ResolvedRate resolvedRate(List<ReviewRecord> records) {

        if (bitbucketClient == null) {

            return ResolvedRate.unavailable();
        }
        Set<String> seenPullRequests = new HashSet<>();
        int posted = 0;
        int resolved = 0;
        boolean anySucceeded = false;

        for (ReviewRecord record : records) {

            if (!"REVIEWED".equals(record.status()) || record.findingsPosted() == 0) {

                continue;
            }
            String pullRequestKey = record.repoFullName() + "#" + record.prId();
            if (!seenPullRequests.add(pullRequestKey)) {

                continue;
            }
            try {

                for (PullRequestComment comment : bitbucketClient.listComments(
                        workspace, record.repoSlug(), record.prId())) {

                    if (comment.deleted() || !isAiComment(comment)) {

                        continue;
                    }
                    posted++;
                    if (comment.resolved()) {

                        resolved++;
                    }
                }
                anySucceeded = true;
            }
            catch (HttpCallException unreachable) {

                LOG.warn("Could not read comment state for {} PR {}; the resolved rate will be reported as "
                        + "unavailable. Reason: {}", record.repoSlug(), record.prId(), unreachable.getMessage());
            }
        }
        if (!anySucceeded && posted == 0) {

            return seenPullRequests.isEmpty() ? ResolvedRate.empty() : ResolvedRate.unavailable();
        }
        double percent = posted == 0 ? 0.0d : (resolved * 100.0d) / posted;
        return new ResolvedRate(posted, resolved, percent, true);
    }

    private boolean isAiComment(PullRequestComment comment) {

        String body = comment.rawContent();
        if (body == null) {

            return false;
        }
        return !CommentMarkers.extractFingerprints(List.of(body)).isEmpty();
    }

    private static final class Counters {

        private final Set<String> distinctPullRequests = new HashSet<>();
        private final Map<String, Integer> bySeverity = new LinkedHashMap<>();
        private final Map<String, Integer> byCategory = new TreeMap<>();
        private final Map<String, Integer> byLanguage = new TreeMap<>();
        private final Map<String, Integer> bySkipReason = new TreeMap<>();
        private int succeeded;
        private int failed;
        private int skipped;
        private int findingsTotal;
        private double totalCostUsd;
        private long inputTokens;
        private long outputTokens;

        void accept(ReviewRecord record, LanguageDetector languageDetector) {

            totalCostUsd += record.costUsd();
            inputTokens += record.inputTokens();
            outputTokens += record.outputTokens();

            switch (record.status()) {

                case "REVIEWED" -> {

                    succeeded++;
                    distinctPullRequests.add(record.repoFullName() + "#" + record.prId());
                    countFindings(record, languageDetector);
                }
                case "FAILED" -> failed++;
                case "SKIPPED_INELIGIBLE", "SKIPPED_DUPLICATE" -> {

                    skipped++;
                    String reason = record.skipReason() == null ? record.status() : record.skipReason();
                    bySkipReason.merge(reason, 1, Integer::sum);
                }
                default -> {

                    // SUPERSEDED and anything newer: counted in neither success nor failure.
                }
            }
        }

        private void countFindings(ReviewRecord record, LanguageDetector languageDetector) {

            for (Finding finding : record.findings()) {

                findingsTotal++;
                bySeverity.merge(finding.severity().name(), 1, Integer::sum);
                byCategory.merge(finding.category(), 1, Integer::sum);
                byLanguage.merge(languageDetector.detect(finding.path()).displayName(), 1, Integer::sum);
            }
        }
    }

    private record ResolvedRate(int posted, int resolved, double percent, boolean available) {

        static ResolvedRate unavailable() {

            return new ResolvedRate(0, 0, 0.0d, false);
        }

        static ResolvedRate empty() {

            return new ResolvedRate(0, 0, 0.0d, true);
        }
    }
}
