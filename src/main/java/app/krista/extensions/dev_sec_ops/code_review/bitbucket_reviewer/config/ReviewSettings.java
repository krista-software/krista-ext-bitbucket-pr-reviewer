package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config;

import java.util.Map;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.ModelPricing;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.PathGlobMatcher;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.RepositoryFilter;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;

/**
 * An immutable snapshot of the Setup-tab configuration, with the derived filters already compiled.
 *
 * INVOKER_UPDATED simply builds a new snapshot and swaps it in, which is what "rebuild clients and
 * filters without a restart" means in practice.
 */
public record ReviewSettings(String workspace,
                             String webhookSecret,
                             String anthropicApiKey,
                             String model,
                             ReviewMode reviewMode,
                             Severity minimumSeverity,
                             double minimumConfidence,
                             int maxFindingsPerPr,
                             RepositoryFilter repositoryFilter,
                             PathGlobMatcher excludedPaths,
                             int maxDiffLines,
                             double monthlyBudgetUsd,
                             ModelPricing opusPricing,
                             ModelPricing sonnetPricing) {

    public static ReviewSettings from(Map<String, Object> attributes) {

        Map<String, Object> safe = attributes == null ? Map.of() : attributes;
        return new ReviewSettings(
                text(safe, AttributeKeys.WORKSPACE, AttributeKeys.DEFAULT_WORKSPACE),
                text(safe, AttributeKeys.WEBHOOK_SECRET, ""),
                text(safe, AttributeKeys.ANTHROPIC_API_KEY, ""),
                text(safe, AttributeKeys.MODEL, AttributeKeys.DEFAULT_MODEL),
                ReviewMode.parse(text(safe, AttributeKeys.REVIEW_MODE, ReviewMode.DRY_RUN.name())),
                Severity.parse(text(safe, AttributeKeys.MINIMUM_SEVERITY, Severity.MEDIUM.name()), Severity.MEDIUM),
                number(safe, AttributeKeys.MINIMUM_CONFIDENCE, AttributeKeys.DEFAULT_MINIMUM_CONFIDENCE),
                (int) number(safe, AttributeKeys.MAX_FINDINGS, AttributeKeys.DEFAULT_MAX_FINDINGS),
                RepositoryFilter.of(text(safe, AttributeKeys.REPO_ALLOWLIST, ""),
                        text(safe, AttributeKeys.REPO_DENYLIST, "")),
                PathGlobMatcher.compile(text(safe, AttributeKeys.EXCLUDED_PATH_GLOBS,
                        AttributeKeys.DEFAULT_EXCLUDED_GLOBS)),
                (int) number(safe, AttributeKeys.MAX_DIFF_LINES, AttributeKeys.DEFAULT_MAX_DIFF_LINES),
                number(safe, AttributeKeys.MONTHLY_BUDGET_USD, 0.0d),
                pricing(safe, AttributeKeys.OPUS_INPUT_RATE, AttributeKeys.OPUS_OUTPUT_RATE,
                        AttributeKeys.OPUS_CACHE_WRITE_RATE, AttributeKeys.OPUS_CACHE_READ_RATE),
                pricing(safe, AttributeKeys.SONNET_INPUT_RATE, AttributeKeys.SONNET_OUTPUT_RATE,
                        AttributeKeys.SONNET_CACHE_WRITE_RATE, AttributeKeys.SONNET_CACHE_READ_RATE));
    }

    /** Pricing for whichever model is configured; an unknown model id gets the Opus rates. */
    public ModelPricing pricingForModel() {

        if (AttributeKeys.ALTERNATE_MODEL.equalsIgnoreCase(model)) {

            return sonnetPricing;
        }
        return opusPricing;
    }

    public boolean budgetEnforced() {

        return monthlyBudgetUsd > 0.0d;
    }

    private static ModelPricing pricing(Map<String, Object> attributes, String inKey, String outKey,
                                        String cacheWriteKey, String cacheReadKey) {

        return new ModelPricing(
                number(attributes, inKey, 0.0d),
                number(attributes, outKey, 0.0d),
                number(attributes, cacheWriteKey, 0.0d),
                number(attributes, cacheReadKey, 0.0d));
    }

    private static String text(Map<String, Object> attributes, String key, String fallback) {

        Object value = attributes.get(key);
        if (value == null) {

            return fallback;
        }
        String asText = String.valueOf(value).trim();
        return asText.isEmpty() ? fallback : asText;
    }

    private static double number(Map<String, Object> attributes, String key, double fallback) {

        Object value = attributes.get(key);
        if (value == null) {

            return fallback;
        }
        if (value instanceof Number number) {

            return number.doubleValue();
        }
        String asText = String.valueOf(value).trim();
        if (asText.isEmpty()) {

            return fallback;
        }
        try {

            return Double.parseDouble(asText);
        }
        catch (NumberFormatException notANumber) {

            return fallback;
        }
    }
}
