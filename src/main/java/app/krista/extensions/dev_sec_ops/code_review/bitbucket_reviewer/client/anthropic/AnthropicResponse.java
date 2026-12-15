package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;

/** The concatenated text blocks of one Messages response, plus its token usage. */
public record AnthropicResponse(String text, String model, String stopReason, TokenUsage usage) { }
