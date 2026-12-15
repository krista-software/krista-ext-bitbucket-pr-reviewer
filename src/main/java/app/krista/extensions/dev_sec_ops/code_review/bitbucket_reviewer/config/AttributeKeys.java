package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config;

/**
 * Setup-tab attribute keys.
 *
 * NOTE what is deliberately absent: the Bitbucket account email and API token. Those are Pattern-E
 * credentials collected on the extension's Authentication tab (krista-atlassian-sdk), so they are NOT
 * declared as {@code @Field} on the extension class and NOT read from here. Having them in two places
 * is the exact drift the authentication-patterns reference warns about.
 */
public final class AttributeKeys {

    public static final String WORKSPACE = "Bitbucket Workspace";
    public static final String WEBHOOK_SECRET = "Webhook Secret";
    public static final String ANTHROPIC_API_KEY = "Anthropic API Key";
    public static final String MODEL = "Model";
    public static final String REVIEW_MODE = "Review Mode";
    public static final String MINIMUM_SEVERITY = "Minimum Severity To Post";
    public static final String MINIMUM_CONFIDENCE = "Minimum Confidence";
    public static final String MAX_FINDINGS = "Max Findings Per PR";
    public static final String REPO_ALLOWLIST = "Repository Allowlist";
    public static final String REPO_DENYLIST = "Repository Denylist";
    public static final String EXCLUDED_PATH_GLOBS = "Excluded Path Globs";
    public static final String MAX_DIFF_LINES = "Max Diff Lines";
    public static final String MONTHLY_BUDGET_USD = "Monthly Token Budget (USD)";

    // Per-model USD/MTok rates. Default 0 — see ModelPricing for why nothing is pre-filled.
    public static final String OPUS_INPUT_RATE = "Opus Input USD Per MTok";
    public static final String OPUS_OUTPUT_RATE = "Opus Output USD Per MTok";
    public static final String OPUS_CACHE_WRITE_RATE = "Opus Cache Write USD Per MTok";
    public static final String OPUS_CACHE_READ_RATE = "Opus Cache Read USD Per MTok";
    public static final String SONNET_INPUT_RATE = "Sonnet Input USD Per MTok";
    public static final String SONNET_OUTPUT_RATE = "Sonnet Output USD Per MTok";
    public static final String SONNET_CACHE_WRITE_RATE = "Sonnet Cache Write USD Per MTok";
    public static final String SONNET_CACHE_READ_RATE = "Sonnet Cache Read USD Per MTok";

    // Defaults, carried verbatim from the requirement.
    public static final String DEFAULT_WORKSPACE = "syncappinc";
    public static final String DEFAULT_MODEL = "claude-opus-5-5";
    public static final String ALTERNATE_MODEL = "claude-sonnet-5-5";
    public static final String DEFAULT_EXCLUDED_GLOBS =
            "**/package-lock.json, **/yarn.lock, **/*.min.js, **/generated/**, **/build/**, **/dist/**, "
                    + "**/*.svg, **/*.snap";
    public static final double DEFAULT_MINIMUM_CONFIDENCE = 0.7d;
    public static final double DEFAULT_MAX_FINDINGS = 10.0d;
    public static final double DEFAULT_MAX_DIFF_LINES = 3000.0d;

    private AttributeKeys() {

        throw new AssertionError("constants holder");
    }
}
