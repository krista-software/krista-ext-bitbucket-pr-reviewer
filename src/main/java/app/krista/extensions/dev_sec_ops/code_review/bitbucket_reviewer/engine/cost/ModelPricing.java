package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost;

/**
 * USD per million tokens for one model, supplied entirely by configuration.
 *
 * Every rate defaults to {@code 0.0}. That is a deliberate choice, not an oversight: hard-coding a
 * price this build cannot verify would make the monthly budget hard stop silently wrong the moment
 * published pricing moved. With zeroes the computed cost is 0.00 and the budget never trips, which
 * {@link #isConfigured()} lets the caller detect and warn about.
 */
public record ModelPricing(double inputPerMTok,
                           double outputPerMTok,
                           double cacheWritePerMTok,
                           double cacheReadPerMTok) {

    public static final ModelPricing UNPRICED = new ModelPricing(0.0d, 0.0d, 0.0d, 0.0d);

    public boolean isConfigured() {

        return inputPerMTok > 0.0d || outputPerMTok > 0.0d || cacheWritePerMTok > 0.0d || cacheReadPerMTok > 0.0d;
    }

    public double costUsd(TokenUsage usage) {

        if (usage == null) {

            return 0.0d;
        }
        double perToken = 1_000_000.0d;
        return usage.inputTokens() / perToken * inputPerMTok
                + usage.outputTokens() / perToken * outputPerMTok
                + usage.cacheCreationInputTokens() / perToken * cacheWritePerMTok
                + usage.cacheReadInputTokens() / perToken * cacheReadPerMTok;
    }
}
