package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog;

import java.util.LinkedHashMap;
import java.util.Map;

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
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.transform.CodeReviewTransformer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.WebhookRegistration;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/** Webhook Administration area — one idempotent request to wire up the workspace-level webhook. */
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
public class WebhookAdministrationArea {

    private static final Logger LOG = LoggerFactory.getLogger(WebhookAdministrationArea.class);
    private static final String AREA = "Webhook Administration";
    private static final String REGISTER_WORKSPACE_WEBHOOK = "Register Workspace Webhook";

    private final ReviewService reviewService;
    private final BitbucketPrReviewerAuditService auditService;
    private final String invokerId;

    @Inject
    public WebhookAdministrationArea(ReviewService reviewService,
                                     BitbucketPrReviewerAuditService auditService, Invoker invoker) {

        this.reviewService = reviewService;
        this.auditService = auditService;
        this.invokerId = invoker.getInvokerId();
    }

    @CatalogRequest(
            id = "localDomainRequest_e4c7158a-92b3-4f60-ad21-70c9e836b4df",
            name = REGISTER_WORKSPACE_WEBHOOK,
            description = "Create or update the single workspace-level webhook that delivers "
                    + "pullrequest:created and pullrequest:updated to this extension. Idempotent.",
            area = AREA,
            type = CatalogRequest.Type.CHANGE_SYSTEM)
    @Field.Desc(name = "Webhook", type = "Entity(Webhook Registration)", required = false)
    @Field.Boolean(name = "Was Updated", required = false,
            description = "True when an existing webhook with the same URL was updated in place.")
    public ExtensionResponse registerWorkspaceWebhook(
            @Field.Text(name = "Callback URL", required = true,
                    description = "The public HTTPS URL of this extension's /webhook endpoint.",
                    attributes = {@Attribute(name = "visualWidth", value = "XL")}, options = {})
            String callbackUrl) {

        auditService.triggered(invokerId, REGISTER_WORKSPACE_WEBHOOK);
        try {

            String validationError = validate(callbackUrl);
            if (validationError != null) {

                return new ExtensionResponseBuilder().failure(validationError).build();
            }
            WebhookRegistration registration = reviewService.registerWorkspaceWebhook(callbackUrl.trim());

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("Webhook", CodeReviewTransformer.toEntity(registration,
                    reviewService.settings().workspace()));
            out.put("Was Updated", registration.updated());
            LOG.info("{} webhook {} for workspace {}", registration.updated() ? "Updated" : "Created",
                    registration.uuid(), reviewService.settings().workspace());
            auditService.success(invokerId, REGISTER_WORKSPACE_WEBHOOK);
            return new ExtensionResponseBuilder().success(out).build();
        }
        catch (HttpCallException apiFailure) {

            auditService.failure(invokerId, REGISTER_WORKSPACE_WEBHOOK, apiFailure);
            LOG.error("Could not register the workspace webhook", apiFailure);
            return new ExtensionResponseBuilder()
                    .failure("Webhook registration failed: " + apiFailure.getMessage(), apiFailure)
                    .build();
        }
        catch (RuntimeException unexpected) {

            auditService.failure(invokerId, REGISTER_WORKSPACE_WEBHOOK, unexpected);
            LOG.error("Could not register the workspace webhook", unexpected);
            return new ExtensionResponseBuilder()
                    .failure("Webhook registration failed: " + unexpected.getMessage(), unexpected)
                    .build();
        }
    }

    private String validate(String callbackUrl) {

        if (callbackUrl == null || callbackUrl.isBlank()) {

            return "Callback URL is required.";
        }
        String url = callbackUrl.trim();
        if (!url.startsWith("https://")) {

            return "Callback URL must be an HTTPS URL — Bitbucket will not deliver a signed webhook "
                    + "over plain HTTP.";
        }
        if (reviewService.settings().webhookSecret().isBlank()) {

            return "Set the Webhook Secret on the Setup tab before registering the webhook; without it "
                    + "every inbound delivery is rejected.";
        }
        return null;
    }
}
