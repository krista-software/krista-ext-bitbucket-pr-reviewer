package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth;

import javax.inject.Inject;

import org.jvnet.hk2.annotations.Service;

import app.krista.ksdk.context.AuthorizationContext;
import app.krista.sdk.atlassian.authn.AbstractAtlassianRequestAuthenticator;

/**
 * The registered request authenticator.
 *
 * A plain HK2 {@code @Service}: the Atlassian base class takes only {@link AuthorizationContext},
 * which HK2 can bind, so the Microsoft skill's "construct with plain new" workaround does not apply
 * here (Trap 3b). What DOES apply is the underlying rule — no constructor parameter is a bare
 * {@code String}, because HK2 cannot bind one in any context, and a failure here would blank every
 * custom tab rather than just this one.
 */
@Service
public final class BitbucketPrReviewerRequestAuthenticator extends AbstractAtlassianRequestAuthenticator {

    private final BitbucketPrReviewerService service;

    @Inject
    public BitbucketPrReviewerRequestAuthenticator(BitbucketPrReviewerService service,
                                                   AuthorizationContext authorizationContext) {

        super(authorizationContext);
        this.service = service;
    }

    @Override
    protected String buildAuthorizationUrl(String accountId) {

        return service.buildSecuredAuthorizationUrl(accountId);
    }
}
