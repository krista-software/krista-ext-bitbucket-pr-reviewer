package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import javax.inject.Inject;
import javax.ws.rs.Path;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.audit.BitbucketPrReviewerAuditService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.SessionManager;
import app.krista.extensions.util.KeyValueStore;
import app.krista.ksdk.authentication.AuthorizationListener;
import app.krista.ksdk.context.RequestContext;
import app.krista.sdk.atlassian.extension.authentication.AbstractAtlassianAuthResource;

/**
 * The Authentication tab, served from the SDK's pre-built {@code auth/index.html}.
 *
 * This is where the Bitbucket bot account email and API token are entered — they are deliberately
 * absent from the Setup tab, so there is exactly one place to configure them.
 */
@Path("/sdk")
public final class BitbucketPrReviewerAuthUiResource
        extends AbstractAtlassianAuthResource<BitbucketPrReviewerAttributes> {

    private final BitbucketPrReviewerAttributes attributes;
    private final KeyValueStore keyValueStore;
    private final AuthorizationListener authorizationListener;

    @Inject
    public BitbucketPrReviewerAuthUiResource(BitbucketPrReviewerAttributes attributes,
                                             BitbucketPrReviewerService service,
                                             SessionManager sessionManager,
                                             RequestContext requestContext,
                                             KeyValueStore keyValueStore,
                                             AuthorizationListener authorizationListener,
                                             BitbucketPrReviewerAuditService auditService) {

        super(BitbucketPrReviewerConstants.EXTENSION_TYPE, requestContext.getInvokerId(), sessionManager,
                service, auditService.getAuditStore());
        this.attributes = attributes;
        this.keyValueStore = keyValueStore;
        this.authorizationListener = authorizationListener;
    }

    @Override
    protected BitbucketPrReviewerAttributes loadAttributes(String key) {

        return attributes;
    }

    @Override
    protected boolean saveAttributes(BitbucketPrReviewerAttributes candidate, String key) {

        // The Krista attribute screen is the system of record; the candidate has already been applied
        // in memory by the SDK before this hook runs.
        return true;
    }

    /**
     * Marks the SPECIFIC account carried in the OAuth state as authorized.
     *
     * Calling the no-arg {@code authorized()} marks the wrong account, so the catalog request that
     * was blocked on THIS account never resumes after sign-in (Trap 6).
     */
    @Override
    protected void onOAuthCallbackSuccess(String refreshTokenKey, String accountId) {

        if (accountId != null && !accountId.isBlank()) {

            authorizationListener.authorized(accountId);
            return;
        }
        authorizationListener.authorized();
    }

    @Override
    protected void removeTokens(BitbucketPrReviewerAttributes candidate) {

        restoreCredentialsModeFromSnapshot(candidate);
        if (candidate.areOAuthCredentialsPresent() || candidate.isManagedCredentialsEnabled()) {

            keyValueStore.remove(appWideTokenKey(candidate));
        }
    }
}
