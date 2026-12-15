package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth;

import javax.inject.Inject;

import org.jvnet.hk2.annotations.Service;

import app.krista.extensions.util.KeyValueStore;
import app.krista.sdk.atlassian.oauth.KeyValueRefreshTokenStore;

/**
 * The one KeyValue-backed refresh-token store.
 *
 * Also holds the credential snapshot the Authentication tab writes under
 * {@code cred.<invokerId>.<field>} — which is why {@link BitbucketPrReviewerAttributes} can see
 * credentials that were never entered on the Setup tab.
 */
@Service
public final class SessionManager extends KeyValueRefreshTokenStore {

    @Inject
    public SessionManager(KeyValueStore keyValueStore) {

        super(keyValueStore);
    }
}
