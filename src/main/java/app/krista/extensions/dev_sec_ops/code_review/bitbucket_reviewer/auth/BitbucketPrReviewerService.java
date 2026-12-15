package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth;

import java.util.List;

import javax.inject.Inject;

import org.jvnet.hk2.annotations.Service;

import app.krista.extension.executor.Invoker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.ksdk.context.AuthorizationContext;
import app.krista.ksdk.context.RequestContext;
import app.krista.sdk.atlassian.oauth.AbstractAtlassianOAuthService;

/**
 * The SDK OAuth service.
 *
 * This extension authenticates to Bitbucket Cloud with HTTP Basic (bot account email + API token),
 * which is the mode the requirement specifies and the one {@code RestClientSelector} picks whenever
 * basic credentials are present. The service is still required: {@code AbstractAtlassianAuthResource}
 * takes one in its constructor and uses it for the token-status parts of the Authentication tab.
 * Its OAuth paths stay dormant unless an operator fills in client id/secret.
 */
@Service
public final class BitbucketPrReviewerService extends AbstractAtlassianOAuthService {

    /**
     * Bitbucket Cloud's own scope names, as granted to the bot account's API token.
     *
     * These are declared here for the Authentication tab's benefit. They are not Atlassian 3LO
     * {@code read:jira-*}-style scopes, because Bitbucket Cloud does not use that scheme.
     */
    public static final List<String> SCOPES = List.of("account", "repository", "pullrequest:write", "webhook");

    @Inject
    public BitbucketPrReviewerService(RequestContext requestContext,
                                      SessionManager sessionManager,
                                      Invoker invoker,
                                      AuthorizationContext authorizationContext,
                                      BitbucketPrReviewerAttributes attributes) {

        super(requestContext, sessionManager, invoker, authorizationContext, attributes);
    }

    @Override
    protected List<String> getScopes() {

        return SCOPES;
    }

    @Override
    protected String getJaxrsId() {

        return BitbucketPrReviewerConstants.JAXRS_ID;
    }

    @Override
    protected String getAuthorizationPrompt() {

        return BitbucketPrReviewerConstants.AUTHORIZATION_PROMPT;
    }
}
