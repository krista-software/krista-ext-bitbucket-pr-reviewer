package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicResponse;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestInfo;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.FindingsParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.MalformedModelOutputException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageProfile;

/** Pass 1 — "find". One call per chunk, with exactly one repair retry on malformed JSON. */
public final class ClaudeReviewer {

    private static final Logger LOG = LoggerFactory.getLogger(ClaudeReviewer.class);
    private static final int MAX_TOKENS = 8000;
    private static final String SCHEMA_HINT = "{\"findings\": [ { \"path\": \"\", \"line\": 0, "
            + "\"severity\": \"\", \"category\": \"\", \"title\": \"\", \"explanation\": \"\", "
            + "\"failure_scenario\": \"\", \"suggested_fix\": \"\", \"confidence\": 0.0 } ]}";

    private final AnthropicClient anthropicClient;
    private final PromptBuilder promptBuilder;
    private final FindingsParser parser;
    private final String model;

    public ClaudeReviewer(AnthropicClient anthropicClient, PromptBuilder promptBuilder, FindingsParser parser,
                          String model) {

        this.anthropicClient = anthropicClient;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.model = model;
    }

    /**
     * @throws MalformedModelOutputException when even the repair retry fails — the orchestrator then
     *         marks the review Failed and posts nothing.
     */
    public Result find(PullRequestInfo pullRequest, ReviewChunk chunk, String repoRules,
                       List<LanguageProfile> profiles) throws HttpCallException, MalformedModelOutputException {

        List<String> systemBlocks = promptBuilder.findSystemBlocks(repoRules, profiles);
        String userContent = promptBuilder.findUserContent(pullRequest, chunk);

        AnthropicResponse first = anthropicClient.createMessage(model, MAX_TOKENS, systemBlocks, userContent);
        try {

            return new Result(parser.parseFindings(first.text()), first.usage());
        }
        catch (MalformedModelOutputException firstFailure) {

            LOG.warn("Model returned malformed findings JSON for {}; attempting one repair retry: {}",
                    chunk.fileDiff().path(), firstFailure.getMessage());
            return repair(systemBlocks, first, firstFailure);
        }
    }

    private Result repair(List<String> systemBlocks, AnthropicResponse first,
                          MalformedModelOutputException firstFailure)
            throws HttpCallException, MalformedModelOutputException {

        String repairPrompt = promptBuilder.repairUserContent(first.text(), SCHEMA_HINT);
        AnthropicResponse second = anthropicClient.createMessage(model, MAX_TOKENS, systemBlocks, repairPrompt);
        TokenUsage combined = first.usage().plus(second.usage());
        try {

            return new Result(parser.parseFindings(second.text()), combined);
        }
        catch (MalformedModelOutputException repairFailure) {

            MalformedModelOutputException fatal = new MalformedModelOutputException(
                    "Model output could not be parsed, and the repair retry also failed: "
                            + repairFailure.getMessage(), repairFailure);
            fatal.addSuppressed(firstFailure);
            throw fatal;
        }
    }

    /** Findings from one chunk, plus every token the chunk cost including the repair retry. */
    public record Result(List<Finding> findings, TokenUsage usage) {

        public Result {

            findings = new ArrayList<>(findings);
        }
    }
}
