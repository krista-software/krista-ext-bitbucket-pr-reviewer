package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.transform;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities.CodeReview;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities.CodeReviewMetrics;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities.WebhookRegistrationEntity;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.WebhookRegistration;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewMetrics;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRecord;

/** Maps internal records onto the catalog entities. Typed output, never a raw payload passthrough. */
public final class CodeReviewTransformer {

    private CodeReviewTransformer() {

        throw new AssertionError("utility class");
    }

    public static CodeReview toEntity(ReviewRecord record) {

        CodeReview entity = new CodeReview();
        entity.key = record.key();
        entity.repository = record.repoSlug();
        entity.pullRequestId = (double) record.prId();
        entity.pullRequestUrl = record.pullRequestUrl();
        entity.pullRequestTitle = record.pullRequestTitle();
        entity.commitHash = record.commitHash();
        entity.destinationBranch = record.destinationBranch();
        entity.status = record.status();
        entity.skipReason = record.skipReason();
        entity.failureReason = record.failureReason();
        entity.model = record.model();
        entity.reviewMode = record.reviewMode();
        entity.filesReviewed = (double) record.filesReviewed();
        entity.filesSkipped = (double) record.filesSkipped();
        entity.truncated = record.truncated();
        entity.findingsFound = (double) record.findingsFound();
        entity.findingsVerified = (double) record.findingsVerified();
        entity.findingsPosted = (double) record.findingsPosted();
        entity.findings = toFindingRows(record.findings());
        entity.summaryCommentId = record.summaryCommentId() == null
                ? null : record.summaryCommentId().doubleValue();
        entity.postedCommentIds = toStrings(record.postedCommentIds());
        entity.inputTokens = (double) record.inputTokens();
        entity.outputTokens = (double) record.outputTokens();
        entity.cacheReadTokens = (double) record.cacheReadTokens();
        entity.cacheWriteTokens = (double) record.cacheWriteTokens();
        entity.costUsd = record.costUsd();
        entity.durationMs = (double) record.durationMs();
        entity.startedAt = record.startedAt();
        entity.completedAt = record.completedAt();
        return entity;
    }

    public static List<CodeReview> toEntities(List<ReviewRecord> records) {

        List<CodeReview> entities = new ArrayList<>(records.size());
        for (ReviewRecord record : records) {

            entities.add(toEntity(record));
        }
        return entities;
    }

    public static CodeReviewMetrics toEntity(ReviewMetrics metrics) {

        CodeReviewMetrics entity = new CodeReviewMetrics();
        entity.window = "since=" + metrics.since() + ";repo="
                + (metrics.repository() == null || metrics.repository().isBlank() ? "all" : metrics.repository());
        entity.since = metrics.since();
        entity.repository = metrics.repository();
        entity.pullRequestsReviewed = (double) metrics.pullRequestsReviewed();
        entity.reviewsSucceeded = (double) metrics.reviewsSucceeded();
        entity.reviewsFailed = (double) metrics.reviewsFailed();
        entity.reviewsSkipped = (double) metrics.reviewsSkipped();
        entity.findingsTotal = (double) metrics.findingsTotal();
        entity.findingsBySeverity = toCountRows("Severity", metrics.findingsBySeverity());
        entity.findingsByCategory = toCountRows("Category", metrics.findingsByCategory());
        entity.findingsByLanguage = toCountRows("Language", metrics.findingsByLanguage());
        entity.skippedByReason = toCountRows("Reason", metrics.skippedByReason());
        entity.commentsPosted = (double) metrics.commentsPosted();
        entity.commentsResolved = (double) metrics.commentsResolved();
        entity.commentsOpen = (double) metrics.commentsOpen();
        entity.resolvedRatePercent = metrics.resolvedRatePercent();
        entity.resolvedRateAvailable = metrics.resolvedRateAvailable();
        entity.totalCostUsd = metrics.totalCostUsd();
        entity.monthToDateCostUsd = metrics.monthToDateCostUsd();
        entity.monthlyBudgetUsd = metrics.monthlyBudgetUsd();
        entity.budgetRemainingUsd = metrics.budgetRemainingUsd();
        entity.totalInputTokens = (double) metrics.totalInputTokens();
        entity.totalOutputTokens = (double) metrics.totalOutputTokens();
        return entity;
    }

    public static WebhookRegistrationEntity toEntity(WebhookRegistration registration, String workspace) {

        WebhookRegistrationEntity entity = new WebhookRegistrationEntity();
        entity.uuid = registration.uuid();
        entity.url = registration.url();
        entity.description = registration.description();
        entity.active = registration.active();
        entity.subjectType = registration.subjectType();
        entity.workspace = workspace;
        entity.events = registration.events();
        entity.createdAt = System.currentTimeMillis();
        return entity;
    }

    private static List<Map<String, Object>> toFindingRows(List<Finding> findings) {

        List<Map<String, Object>> rows = new ArrayList<>(findings.size());
        for (Finding finding : findings) {

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("Path", finding.path());
            row.put("Line", (double) finding.line());
            row.put("Severity", finding.severity().name());
            row.put("Category", finding.category());
            row.put("Title", finding.title());
            row.put("Explanation", finding.explanation());
            row.put("FailureScenario", finding.failureScenario());
            row.put("SuggestedFix", finding.suggestedFix());
            row.put("Confidence", finding.confidence());
            row.put("Fingerprint", finding.fingerprint());
            row.put("Posted", finding.postedInline());
            row.put("CommentId", finding.commentId() == null ? null : finding.commentId().doubleValue());
            rows.add(row);
        }
        return rows;
    }

    private static List<Map<String, Object>> toCountRows(String keyName, Map<String, Integer> counts) {

        List<Map<String, Object>> rows = new ArrayList<>(counts.size());
        counts.forEach((key, count) -> {

            Map<String, Object> row = new LinkedHashMap<>();
            row.put(keyName, key);
            row.put("Count", (double) count);
            rows.add(row);
        });
        return rows;
    }

    private static List<String> toStrings(List<Long> values) {

        List<String> strings = new ArrayList<>(values.size());
        for (Long value : values) {

            strings.add(String.valueOf(value));
        }
        return strings;
    }
}
