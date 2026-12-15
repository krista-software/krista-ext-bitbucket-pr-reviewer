package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.inject.Inject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extension.authorization.RequestAuthenticator;
import app.krista.extension.executor.Invoker;
import app.krista.extension.impl.anno.Attribute;
import app.krista.extension.impl.anno.ChangeLog;
import app.krista.extension.impl.anno.Extension;
import app.krista.extension.impl.anno.Field;
import app.krista.extension.impl.anno.InvokerRequest;
import app.krista.extension.impl.anno.Java;
import app.krista.extension.impl.anno.StaticResource;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerRequestAuthenticator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.AttributeKeys;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewMode;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.SettingsValidator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/**
 * Bitbucket AI PR Reviewer.
 *
 * Reviews every pull request opened or updated in the configured Bitbucket Cloud workspace with
 * Claude, and posts verified findings back as inline comments plus one summary comment. It never
 * approves, merges or declines anything — a human stays the gate.
 *
 * <p><b>No Bitbucket credential {@code @Field} appears on this class.</b> This is a Pattern-E
 * (krista-atlassian-sdk) extension: the bot account email and API token are collected on its own
 * Authentication tab, so declaring them here as well would give an admin two places to type them
 * and let the two copies drift apart. The fields below are review BEHAVIOUR, not credentials — with
 * the exception of the Anthropic key and the webhook secret, which the Atlassian SDK knows nothing
 * about and which therefore belong on the Setup tab.
 */
@Field.Text(value = AttributeKeys.WORKSPACE, required = true,
        description = "Bitbucket Cloud workspace to review, e.g. syncappinc.")
@Field.Text(value = AttributeKeys.WEBHOOK_SECRET, isSecured = true, required = true,
        description = "HMAC-SHA256 shared secret configured on the workspace webhook.")
@Field.Text(value = AttributeKeys.ANTHROPIC_API_KEY, isSecured = true, required = true,
        description = "Anthropic API key used for both review passes.")
@Field.Text(value = AttributeKeys.MODEL, required = true,
        description = "Model id. Default claude-opus-5-5; claude-sonnet-5-5 is supported for cost.")
@Field.PickOne(value = AttributeKeys.REVIEW_MODE, required = true,
        values = {"DRY_RUN", "COMMENT", "COMMENT_AND_INSIGHTS"},
        description = "DRY_RUN logs and stores but posts nothing. Start here.")
@Field.PickOne(value = AttributeKeys.MINIMUM_SEVERITY, required = false,
        values = {"CRITICAL", "HIGH", "MEDIUM", "LOW"},
        description = "Lowest severity that may be posted. Default MEDIUM.")
@Field(name = AttributeKeys.MINIMUM_CONFIDENCE, type = "Number", required = false,
        description = "0.0-1.0 verification confidence floor. Default 0.7.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.MAX_FINDINGS, type = "Number", required = false,
        description = "Cap on findings posted per pull request. Default 10.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field.Text(value = AttributeKeys.REPO_ALLOWLIST, required = false,
        description = "Comma-separated repository slugs. Empty means every repository.")
@Field.Text(value = AttributeKeys.REPO_DENYLIST, required = false,
        description = "Comma-separated repository slugs to never review.")
@Field.Text(value = AttributeKeys.EXCLUDED_PATH_GLOBS, required = false,
        description = "Comma-separated globs excluded from review.")
