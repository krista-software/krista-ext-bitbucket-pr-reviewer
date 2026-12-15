package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extension.executor.ExtensionResponse;
import app.krista.extension.executor.ExtensionResponseBuilder;
import app.krista.extension.executor.Invoker;
import app.krista.extension.impl.anno.Attribute;
import app.krista.extension.impl.anno.CatalogRequest;
import app.krista.extension.impl.anno.Domain;
import app.krista.extension.impl.anno.Field;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.audit.BitbucketPrReviewerAuditService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities.CodeReview;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.transform.CodeReviewTransformer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.MetricsCalculator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewMetrics;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRecord;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRequest;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/** Code Review area — manual review trigger plus the read-side requests over stored reviews. */
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
public class CodeReviewArea {

    private static final Logger LOG = LoggerFactory.getLogger(CodeReviewArea.class);
    private static final String AREA = "Code Review";

    private static final String REVIEW_PULL_REQUEST = "Review Pull Request";
    private static final String GET_REVIEW = "Get Review";
    private static final String LIST_RECENT_REVIEWS = "List Recent Reviews";
    private static final String GET_REVIEW_METRICS = "Get Review Metrics";

    private final ReviewService reviewService;
    private final BitbucketPrReviewerAuditService auditService;
    private final String invokerId;

    @Inject
    public CodeReviewArea(ReviewService reviewService, BitbucketPrReviewerAuditService auditService,
                          Invoker invoker) {

        this.reviewService = reviewService;
        this.auditService = auditService;
        this.invokerId = invoker.getInvokerId();
    }

    // ------------------------------------------------------------------ Review Pull Request

