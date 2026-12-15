package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

import java.util.LinkedHashMap;
import java.util.Map;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.AttributeKeys;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.InMemoryReviewStore;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewOrchestrator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewPipelineFactory;

/**
 * Builds the REAL pipeline against the fake servers.
 *
 * Uses {@link ReviewPipelineFactory} — the same assembly production uses — so the tests cannot drift
 * from how the extension actually wires itself together.
 */
public final class PipelineHarness {

    private final Map<String, Object> attributes = new LinkedHashMap<>();
    private final InMemoryReviewStore store = new InMemoryReviewStore();
    private final FakeBitbucket bitbucket;
    private final FakeAnthropic anthropic;

    public PipelineHarness(FakeBitbucket bitbucket, FakeAnthropic anthropic) {

        this.bitbucket = bitbucket;
        this.anthropic = anthropic;
        attributes.put(AttributeKeys.WORKSPACE, FakeBitbucket.WORKSPACE);
        attributes.put(AttributeKeys.WEBHOOK_SECRET, "test-webhook-secret");
        attributes.put(AttributeKeys.ANTHROPIC_API_KEY, "sk-ant-test-key-value-not-real-00000000");
        attributes.put(AttributeKeys.MODEL, AttributeKeys.DEFAULT_MODEL);
        attributes.put(AttributeKeys.REVIEW_MODE, "COMMENT");
        attributes.put(AttributeKeys.MINIMUM_SEVERITY, "MEDIUM");
        attributes.put(AttributeKeys.MINIMUM_CONFIDENCE, 0.7d);
        attributes.put(AttributeKeys.MAX_FINDINGS, 10.0d);
        attributes.put(AttributeKeys.EXCLUDED_PATH_GLOBS, AttributeKeys.DEFAULT_EXCLUDED_GLOBS);
        attributes.put(AttributeKeys.MAX_DIFF_LINES, 3000.0d);
        attributes.put(AttributeKeys.MONTHLY_BUDGET_USD, 0.0d);
        // Non-zero rates so cost and the budget are genuinely exercised rather than always $0.00.
        attributes.put(AttributeKeys.OPUS_INPUT_RATE, 5.0d);
        attributes.put(AttributeKeys.OPUS_OUTPUT_RATE, 25.0d);
        attributes.put(AttributeKeys.OPUS_CACHE_WRITE_RATE, 6.25d);
        attributes.put(AttributeKeys.OPUS_CACHE_READ_RATE, 0.5d);
    }

    public PipelineHarness set(String key, Object value) {

        attributes.put(key, value);
        return this;
    }

    public InMemoryReviewStore store() {

        return store;
    }

    public ReviewSettings settings() {

        return ReviewSettings.from(attributes);
    }

    public BitbucketClient bitbucketClient() {

        return new BitbucketClient(bitbucket.baseUrl(), () -> "Basic dGVzdDp0ZXN0",
                new HttpTransport(), RetryHelper.withoutDelays());
    }

    public ReviewOrchestrator orchestrator() {

        return orchestrator(FakeBitbucket.BOT_ACCOUNT_ID, "krista-reviewer");
    }

    public ReviewOrchestrator orchestrator(String botAccountId, String botNickname) {

        AnthropicClient anthropicClient = new AnthropicClient(anthropic.baseUrl(), "sk-ant-test",
                new HttpTransport(), RetryHelper.withoutDelays());
        return ReviewPipelineFactory.build(settings(), bitbucketClient(), anthropicClient, store,
                botAccountId, botNickname);
    }

    /** One finding, as the model would return it from pass 1. */
    public static String findingsJson(String path, int line, String severity, String title,
                                      double confidence) {

        return """
                {"findings":[{"path":"%s","line":%d,"severity":"%s","category":"correctness",
                "title":"%s","explanation":"Reduce on an empty stream yields an empty Optional.",
                "failure_scenario":"A customer with no orders makes totalFor throw NoSuchElementException.",
                "suggested_fix":"Use reduce(BigDecimal.ZERO, BigDecimal::add).","confidence":%s}]}
                """.formatted(path, line, severity, title, confidence);
    }

    public static String noFindingsJson() {

        return "{\"findings\": []}";
    }
}
