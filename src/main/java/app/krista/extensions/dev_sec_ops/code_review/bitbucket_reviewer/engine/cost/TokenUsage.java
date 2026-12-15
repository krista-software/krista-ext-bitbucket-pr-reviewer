package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost;

/** Token counts from one Anthropic Messages response, including the prompt-cache breakdown. */
public record TokenUsage(long inputTokens, long outputTokens, long cacheCreationInputTokens, long cacheReadInputTokens) {

    public static final TokenUsage ZERO = new TokenUsage(0L, 0L, 0L, 0L);

    public TokenUsage plus(TokenUsage other) {

        return new TokenUsage(
                inputTokens + other.inputTokens,
                outputTokens + other.outputTokens,
                cacheCreationInputTokens + other.cacheCreationInputTokens,
                cacheReadInputTokens + other.cacheReadInputTokens);
    }
}