    @CatalogRequest(
            id = "localDomainRequest_2d83b7e1-4f06-49a5-8c7d-61ba0e932f84",
            name = REVIEW_PULL_REQUEST,
            description = "Review a pull request now, using the same pipeline as the webhook. Never "
                    + "approves, merges or declines — it only comments.",
            area = AREA,
            type = CatalogRequest.Type.CHANGE_SYSTEM)
    @Field.Desc(name = "Review", type = "Entity(Code Review)", required = false)
    @Field.Text(name = "Status", required = false)
    @Field(name = "Findings Posted", type = "Number", required = false, attributes = {}, options = {})
    @Field(name = "Cost USD", type = "Number", required = false, attributes = {}, options = {})
    public ExtensionResponse reviewPullRequest(
            @Field.Text(name = "Repository Slug", required = true,
                    attributes = {@Attribute(name = "visualWidth", value = "M")}, options = {})
            String repositorySlug,
            @Field(name = "Pull Request Id", type = "Number", required = true,
                    attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
            Double pullRequestId,
            @Field.Boolean(name = "Force", required = false,
                    description = "Ignore the duplicate check and review this commit again.")
            Boolean force) {

        auditService.triggered(invokerId, REVIEW_PULL_REQUEST);
        try {

            ExtensionResponse response = runManualReview(repositorySlug, pullRequestId, force);
            auditService.success(invokerId, REVIEW_PULL_REQUEST);
            return response;
        }
        catch (RuntimeException failure) {

            auditService.failure(invokerId, REVIEW_PULL_REQUEST, failure);
            LOG.error("Manual review of {} PR {} failed", repositorySlug, pullRequestId, failure);
            return new ExtensionResponseBuilder()
                    .failure("Review failed: " + failure.getMessage(), failure)
                    .build();
        }
    }

    private ExtensionResponse runManualReview(String repositorySlug, Double pullRequestId, Boolean force) {

        String validationError = validateReviewInputs(repositorySlug, pullRequestId);
        if (validationError != null) {

            return new ExtensionResponseBuilder().failure(validationError).build();
        }
        ReviewSettings settings = reviewService.settings();
        long prId = pullRequestId.longValue();
        String slug = repositorySlug.trim();
        ReviewRequest request = new ReviewRequest(ReviewRequest.EVENT_MANUAL, settings.workspace(), slug,
                settings.workspace() + "/" + slug, prId, null, Boolean.TRUE.equals(force));

        ReviewOutcome outcome = reviewService.reviewNow(request);
        return toResponse(outcome, request);
    }

    private ExtensionResponse toResponse(ReviewOutcome outcome, ReviewRequest request) {

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("Status", outcome.statusLabel());
        out.put("Findings Posted", postedCount(outcome));
        out.put("Cost USD", costOf(outcome));
        latestRecord(request).ifPresent(record -> out.put("Review", CodeReviewTransformer.toEntity(record)));

        return switch (outcome) {

            case ReviewOutcome.Failed failed -> new ExtensionResponseBuilder()
                    .failure("Review failed: " + failed.reason())
                    .build();
            case ReviewOutcome.Reviewed ignored -> new ExtensionResponseBuilder().success(out).build();
            case ReviewOutcome.SkippedIneligible ignored -> new ExtensionResponseBuilder().success(out).build();
            case ReviewOutcome.SkippedDuplicate ignored -> new ExtensionResponseBuilder().success(out).build();
            case ReviewOutcome.Superseded ignored -> new ExtensionResponseBuilder().success(out).build();
        };
    }

    private Optional<ReviewRecord> latestRecord(ReviewRequest request) {

        List<ReviewRecord> history = reviewService.reviewStore()
                .findByPullRequest(request.repoFullName(), request.prId());
        return history.isEmpty() ? Optional.empty() : Optional.of(history.get(0));
    }

    private Double postedCount(ReviewOutcome outcome) {

        return outcome instanceof ReviewOutcome.Reviewed reviewed ? (double) reviewed.posted() : 0.0d;
    }

    private Double costOf(ReviewOutcome outcome) {

        return outcome instanceof ReviewOutcome.Reviewed reviewed ? reviewed.costUsd() : 0.0d;
    }

    private String validateReviewInputs(String repositorySlug, Double pullRequestId) {

        if (repositorySlug == null || repositorySlug.isBlank()) {

            return "Repository Slug is required.";
        }
        if (pullRequestId == null || pullRequestId < 1) {

            return "Pull Request Id must be a positive number.";
        }
        return null;
    }

    // ------------------------------------------------------------------ Get Review

    @CatalogRequest(
            id = "localDomainRequest_7b14c0fa-3e92-4d68-85af-02c7916be3d5",
            name = GET_REVIEW,
            description = "Return the most recent stored review for a pull request, with its findings, "
                    + "cost and status.",
            area = AREA,
            type = CatalogRequest.Type.QUERY_SYSTEM)
    @Field.Desc(name = "Review", type = "Entity(Code Review)", required = false)
    @Field.Boolean(name = "Found", required = false)
    public ExtensionResponse getReview(
            @Field.Text(name = "Repository Slug", required = true,
                    attributes = {@Attribute(name = "visualWidth", value = "M")}, options = {})
            String repositorySlug,
            @Field(name = "Pull Request Id", type = "Number", required = true,
                    attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
            Double pullRequestId) {

        auditService.triggered(invokerId, GET_REVIEW);
        try {

            String validationError = validateReviewInputs(repositorySlug, pullRequestId);
            if (validationError != null) {

                return new ExtensionResponseBuilder().failure(validationError).build();
            }
            String repoFullName = reviewService.settings().workspace() + "/" + repositorySlug.trim();
            List<ReviewRecord> history = reviewService.reviewStore()
                    .findByPullRequest(repoFullName, pullRequestId.longValue());

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("Found", !history.isEmpty());
            if (!history.isEmpty()) {

                out.put("Review", CodeReviewTransformer.toEntity(history.get(0)));
            }
            auditService.success(invokerId, GET_REVIEW);
            return new ExtensionResponseBuilder().success(out).build();
        }
        catch (RuntimeException failure) {

            auditService.failure(invokerId, GET_REVIEW, failure);
            LOG.error("Get Review failed for {} PR {}", repositorySlug, pullRequestId, failure);
            return new ExtensionResponseBuilder().failure("Get Review failed: " + failure.getMessage(),
                    failure).build();
        }
    }

    // ------------------------------------------------------------------ List Recent Reviews

    @CatalogRequest(
            id = "localDomainRequest_c5e9281b-6a40-4731-9fd2-8e3074ac1b69",
            name = LIST_RECENT_REVIEWS,
            description = "List stored reviews started on or after a date, newest first, optionally "
                    + "narrowed to one repository.",
            area = AREA,
            type = CatalogRequest.Type.QUERY_SYSTEM)
    @Field.Desc(name = "Reviews", type = "[ Entity(Code Review) ]", required = false)
    @Field(name = "Count", type = "Number", required = false,
            attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
    public ExtensionResponse listRecentReviews(
            @Field.Date(name = "Since", required = true, includeTimeOfDay = true,
                    allowPast = true, allowToday = true, allowFuture = false,
                    attributes = {@Attribute(name = "visualWidth", value = "M")}, options = {})
            Long since,
            @Field.Text(name = "Repository Slug", required = false,
                    attributes = {@Attribute(name = "visualWidth", value = "M")}, options = {})
            String repositorySlug) {

        auditService.triggered(invokerId, LIST_RECENT_REVIEWS);
        try {

            if (since == null) {

                return new ExtensionResponseBuilder().failure("Since is required.").build();
            }
            List<ReviewRecord> records = reviewService.reviewStore().findSince(since);
            List<ReviewRecord> filtered = filterByRepository(records, repositorySlug);
            List<CodeReview> entities = CodeReviewTransformer.toEntities(filtered);

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("Reviews", entities);
            out.put("Count", (double) entities.size());
            auditService.success(invokerId, LIST_RECENT_REVIEWS);
            return new ExtensionResponseBuilder().success(out).build();
        }
        catch (RuntimeException failure) {

            auditService.failure(invokerId, LIST_RECENT_REVIEWS, failure);
            LOG.error("List Recent Reviews failed", failure);
            return new ExtensionResponseBuilder()
                    .failure("List Recent Reviews failed: " + failure.getMessage(), failure).build();
        }
    }

    private List<ReviewRecord> filterByRepository(List<ReviewRecord> records, String repositorySlug) {

        if (repositorySlug == null || repositorySlug.isBlank()) {

            return records;
        }
        String slug = repositorySlug.trim();
        return records.stream().filter(record -> slug.equalsIgnoreCase(record.repoSlug())).toList();
    }

    // ------------------------------------------------------------------ Get Review Metrics

    @CatalogRequest(
            id = "localDomainRequest_90af6d33-17c8-4e52-b0a1-4d6fe29c7580",
            name = GET_REVIEW_METRICS,
            description = "Review volume, findings by severity/category/language, spend against budget, "
                    + "skip counts, and the share of AI comments a human has resolved.",
            area = AREA,
            type = CatalogRequest.Type.QUERY_SYSTEM)
    @Field.Desc(name = "Metrics", type = "Entity(Code Review Metrics)", required = false)
    public ExtensionResponse getReviewMetrics(
            @Field.Date(name = "Since", required = true, includeTimeOfDay = true,
                    allowPast = true, allowToday = true, allowFuture = false,
                    attributes = {@Attribute(name = "visualWidth", value = "M")}, options = {})
            Long since) {

        auditService.triggered(invokerId, GET_REVIEW_METRICS);
        try {

            if (since == null) {

                return new ExtensionResponseBuilder().failure("Since is required.").build();
            }
            ReviewSettings settings = reviewService.settings();
            MetricsCalculator calculator = new MetricsCalculator(reviewService.reviewStore(),
                    reviewService.bitbucketClient(), new LanguageDetector(), settings.workspace(),
                    settings.monthlyBudgetUsd());
            ReviewMetrics metrics = calculator.calculate(since, null);

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("Metrics", CodeReviewTransformer.toEntity(metrics));
            auditService.success(invokerId, GET_REVIEW_METRICS);
            return new ExtensionResponseBuilder().success(out).build();
        }
        catch (RuntimeException failure) {

            auditService.failure(invokerId, GET_REVIEW_METRICS, failure);
            LOG.error("Get Review Metrics failed", failure);
            return new ExtensionResponseBuilder()
                    .failure("Get Review Metrics failed: " + failure.getMessage(), failure).build();
        }
    }
}
