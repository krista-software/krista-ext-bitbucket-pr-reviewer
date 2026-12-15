package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentMarkers;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport.FakeHttpServer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Metrics aggregation, including the live resolved-vs-open precision proxy. */
class MetricsCalculatorTest {

    private FakeHttpServer server;
    private InMemoryReviewStore store;

    @BeforeEach
    void start() throws IOException {

        server = new FakeHttpServer();
        store = new InMemoryReviewStore();
    }

    @AfterEach
    void stop() {

        server.close();
    }

    private BitbucketClient client() {

        return new BitbucketClient(server.baseUrl() + "/2.0", () -> "Basic x",
                new HttpTransport(), RetryHelper.withoutDelays());
    }

    private MetricsCalculator calculator() {

        return new MetricsCalculator(store, client(), new LanguageDetector(), "syncappinc", 100.0d);
    }

    @Test
    @DisplayName("Counts reviews, findings by severity/category/language, and cost")
    void aggregatesStoredRecords() {

        server.on("GET", "/comments", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"values\":[]}"));
        store.save(reviewed("global-services", 1, List.of(
                finding("A.java", Severity.CRITICAL, "security"),
                finding("b.ts", Severity.HIGH, "correctness")), 1.25d));
        store.save(reviewed("webmono", 2, List.of(
                finding("c.py", Severity.MEDIUM, "correctness")), 0.75d));
        store.save(skipped("global-services", 3, "DRAFT"));
        store.save(failed("global-services", 4));

        ReviewMetrics metrics = calculator().calculate(0L, null);

