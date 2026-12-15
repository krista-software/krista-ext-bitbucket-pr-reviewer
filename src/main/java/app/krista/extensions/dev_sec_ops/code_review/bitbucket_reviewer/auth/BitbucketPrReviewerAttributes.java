package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.auth;

import java.util.Base64;
import java.util.Map;

import javax.inject.Inject;

import org.jvnet.hk2.annotations.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extension.executor.Invoker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.AttributeKeys;
import app.krista.ksdk.context.RequestContext;
import app.krista.sdk.atlassian.attributes.BaseAtlassianAttributes;
import app.krista.sdk.atlassian.attributes.CredentialFieldNames;

/**
 * The Pattern-E credential model for Bitbucket Cloud.
 *
 * The five credential fields are NOT declared as {@code @Field} on the extension class — they are
 * entered on the Authentication tab, which persists them into the KeyValueStore snapshot under
 * {@code cred.<invokerId>.<field>}. That makes the snapshot fallback below mandatory rather than
 * optional: without it {@code areBasicCredentialsPresent()} answers "no" for a correctly configured
 * connection and every catalog request picks the wrong client (Trap 3a).
 */
@Service
public class BitbucketPrReviewerAttributes extends BaseAtlassianAttributes {

    private static final Logger LOG = LoggerFactory.getLogger(BitbucketPrReviewerAttributes.class);

    public static final String HOST_URL = "Bitbucket Base Url";
    public static final String USER_NAME = "Bitbucket Auth Email";
    public static final String AUTH_TOKEN = "Bitbucket API Token";
    public static final String CLIENT_ID = "Bitbucket OAuth Client Id";
    public static final String CLIENT_SECRET = "Bitbucket OAuth Client Secret";
    public static final String CREDENTIALS_MODE = "Credentials Mode";
    public static final String SERVICE_ACCOUNT = "Service Account";

    private final RequestContext requestContext;
    private final SessionManager sessionManager;

    @Inject
    public BitbucketPrReviewerAttributes(Invoker invoker, RequestContext requestContext,
                                         SessionManager sessionManager) {

        super(invoker, new CredentialFieldNames(HOST_URL, USER_NAME, AUTH_TOKEN, CLIENT_ID, CLIENT_SECRET));
        this.requestContext = requestContext;
        this.sessionManager = sessionManager;
    }

    @Override
    protected String getCredentialsModeFieldName() {

        return CREDENTIALS_MODE;
    }

    @Override
    protected String getExtensionType() {

        return BitbucketPrReviewerConstants.EXTENSION_TYPE;
    }

    @Override
    protected String getServiceAccountFieldName() {

        return SERVICE_ACCOUNT;
    }

    // ------------------------------------------------------------------ Trap 3a snapshot fallback

    @Override
    public String getHostUrl() {

        return firstNonBlank(super.getHostUrl(), credentialSnapshot("hostUrl"), BitbucketClient.DEFAULT_BASE_URL);
    }

    @Override
    public String getUserName() {

        return firstNonBlank(super.getUserName(), credentialSnapshot("userName"), null);
    }

    @Override
    public String getAuthToken() {

        return firstNonBlank(super.getAuthToken(), credentialSnapshot("authToken"), null);
    }

    @Override
    public String getClientId() {

        return firstNonBlank(super.getClientId(), credentialSnapshot("clientId"), null);
    }

    @Override
    public String getClientSecret() {

        return firstNonBlank(super.getClientSecret(), credentialSnapshot("clientSecret"), null);
    }

    private String credentialSnapshot(String field) {

        if (sessionManager == null || requestContext == null) {

            return null;
        }
        try {

            return sessionManager.get("cred." + requestContext.getInvokerId() + "." + field);
        }
        catch (RuntimeException snapshotUnavailable) {

            LOG.debug("Credential snapshot lookup for '{}' failed; falling back to the attribute store.",
                    field, snapshotUnavailable);
            return null;
        }
    }

    private String firstNonBlank(String first, String second, String fallback) {

        if (first != null && !first.isBlank()) {

            return first;
        }
        if (second != null && !second.isBlank()) {

            return second;
        }
        return fallback;
    }

    // ------------------------------------------------------------------ connection test

    /**
     * Authentication-tab Test Connection: one real, cheap, correctly-scoped call.
     *
     * {@code GET /workspaces/{workspace}} proves the credential works AND that it can see the
     * workspace being reviewed — which is what the extension actually needs — rather than merely
     * proving some token exists.
     */
    @Override
    public void testConnection(Map<String, Object> attributes) {

        String email = resolve(attributes, USER_NAME, getUserName());
        String token = resolve(attributes, AUTH_TOKEN, getAuthToken());
        if (isBlank(email) || isBlank(token)) {

            throw new IllegalStateException(
                    "Bitbucket credentials are incomplete. Enter the bot account email and its API token "
                            + "under \"Your Own Credentials\" on the Authentication tab. App passwords are "
                            + "deprecated by Atlassian and are not supported.");
        }
        String workspace = resolve(attributes, AttributeKeys.WORKSPACE, AttributeKeys.DEFAULT_WORKSPACE);
        try {

            BitbucketClient client = new BitbucketClient(getHostUrl(),
                    () -> basicAuthHeader(email, token), new HttpTransport(), new RetryHelper());
            client.getWorkspaceName(workspace);
        }
        catch (HttpCallException failure) {

            LOG.error("Bitbucket Test Connection failed for invoker {} (workspace '{}')",
                    safeInvokerId(), workspace, failure);
            throw new IllegalStateException("Bitbucket connection failed: " + failure.getMessage(), failure);
        }
    }

    public static String basicAuthHeader(String email, String apiToken) {

        String raw = email + ":" + apiToken;
        return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private String resolve(Map<String, Object> attributes, String key, String fallback) {

        if (attributes == null) {

            return fallback;
        }
        Object value = attributes.get(key);
        if (value == null || String.valueOf(value).isBlank()) {

            return fallback;
        }
        return String.valueOf(value).trim();
    }

    private String safeInvokerId() {

        return requestContext == null ? "unknown" : requestContext.getInvokerId();
    }

    private boolean isBlank(String value) {

        return value == null || value.isBlank();
    }
}
