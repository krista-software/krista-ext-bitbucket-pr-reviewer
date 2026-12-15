package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

import javax.inject.Inject;
import javax.inject.Singleton;

import org.jvnet.hk2.annotations.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extension.executor.Invoker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.WebhookRegistration;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.KeyValueReviewStore;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewOrchestrator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewQueue;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRequest;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewStore;

/**
 * The long-lived runtime: the settings snapshot, the clients built from it, and the review queue.
 *
 * INVOKER_UPDATED calls {@link #rebuild()}, which swaps in a whole new snapshot atomically. Nothing
 * mutates a live client in place, so an in-flight review keeps the configuration it started with
 * rather than seeing half the old settings and half the new.
 */
@Service
@Singleton
public final class ReviewService implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ReviewService.class);
    private static final int MAX_QUEUED_REVIEWS = 64;
    private static final List<String> WEBHOOK_EVENTS =
            List.of(ReviewRequest.EVENT_CREATED, ReviewRequest.EVENT_UPDATED);

    private final Invoker invoker;
    private final BitbucketPrReviewerAttributes attributes;
    private final ReviewStore reviewStore;
    private final ReviewQueue reviewQueue;
    private final AtomicReference<Snapshot> snapshot = new AtomicReference<>();

    @Inject
    public ReviewService(Invoker invoker, BitbucketPrReviewerAttributes attributes,
                         KeyValueReviewStore reviewStore) {

        this.invoker = invoker;
        this.attributes = attributes;
        this.reviewStore = reviewStore;
        this.reviewQueue = new ReviewQueue(MAX_QUEUED_REVIEWS);
    }

    /** Rebuilds clients and filters from the current attributes. Safe to call at any time. */
    public void rebuild() {

        snapshot.set(null);
        LOG.info("Review configuration invalidated; clients and filters will be rebuilt on next use.");
    }

    public ReviewSettings settings() {

        return current().settings();
    }

    public ReviewStore reviewStore() {

        return reviewStore;
    }

    public BitbucketClient bitbucketClient() {

        return current().bitbucketClient();
    }

    public AnthropicClient anthropicClient() {

        return current().anthropicClient();
    }

    /** Enqueues a review and returns immediately — the webhook path must answer inside ~10s. */
    public CompletableFuture<ReviewOutcome> enqueue(ReviewRequest request) {

        ReviewOrchestrator orchestrator = current().orchestrator();
        return reviewQueue.submit(request, supersededCheck -> orchestrator.review(request, supersededCheck));
    }

    /** Runs a review on the calling thread — used by the manual "Review Pull Request" request. */
    public ReviewOutcome reviewNow(ReviewRequest request) {

        return current().orchestrator().review(request, () -> false);
    }

    public WebhookRegistration registerWorkspaceWebhook(String callbackUrl) throws HttpCallException {

        Snapshot active = current();
        return active.bitbucketClient().registerWorkspaceWebhook(
                active.settings().workspace(), callbackUrl, active.settings().webhookSecret(), WEBHOOK_EVENTS);
    }

    private Snapshot current() {

        Snapshot existing = snapshot.get();
        if (existing != null) {

            return existing;
        }
        Snapshot built = buildSnapshot();
        return snapshot.compareAndSet(null, built) ? built : snapshot.get();
    }

    private Snapshot buildSnapshot() {

        ReviewSettings settings = ReviewSettings.from(invoker.getAttributes());
        BitbucketClient bitbucketClient = ReviewPipelineFactory.bitbucketClient(
                attributes.getHostUrl(), this::authorizationHeader);
        AnthropicClient anthropicClient = ReviewPipelineFactory.anthropicClient(
                AnthropicClient.DEFAULT_BASE_URL, settings.anthropicApiKey());
        BotIdentity bot = resolveBotIdentity(bitbucketClient);
        ReviewOrchestrator orchestrator = ReviewPipelineFactory.build(settings, bitbucketClient,
                anthropicClient, reviewStore, bot.accountId(), bot.nickname());
        return new Snapshot(settings, bitbucketClient, anthropicClient, orchestrator);
    }

    /**
     * Resolves the Authorization header per call.
     *
     * Basic (email + API token) is this extension's documented mode. OAuth is honoured if an operator
     * configured client credentials instead; {@code MustAuthorizeException} is allowed to propagate so
     * the platform can prompt for sign-in rather than being converted into a silent failure.
     */
    private String authorizationHeader() throws HttpCallException {

        if (attributes.areBasicCredentialsPresent()) {

            return BitbucketPrReviewerAttributes.basicAuthHeader(
                    attributes.getUserName(), attributes.getAuthToken());
        }
        throw new HttpCallException(401,
                "No Bitbucket credentials are configured. Open the Authentication tab and enter the bot "
                        + "account email and API token under \"Your Own Credentials\".", true);
    }

    /** The bot's own identity, so a PR the bot itself opened is skipped rather than reviewed. */
    private BotIdentity resolveBotIdentity(BitbucketClient client) {

        try {

            Optional<String> accountId = client.getCurrentAccountId();
            return new BotIdentity(accountId.orElse(null), attributes.getUserName());
        }
        catch (HttpCallException identityFailure) {

            LOG.warn("Could not resolve the bot account id; the bot-author filter will fall back to the "
                    + "configured account email. Reason: {}", identityFailure.getMessage());
            return new BotIdentity(null, attributes.getUserName());
        }
    }

    @Override
    public void close() {

        reviewQueue.close();
    }

    private record Snapshot(ReviewSettings settings,
                            BitbucketClient bitbucketClient,
                            AnthropicClient anthropicClient,
                            ReviewOrchestrator orchestrator) { }

    private record BotIdentity(String accountId, String nickname) { }
}
