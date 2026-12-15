package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.DiffParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.FindingsParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentRenderer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.rank.FindingRanker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.BudgetGuard;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ClaudeReviewer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.CommentPublisher;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.EligibilityChecker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.FindingVerifier;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.PromptBuilder;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewOrchestrator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewPlanner;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewStore;

/**
 * Assembles a complete pipeline from a settings snapshot and two clients.
 *
 * Plain static factory rather than an HK2 service, so the integration tests can build the identical
 * pipeline against local HTTP servers with no container at all. Everything that INVOKER_UPDATED
 * needs to rebuild lives in the snapshot, so swapping settings means calling this again.
 */
public final class ReviewPipelineFactory {

    private ReviewPipelineFactory() {

        throw new AssertionError("factory holder");
    }

    public static ReviewOrchestrator build(ReviewSettings settings,
                                           BitbucketClient bitbucketClient,
                                           AnthropicClient anthropicClient,
                                           ReviewStore reviewStore,
                                           String botAccountId,
                                           String botNickname) {

        LanguageDetector languageDetector = new LanguageDetector();
        PromptBuilder promptBuilder = new PromptBuilder();
        FindingsParser parser = new FindingsParser();

        ClaudeReviewer reviewer = new ClaudeReviewer(anthropicClient, promptBuilder, parser, settings.model());
        FindingVerifier verifier = new FindingVerifier(anthropicClient, promptBuilder, parser, settings.model(),
                settings.minimumConfidence());
        FindingRanker ranker = new FindingRanker(settings.minimumSeverity(), settings.minimumConfidence(),
                settings.maxFindingsPerPr());
        CommentPublisher publisher = new CommentPublisher(bitbucketClient, new CommentRenderer(),
                settings.reviewMode());
        BudgetGuard budgetGuard = new BudgetGuard(reviewStore, settings.monthlyBudgetUsd(),
                settings.pricingForModel().isConfigured());

        return new ReviewOrchestrator(settings, bitbucketClient, new ReviewPlanner(languageDetector), reviewer,
                verifier, ranker, publisher, reviewStore,
                new EligibilityChecker(settings, botAccountId, botNickname), budgetGuard, new DiffParser());
    }

    public static BitbucketClient bitbucketClient(String baseUrl,
                                                  BitbucketClient.AuthorizationSupplier authorization) {

        return new BitbucketClient(baseUrl, authorization, new HttpTransport(), new RetryHelper());
    }

    public static AnthropicClient anthropicClient(String baseUrl, String apiKey) {

        return new AnthropicClient(baseUrl, apiKey, new HttpTransport(), new RetryHelper());
    }
}
