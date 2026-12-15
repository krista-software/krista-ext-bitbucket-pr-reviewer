package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer;

/** Identifiers that must stay in sync across the extension, the SDK and the tab URLs. */
public final class BitbucketPrReviewerConstants {

    /**
     * Must match {@code @Extension(jaxrsId = ...)}, the OAuth service's {@code getJaxrsId()}, and the
     * {@code customTabs()} URL prefixes (adding-krista-atlassian-tabs, Trap 1).
     */
    public static final String JAXRS_ID = "bitbucket_pr_reviewer";

    /** The SDK's extension-type discriminator, used for the audit keyspace and the auth tab. */
    public static final String EXTENSION_TYPE = "bitbucket";

    public static final String DISPLAY_NAME = "Bitbucket AI PR Reviewer";
    public static final String VERSION = "1.0.0";

    public static final String AUTHORIZATION_PROMPT = "Authorize Krista to review pull requests in Bitbucket";

    public static final String DOMAIN_ID = "catEntryDomain_66277b92-e35f-4838-a41d-f5e4785eb2c9";
    public static final String DOMAIN_NAME = "Agentic AI";
    public static final String ECOSYSTEM_ID = "catEntryEcosystem_2141418b-7dd8-4c04-865e-8763ba9aadcf";
    public static final String ECOSYSTEM_NAME = "AI";
    public static final String ECOSYSTEM_VERSION = "1c388e8b-5404-42e3-a4ce-3f8cfbe5c8bd";

    private BitbucketPrReviewerConstants() {

        throw new AssertionError("constants holder");
    }
}
