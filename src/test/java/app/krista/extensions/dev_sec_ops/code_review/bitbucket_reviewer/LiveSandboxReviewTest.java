package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.AttributeKeys;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.InMemoryReviewStore;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRequest;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewPipelineFactory;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Opt-in live review of a real sandbox pull request, in DRY_RUN so it cannot comment on anything.
 *
 * Excluded from {@code gradle test} by the {@code live} tag. To run it:
 *
 * <pre>
 * export BB_PR_REVIEWER_LIVE_WORKSPACE=syncappinc
 * export BB_PR_REVIEWER_LIVE_REPO=sandbox-repo
 * export BB_PR_REVIEWER_LIVE_PR_ID=1
 * export BB_PR_REVIEWER_LIVE_EMAIL=bot@example.com
 * export BB_PR_REVIEWER_LIVE_TOKEN=...            # Bitbucket API token, never an app password
 * export BB_PR_REVIEWER_LIVE_ANTHROPIC_KEY=...
 * gradle test -PwithLive --tests '*LiveSandboxReviewTest*'
 * </pre>
 */
@Tag("live")
@EnabledIfEnvironmentVariable(named = "BB_PR_REVIEWER_LIVE_TOKEN", matches = ".+")
class LiveSandboxReviewTest {

    @Test
    @DisplayName("Reviews a real sandbox pull request in DRY_RUN and posts nothing")
    void reviewsRealPullRequestWithoutPosting() {

        String workspace = env("BB_PR_REVIEWER_LIVE_WORKSPACE");
        String repo = env("BB_PR_REVIEWER_LIVE_REPO");
        long prId = Long.parseLong(env("BB_PR_REVIEWER_LIVE_PR_ID"));
        String email = env("BB_PR_REVIEWER_LIVE_EMAIL");
        String token = env("BB_PR_REVIEWER_LIVE_TOKEN");
        String anthropicKey = env("BB_PR_REVIEWER_LIVE_ANTHROPIC_KEY");

        ReviewSettings settings = ReviewSettings.from(Map.of(
                AttributeKeys.WORKSPACE, workspace,
                AttributeKeys.ANTHROPIC_API_KEY, anthropicKey,
                AttributeKeys.MODEL, AttributeKeys.DEFAULT_MODEL,
                // DRY_RUN is not negotiable here: a live test must never write to a real pull request.
                AttributeKeys.REVIEW_MODE, "DRY_RUN",
                AttributeKeys.MINIMUM_SEVERITY, "MEDIUM",
                AttributeKeys.MINIMUM_CONFIDENCE, 0.7d,
                AttributeKeys.MAX_FINDINGS, 10.0d,
                AttributeKeys.EXCLUDED_PATH_GLOBS, AttributeKeys.DEFAULT_EXCLUDED_GLOBS,
                AttributeKeys.MAX_DIFF_LINES, 3000.0d));

        BitbucketClient bitbucketClient = ReviewPipelineFactory.bitbucketClient(
                BitbucketClient.DEFAULT_BASE_URL,
                () -> BitbucketPrReviewerAttributes.basicAuthHeader(email, token));
        AnthropicClient anthropicClient = ReviewPipelineFactory.anthropicClient(
                AnthropicClient.DEFAULT_BASE_URL, anthropicKey);
        InMemoryReviewStore store = new InMemoryReviewStore();

        ReviewRequest request = new ReviewRequest(ReviewRequest.EVENT_MANUAL, workspace, repo,
                workspace + "/" + repo, prId, null, true);

        ReviewOutcome outcome = ReviewPipelineFactory
                .build(settings, bitbucketClient, anthropicClient, store, null, email)
                .review(request, () -> false);

        assertNotNull(outcome);
        assertTrue(outcome instanceof ReviewOutcome.Reviewed
                        || outcome instanceof ReviewOutcome.SkippedIneligible,
                "a live sandbox review should complete or skip cleanly, was: " + outcome);
        assertTrue(store.size() > 0, "the review record must have been stored");
    }

    private String env(String name) {

        String value = System.getenv(name);
        if (value == null || value.isBlank()) {

            throw new IllegalStateException("Live test requires the environment variable " + name);
        }
        return value;
    }
}
