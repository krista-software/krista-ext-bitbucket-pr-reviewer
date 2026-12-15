package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import javax.inject.Inject;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;

import com.github.scribejava.core.model.OAuth2AccessToken;
import com.github.scribejava.core.oauth.OAuth20Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerAttributes;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.BitbucketPrReviewerService;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth.SessionManager;
import app.krista.ksdk.authentication.AuthorizationListener;
import app.krista.ksdk.context.RequestContext;
import app.krista.sdk.atlassian.extension.authentication.AbstractAtlassianAuthResource;
import app.krista.sdk.atlassian.oauth.OAuthStateManager;

/**
 * The own-credentials OAuth callback — a ROOT {@code @Path("/")} resource serving {@code /callback}.
 *
 * Required, and easy to miss: the SDK sends {@code redirect_uri = {jaxrsId}/callback}, which nothing
 * under {@code /sdk} serves, so without this the browser lands on a 404 after consent (Trap 11).
 * This extension's default mode is Basic auth, but the callback must exist for any operator who
 * configures OAuth client credentials instead.
 */
@Path("/")
public final class BitbucketPrReviewerOAuthCallbackResource {

    private static final Logger LOG = LoggerFactory.getLogger(BitbucketPrReviewerOAuthCallbackResource.class);

    private final SessionManager sessionManager;
    private final BitbucketPrReviewerService service;
    private final BitbucketPrReviewerAttributes attributes;
    private final RequestContext requestContext;
    private final AuthorizationListener authorizationListener;

    @Inject
    public BitbucketPrReviewerOAuthCallbackResource(SessionManager sessionManager,
                                                    BitbucketPrReviewerService service,
                                                    BitbucketPrReviewerAttributes attributes,
                                                    RequestContext requestContext,
                                                    AuthorizationListener authorizationListener) {

        this.sessionManager = sessionManager;
        this.service = service;
        this.attributes = attributes;
        this.requestContext = requestContext;
        this.authorizationListener = authorizationListener;
    }

    @GET
    @Path("/callback")
    @Produces(MediaType.TEXT_HTML)
    public String callback(@QueryParam("code") String code, @QueryParam("state") String state) {

        if (code == null || code.isBlank()) {

            return AbstractAtlassianAuthResource.callbackErrorHtml("No authorization code received.");
        }
        try {

            return exchange(code, state);
        }
        catch (Exception exchangeFailure) {

            LOG.error("OAuth token exchange failed for invoker {}", requestContext.getInvokerId(),
                    exchangeFailure);
            return AbstractAtlassianAuthResource.callbackErrorHtml(
                    "Could not complete authorization: " + exchangeFailure.getMessage());
        }
    }

    private String exchange(String code, String state) throws Exception {

        String accountId = resolveAccountId(state);

        // Own-credentials only: force "own" on BOTH the service and the attributes so the mode cannot
        // flip to managed mid-round-trip and invalidate the token audience.
        service.forceCredentialsMode("own");
        attributes.setCredentialsMode("own");

        OAuth20Service oauth = service.getOauthService();
        OAuth2AccessToken token = oauth.getAccessToken(code);
        String invokerId = requestContext.getInvokerId();
        String appWideKey = oauth.getApiKey() + "#" + oauth.getApiSecret() + "#" + invokerId;
        String storeKey = (accountId == null || accountId.isBlank())
                ? appWideKey
                : accountId + "#" + invokerId;
        sessionManager.store(storeKey, token.getRefreshToken());

        notifyAuthorized();
        return AbstractAtlassianAuthResource.CALLBACK_SUCCESS_HTML;
    }

    /** The CSRF state is {@code accountId.nonce}; fall back to the raw state if it does not validate. */
    private String resolveAccountId(String state) {

        if (state == null || state.isBlank()) {

            return null;
        }
        String validated = new OAuthStateManager(sessionManager).validateAndConsume(state);
        return validated == null ? state : validated;
    }

    /** The tokens are already stored by this point, so a listener failure must not fail the callback. */
    private void notifyAuthorized() {

        try {

            authorizationListener.authorized();
        }
        catch (RuntimeException listenerFailure) {

            LOG.warn("Authorization listener rejected the notification; tokens were already stored.",
                    listenerFailure);
        }
    }
}