        assertEquals(2, metrics.pullRequestsReviewed());
        assertEquals(2, metrics.reviewsSucceeded());
        assertEquals(1, metrics.reviewsFailed());
        assertEquals(1, metrics.reviewsSkipped());
        assertEquals(3, metrics.findingsTotal());
        assertEquals(1, metrics.findingsBySeverity().get("CRITICAL"));
        assertEquals(1, metrics.findingsBySeverity().get("HIGH"));
        assertEquals(2, metrics.findingsByCategory().get("correctness"));
        assertEquals(1, metrics.findingsByLanguage().get("Java"));
        assertEquals(1, metrics.findingsByLanguage().get("TypeScript / Angular"));
        assertEquals(1, metrics.findingsByLanguage().get("Python"));
        assertEquals(1, metrics.skippedByReason().get("DRAFT"));
        assertEquals(2.0d, metrics.totalCostUsd(), 0.0001d);
        assertEquals(100.0d, metrics.monthlyBudgetUsd(), 0.0001d);
    }

    @Test
    @DisplayName("The resolved rate counts only AI-fingerprinted comments")
    void resolvedRateCountsOnlyAiComments() {

        String resolvedFp = CommentMarkers.marker("aaaaaaaaaaaaaaaa");
        String openFp = CommentMarkers.marker("bbbbbbbbbbbbbbbb");
        server.on("GET", "/comments", request -> FakeHttpServer.Reply.json(200, """
                {"page":1,"values":[
                  {"id":1,"content":{"raw":"%s\\nAI finding one"},"user":{"account_id":"bot"},
                   "deleted":false,"resolution":{"type":"comment_resolution"}},
                  {"id":2,"content":{"raw":"%s\\nAI finding two"},"user":{"account_id":"bot"},
                   "deleted":false},
                  {"id":3,"content":{"raw":"A human asking a question"},"user":{"account_id":"human"},
                   "deleted":false}
                ]}
                """.formatted(resolvedFp, openFp)));
        store.save(reviewedWithPosted("global-services", 1, 2));

        ReviewMetrics metrics = calculator().calculate(0L, null);

        assertTrue(metrics.resolvedRateAvailable());
        assertEquals(2, metrics.commentsPosted(), "the human comment is not counted");
        assertEquals(1, metrics.commentsResolved());
        assertEquals(1, metrics.commentsOpen());
        assertEquals(50.0d, metrics.resolvedRatePercent(), 0.0001d);
    }

    @Test
    @DisplayName("When Bitbucket is unreachable the rate is unavailable, not a misleading zero")
    void unreachableBitbucketMarksTheRateUnavailable() {

        server.on("GET", "/comments", request -> FakeHttpServer.Reply.unauthorized());
        store.save(reviewedWithPosted("global-services", 1, 2));

        ReviewMetrics metrics = calculator().calculate(0L, null);

        assertFalse(metrics.resolvedRateAvailable());
        assertEquals(0.0d, metrics.resolvedRatePercent(), 0.0001d);
    }

    @Test
    @DisplayName("A repository filter narrows the aggregation")
    void repositoryFilterNarrowsResults() {

        server.on("GET", "/comments", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"values\":[]}"));
        store.save(reviewed("global-services", 1, List.of(finding("A.java", Severity.HIGH, "security")), 1.0d));
        store.save(reviewed("webmono", 2, List.of(finding("b.ts", Severity.HIGH, "security")), 2.0d));

        ReviewMetrics metrics = calculator().calculate(0L, "webmono");

        assertEquals(1, metrics.reviewsSucceeded());
        assertEquals(2.0d, metrics.totalCostUsd(), 0.0001d);
    }

    @Test
    @DisplayName("Records older than the Since cutoff are excluded")
    void sinceCutoffIsApplied() {

        server.on("GET", "/comments", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"values\":[]}"));
        long now = System.currentTimeMillis();
        store.save(withStartedAt(reviewed("global-services", 1, List.of(), 1.0d),
                now - Duration.ofDays(10).toMillis()));
        store.save(withStartedAt(reviewed("global-services", 2, List.of(), 1.0d), now));

        ReviewMetrics metrics = calculator().calculate(now - Duration.ofDays(1).toMillis(), null);

        assertEquals(1, metrics.reviewsSucceeded());
    }

    @Test
    @DisplayName("Records past the 90-day retention window are purged on write")
    void retentionWindowIsEnforced() {

        long old = System.currentTimeMillis() - Duration.ofDays(ReviewStore.RETENTION_DAYS + 5).toMillis();
        store.save(withStartedAt(reviewed("global-services", 1, List.of(), 1.0d), old));
        store.save(reviewed("global-services", 2, List.of(), 1.0d));

        assertEquals(1, store.size(), "the expired record must have been purged");
    }

    // ---------------------------------------------------------------- builders

    private Finding finding(String path, Severity severity, String category) {

        return new Finding(path, 10, severity, category, "t", "e", "f", "s", 0.9d, "fp", true, 1L);
    }

    private ReviewRecord reviewed(String repo, long prId, List<Finding> findings, double cost) {

        long now = System.currentTimeMillis();
        return new ReviewRecord("syncappinc/" + repo + "#" + prId + "#c", "syncappinc/" + repo, repo,
                prId, null, null, "c" + prId, "main", "REVIEWED", null, null, "claude-opus-5-5",
                "COMMENT", 1, 0, false, findings.size(), findings.size(), findings.size(), findings,
                List.of(), List.of(), null, 100L, 50L, 10L, 20L, cost, 10L, now, now);
    }

    private ReviewRecord reviewedWithPosted(String repo, long prId, int posted) {

        long now = System.currentTimeMillis();
        return new ReviewRecord("syncappinc/" + repo + "#" + prId + "#c", "syncappinc/" + repo, repo,
                prId, null, null, "c", "main", "REVIEWED", null, null, "claude-opus-5-5", "COMMENT",
                1, 0, false, posted, posted, posted, List.of(), List.of(), List.of(), null,
                0L, 0L, 0L, 0L, 0.0d, 10L, now, now);
    }

    private ReviewRecord skipped(String repo, long prId, String reason) {

        long now = System.currentTimeMillis();
        return new ReviewRecord("syncappinc/" + repo + "#" + prId + "#c", "syncappinc/" + repo, repo,
                prId, null, null, "c", null, "SKIPPED_INELIGIBLE", reason, null, "claude-opus-5-5",
                "COMMENT", 0, 0, false, 0, 0, 0, List.of(), List.of(), List.of(), null,
                0L, 0L, 0L, 0L, 0.0d, 1L, now, now);
    }

    private ReviewRecord failed(String repo, long prId) {

        long now = System.currentTimeMillis();
        return new ReviewRecord("syncappinc/" + repo + "#" + prId + "#c", "syncappinc/" + repo, repo,
                prId, null, null, "c", null, "FAILED", null, "boom", "claude-opus-5-5", "COMMENT",
                0, 0, false, 0, 0, 0, List.of(), List.of(), List.of(), null,
                0L, 0L, 0L, 0L, 0.0d, 1L, now, now);
    }

    private ReviewRecord withStartedAt(ReviewRecord record, long startedAt) {

        return new ReviewRecord(record.key(), record.repoFullName(), record.repoSlug(), record.prId(),
                record.pullRequestUrl(), record.pullRequestTitle(), record.commitHash(),
                record.destinationBranch(), record.status(), record.skipReason(), record.failureReason(),
                record.model(), record.reviewMode(), record.filesReviewed(), record.filesSkipped(),
                record.truncated(), record.findingsFound(), record.findingsVerified(),
                record.findingsPosted(), record.findings(), record.fingerprints(),
                record.postedCommentIds(), record.summaryCommentId(), record.inputTokens(),
                record.outputTokens(), record.cacheReadTokens(), record.cacheWriteTokens(),
                record.costUsd(), record.durationMs(), startedAt, startedAt);
    }
}
