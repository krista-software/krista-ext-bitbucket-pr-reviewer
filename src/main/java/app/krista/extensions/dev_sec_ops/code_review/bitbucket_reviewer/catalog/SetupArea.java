package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extension.executor.ExtensionResponse;
import app.krista.extension.executor.ExtensionResponseBuilder;
import app.krista.extension.executor.Invoker;
import app.krista.extension.impl.anno.CatalogRequest;
import app.krista.extension.impl.anno.Domain;
import app.krista.extension.impl.anno.Field;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.audit.BitbucketPrReviewerAuditService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities.CodeReviewConnectionHealth;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/** Setup area — connectivity for both sides of the pipeline, reported independently. */
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
public class SetupArea {

    private static final Logger LOG = LoggerFactory.getLogger(SetupArea.class);
    private static final String CHECK_SYSTEM_HEALTH = "Check System Health";

    private final ReviewService reviewService;
    private final BitbucketPrReviewerAuditService auditService;
    private final String invokerId;

    @Inject
    public SetupArea(ReviewService reviewService, BitbucketPrReviewerAuditService auditService, Invoker invoker) {

        this.reviewService = reviewService;
        this.auditService = auditService;
        this.invokerId = invoker.getInvokerId();
    }

    @CatalogRequest(
            id = "localDomainRequest_1a6f20d4-8e57-4c13-9b02-73de5a84f9c1",
            name = CHECK_SYSTEM_HEALTH,
            description = "Check that Bitbucket and Anthropic are both reachable with the configured "
                    + "credentials, and report which side failed.",
            area = "Setup",
            type = CatalogRequest.Type.QUERY_SYSTEM)
    @Field.Desc(name = "Health", type = "Entity(Code Review Connection Health)", required = false)
    @Field.Boolean(name = "Healthy", required = false)
    @Field.Text(name = "Message", required = false)
    public ExtensionResponse checkSystemHealth() {

        auditService.triggered(invokerId, CHECK_SYSTEM_HEALTH);
        try {

            ExtensionResponse response = runHealthCheck();
            auditService.success(invokerId, CHECK_SYSTEM_HEALTH);
            return response;
        }
        catch (RuntimeException unexpected) {

            auditService.failure(invokerId, CHECK_SYSTEM_HEALTH, unexpected);
            LOG.error("Health check failed unexpectedly for invoker {}", invokerId, unexpected);
            return new ExtensionResponseBuilder()
                    .failure("Health check failed: " + unexpected.getMessage(), unexpected)
                    .build();
        }
    }

    private ExtensionResponse runHealthCheck() {

        ReviewSettings settings = reviewService.settings();
        CodeReviewConnectionHealth health = new CodeReviewConnectionHealth();
        health.bitbucketWorkspace = settings.workspace();
        health.anthropicModel = settings.model();
        health.reviewMode = settings.reviewMode().name();
        health.checkedAt = System.currentTimeMillis();

        checkBitbucket(health, settings);
        checkAnthropic(health, settings);

        boolean healthy = Boolean.TRUE.equals(health.bitbucketReachable)
                && Boolean.TRUE.equals(health.anthropicReachable);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("Health", health);
        out.put("Healthy", healthy);
        out.put("Message", summarise(health, healthy));
        return new ExtensionResponseBuilder().success(out).build();
    }

    private void checkBitbucket(CodeReviewConnectionHealth health, ReviewSettings settings) {

        try {

            String name = reviewService.bitbucketClient().getWorkspaceName(settings.workspace());
            health.bitbucketReachable = true;
            health.bitbucketMessage = "Reached workspace '" + name + "'.";
        }
        catch (HttpCallException failure) {

            LOG.error("Bitbucket health check failed for invoker {} (workspace '{}')",
                    invokerId, settings.workspace(), failure);
            health.bitbucketReachable = false;
            health.bitbucketMessage = failure.getMessage();
        }
    }

    private void checkAnthropic(CodeReviewConnectionHealth health, ReviewSettings settings) {

        if (settings.anthropicApiKey() == null || settings.anthropicApiKey().isBlank()) {

            health.anthropicReachable = false;
            health.anthropicMessage = "No Anthropic API Key is configured on the Setup tab.";
            return;
        }
        try {

            reviewService.anthropicClient().ping(settings.model());
            health.anthropicReachable = true;
            health.anthropicMessage = "Model '" + settings.model() + "' responded.";
        }
        catch (HttpCallException failure) {

            LOG.error("Anthropic health check failed for invoker {} (model '{}')",
                    invokerId, settings.model(), failure);
            health.anthropicReachable = false;
            health.anthropicMessage = failure.getMessage();
        }
    }

    private String summarise(CodeReviewConnectionHealth health, boolean healthy) {

        if (healthy) {

            return "Bitbucket and Anthropic are both reachable.";
        }
        if (!Boolean.TRUE.equals(health.bitbucketReachable)
                && !Boolean.TRUE.equals(health.anthropicReachable)) {

            return "Both sides failed. Bitbucket: " + health.bitbucketMessage
                    + " | Anthropic: " + health.anthropicMessage;
        }
        if (!Boolean.TRUE.equals(health.bitbucketReachable)) {

            return "Bitbucket failed: " + health.bitbucketMessage;
        }
        return "Anthropic failed: " + health.anthropicMessage;
    }
}
