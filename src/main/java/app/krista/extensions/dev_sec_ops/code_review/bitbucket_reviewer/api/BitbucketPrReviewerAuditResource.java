package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.inject.Inject;
import javax.ws.rs.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.audit.BitbucketPrReviewerAuditService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.SessionManager;
import app.krista.ksdk.context.RequestContext;
import app.krista.sdk.atlassian.audit.AbstractAuditResource;
import app.krista.sdk.atlassian.audit.AuditData;
import app.krista.sdk.atlassian.audit.KeyValueAuditStore;

/** The Audit Dashboard tab, served from the SDK's pre-built {@code audit/index.html}. */
@Path("/sdk/audit")
public final class BitbucketPrReviewerAuditResource extends AbstractAuditResource {

    private static final Logger LOG = LoggerFactory.getLogger(BitbucketPrReviewerAuditResource.class);

    private final KeyValueAuditStore auditStore;
    private final BitbucketPrReviewerAttributes attributes;
    private final SessionManager sessionManager;

    @Inject
    public BitbucketPrReviewerAuditResource(BitbucketPrReviewerAuditService auditService,
                                            RequestContext requestContext,
                                            BitbucketPrReviewerAttributes attributes,
                                            SessionManager sessionManager) {

        super(requestContext.getInvokerId());
        // Trap 5 — the SAME store the auth resource uses, never a second instance.
        this.auditStore = auditService.getAuditStore();
        this.attributes = attributes;
        this.sessionManager = sessionManager;
    }

    @Override
    protected AuditData getAuditData(String invokerId, Long from, Long to, String type, String status) {

        return auditStore.getData(invokerId, from, to, type, status);
    }

    @Override
    protected void clearAuditRecords(String invokerId, Long from, Long to) {

        auditStore.clearRecords(invokerId, from, to);
    }

    @Override
    protected Map<String, Object> getGlobalCounter() {

        return auditStore.getGlobalCounter();
    }

    /**
     * The health panel. The client id is masked and the client SECRET never appears at all, even
     * masked (Trap 7). Wrapped so a health-panel error cannot break the whole tab.
     */
    @Override
    protected Map<String, Object> buildHealthResponse() {

        Map<String, Object> health = new LinkedHashMap<>();
        try {

            health.put("authMethod", resolveAuthMethod());
            health.put("host", attributes.getHostUrl());
            health.put("username", mask(attributes.getUserName()));
            health.put("clientId", mask(attributes.getClientId()));
            health.put("hasRefreshToken", hasRefreshToken());
            health.put("status", "ok");
        }
        catch (RuntimeException healthFailure) {

            LOG.warn("Audit health panel could not be built", healthFailure);
            health.put("status", "unavailable");
            health.put("detail", healthFailure.getClass().getSimpleName());
        }
        return health;
    }

    private String resolveAuthMethod() {

        if (attributes.isServiceAccountModeEnabled() && attributes.areOAuthCredentialsPresent()) {

            return "OAUTH2_CLIENT_CREDENTIALS";
        }
        if (attributes.areBasicCredentialsPresent()) {

            return "BASIC";
        }
        if (attributes.areOAuthCredentialsPresent()) {

            return "OAUTH2";
        }
        return "not configured";
    }

    private boolean hasRefreshToken() {

        try {

            String token = sessionManager.get(getInvokerId());
            return token != null && !token.isBlank();
        }
        catch (RuntimeException storeUnavailable) {

            LOG.debug("Refresh-token presence check failed", storeUnavailable);
            return false;
        }
    }
}