@Field(name = AttributeKeys.MAX_DIFF_LINES, type = "Number", required = false,
        description = "Above this, only the highest-risk files are reviewed. Default 3000.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.MONTHLY_BUDGET_USD, type = "Number", required = false,
        description = "Hard stop. Needs the rate fields below to be filled in to have any effect.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.OPUS_INPUT_RATE, type = "Number", required = false,
        description = "USD per million input tokens for claude-opus-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.OPUS_OUTPUT_RATE, type = "Number", required = false,
        description = "USD per million output tokens for claude-opus-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.OPUS_CACHE_WRITE_RATE, type = "Number", required = false,
        description = "USD per million cache-write tokens for claude-opus-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.OPUS_CACHE_READ_RATE, type = "Number", required = false,
        description = "USD per million cache-read tokens for claude-opus-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.SONNET_INPUT_RATE, type = "Number", required = false,
        description = "USD per million input tokens for claude-sonnet-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.SONNET_OUTPUT_RATE, type = "Number", required = false,
        description = "USD per million output tokens for claude-sonnet-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.SONNET_CACHE_WRITE_RATE, type = "Number", required = false,
        description = "USD per million cache-write tokens for claude-sonnet-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Field(name = AttributeKeys.SONNET_CACHE_READ_RATE, type = "Number", required = false,
        description = "USD per million cache-read tokens for claude-sonnet-5-5. Default 0.",
        attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
@Extension(name = "Bitbucket AI PR Reviewer",
        version = "1.0.0",
        jaxrsId = BitbucketPrReviewerConstants.JAXRS_ID,
        description = "Reviews every Bitbucket Cloud pull request with Claude and posts verified, "
                + "high-signal findings as inline comments plus one summary comment. Never approves "
                + "or merges.")
@StaticResource(path = "docs", file = "docs")
@ChangeLog(file = "docs/pages/ReleaseNotes.md")
@Java(version = Java.Version.JAVA_21)
public final class BitbucketPrReviewerExtension {

    private static final Logger LOG = LoggerFactory.getLogger(BitbucketPrReviewerExtension.class);

    private final Invoker invoker;
    private final BitbucketPrReviewerAttributes attributes;
    private final BitbucketPrReviewerRequestAuthenticator requestAuthenticator;
    private final ReviewService reviewService;

    @Inject
    public BitbucketPrReviewerExtension(Invoker invoker,
                                        BitbucketPrReviewerAttributes attributes,
                                        BitbucketPrReviewerRequestAuthenticator requestAuthenticator,
                                        ReviewService reviewService) {

        this.invoker = invoker;
        this.attributes = attributes;
        this.requestAuthenticator = requestAuthenticator;
        this.reviewService = reviewService;
    }

    /**
     * The custom tabs.
     *
     * A custom {@code jaxrsId} is NOT auto-prefixed, so every URL below carries it explicitly —
     * omitting it 404s the tab with no error anywhere (Trap 1).
     */
    @InvokerRequest(InvokerRequest.Type.CUSTOM_TABS)
    public Map<String, String> customTabs() {

        Map<String, String> tabs = new LinkedHashMap<>();
        tabs.put("Documentation", "static/docs");
        tabs.put("Authentication", BitbucketPrReviewerConstants.JAXRS_ID + "/sdk/auth/");
        tabs.put("Bitbucket Audit", BitbucketPrReviewerConstants.JAXRS_ID + "/sdk/audit/");
        tabs.put("Reviews", BitbucketPrReviewerConstants.JAXRS_ID + "/reviews");
        return tabs;
    }

    /** Validates required fields, numeric ranges and glob syntax, reporting every problem at once. */
    @InvokerRequest(InvokerRequest.Type.VALIDATE_ATTRIBUTES)
    public void validateAttributes(Map<String, Object> connectionAttributes) {

        SettingsValidator.validate(connectionAttributes);
        attributes.setAttributes(connectionAttributes);
        attributes.validateAttributes(connectionAttributes);
        warnIfBudgetCannotTrip(connectionAttributes);
    }

    /**
     * The Setup-tab Test Connection button.
     *
     * Distinct from the Authentication tab's own test, which checks the candidate form data. This one
     * checks what is already saved; both are needed or one of the two buttons does nothing.
     */
    @InvokerRequest(InvokerRequest.Type.TEST_CONNECTION)
    public void testConnection() {

        attributes.testConnection(invoker.getAttributes());
    }

    /** Rebuilds clients and filters in place — no restart required. */
    @InvokerRequest(InvokerRequest.Type.INVOKER_UPDATED)
    public void attributesUpdated(Map<String, Object> oldAttributes, Map<String, Object> newAttributes) {

        attributes.update(newAttributes);
        reviewService.rebuild();
        LOG.info("Configuration updated for invoker {}; review mode is now {}.",
                invoker.getInvokerId(), ReviewMode.parse(String.valueOf(
                        newAttributes.get(AttributeKeys.REVIEW_MODE))));
    }

    @InvokerRequest(InvokerRequest.Type.AUTHENTICATOR)
    public RequestAuthenticator getRequestAuthenticator() {

        return requestAuthenticator;
    }

    /**
     * A budget with no rates behind it enforces nothing; say so rather than letting an admin believe
     * a cap is active.
     */
    private void warnIfBudgetCannotTrip(Map<String, Object> connectionAttributes) {

        Object budget = connectionAttributes.get(AttributeKeys.MONTHLY_BUDGET_USD);
        if (budget == null || String.valueOf(budget).isBlank()) {

            return;
        }
        if (anyRateConfigured(connectionAttributes)) {

            return;
        }
        LOG.warn("A Monthly Token Budget is configured but every USD/MTok rate is 0, so each review costs "
                + "$0.00 and the budget can never trip. Fill in the per-model rate fields.");
    }

    private boolean anyRateConfigured(Map<String, Object> attributeMap) {

        String[] rateKeys = {
                AttributeKeys.OPUS_INPUT_RATE, AttributeKeys.OPUS_OUTPUT_RATE,
                AttributeKeys.OPUS_CACHE_WRITE_RATE, AttributeKeys.OPUS_CACHE_READ_RATE,
                AttributeKeys.SONNET_INPUT_RATE, AttributeKeys.SONNET_OUTPUT_RATE,
                AttributeKeys.SONNET_CACHE_WRITE_RATE, AttributeKeys.SONNET_CACHE_READ_RATE};
        for (String key : rateKeys) {

            if (isPositiveNumber(attributeMap.get(key))) {

                return true;
            }
        }
        return false;
    }

    private boolean isPositiveNumber(Object value) {

        if (value == null) {

            return false;
        }
        if (value instanceof Number number) {

            return number.doubleValue() > 0.0d;
        }
        try {

            return Double.parseDouble(String.valueOf(value).trim()) > 0.0d;
        }
        catch (NumberFormatException notANumber) {

            return false;
        }
    }

    /** Referenced so the severity enum is linked into the descriptor alongside the pick-lists. */
    static Severity defaultSeverity() {

        return Severity.MEDIUM;
    }
}
