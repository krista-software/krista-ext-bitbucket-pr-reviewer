package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic.AnthropicResponse;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.VerifyVerdict;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.FindingsParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.MalformedModelOutputException;

/**
 * Pass 2 — "verify". Each candidate is re-checked adversarially and dropped unless CONFIRMED at or
 * above the configured confidence.
 *
 * A finding whose verification call returns unparseable output is DROPPED, not kept: the whole point
 * of this pass is that anything unproven does not reach the pull request.
 */
public final class FindingVerifier {

    private static final Logger LOG = LoggerFactory.getLogger(FindingVerifier.class);
    private static final int MAX_TOKENS = 1500;

    private final AnthropicClient anthropicClient;
    private final PromptBuilder promptBuilder;
    private final FindingsParser parser;
    private final String model;
    private final double minimumConfidence;

    public FindingVerifier(AnthropicClient anthropicClient, PromptBuilder promptBuilder, FindingsParser parser,
                           String model, double minimumConfidence) {

        this.anthropicClient = anthropicClient;
        this.promptBuilder = promptBuilder;
        this.parser = parser;
        this.model = model;
        this.minimumConfidence = minimumConfidence;
    }

    public Result verifyAll(List<Finding> candidates, CodeLookup codeLookup) throws HttpCallException {

        List<Finding> survivors = new ArrayList<>();
        TokenUsage usage = TokenUsage.ZERO;

        for (Finding candidate : candidates) {

            Outcome outcome = verifyOne(candidate, codeLookup.codeFor(candidate));
            usage = usage.plus(outcome.usage());
            if (outcome.survivor() != null) {

                survivors.add(outcome.survivor());
            }
        }
        return new Result(survivors, usage);
    }

    private Outcome verifyOne(Finding candidate, String relevantCode) throws HttpCallException {

        String userContent = promptBuilder.verifyUserContent(candidate, relevantCode);
        AnthropicResponse response = anthropicClient.createMessage(model, MAX_TOKENS,
                List.of(promptBuilder.systemPromptCore()), userContent);
        try {

            VerifyVerdict verdict = parser.parseVerdict(response.text());
            return new Outcome(decide(candidate, verdict), response.usage());
        }
        catch (MalformedModelOutputException unparseable) {

            LOG.warn("Verification of '{}' at {}:{} returned unparseable output; dropping the finding: {}",
                    candidate.title(), candidate.path(), candidate.line(), unparseable.getMessage());
            return new Outcome(null, response.usage());
        }
    }

    private Finding decide(Finding candidate, VerifyVerdict verdict) {

        if (!verdict.confirmed()) {

            LOG.info("Verification REJECTED '{}' at {}:{} — {}",
                    candidate.title(), candidate.path(), candidate.line(), verdict.reason());
            return null;
        }
        double confidence = verdict.revisedConfidence() > 0.0d ? verdict.revisedConfidence() : candidate.confidence();
        if (confidence < minimumConfidence) {

            LOG.info("Verification confirmed '{}' at {}:{} but confidence {} is below the {} floor; dropping.",
                    candidate.title(), candidate.path(), candidate.line(), confidence, minimumConfidence);
            return null;
        }
        return candidate.withConfidence(confidence);
    }

    /** Supplies the code a given finding should be judged against. */
    @FunctionalInterface
    public interface CodeLookup {

        String codeFor(Finding finding);
    }

    public record Result(List<Finding> confirmed, TokenUsage usage) {

        public Result {

            confirmed = List.copyOf(confirmed);
        }
    }

    private record Outcome(Finding survivor, TokenUsage usage) { }
}
