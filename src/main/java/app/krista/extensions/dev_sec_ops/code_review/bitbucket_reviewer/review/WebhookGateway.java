package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.WebhookEventParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security.WebhookSignatureVerifier;

/**
 * The webhook admission decision, with no JAX-RS in sight.
 *
 * Pulled out of the resource so the signature, parsing and enqueue behaviour can be tested as the
 * real production code rather than as a reimplementation of it. {@code WebhookResource} is then a
 * thin adapter that maps {@link Decision} onto an HTTP status.
 */
public final class WebhookGateway {

    private static final Logger LOG = LoggerFactory.getLogger(WebhookGateway.class);

    private final Supplier<String> secretSupplier;
    private final Consumer<ReviewRequest> enqueue;
    private final WebhookEventParser eventParser = new WebhookEventParser();

    public WebhookGateway(Supplier<String> secretSupplier, Consumer<ReviewRequest> enqueue) {

        this.secretSupplier = secretSupplier;
        this.enqueue = enqueue;
    }

    public Decision handle(String signatureHeader, String eventKey, byte[] rawBody, String requestUuid) {

        if (!isSignatureValid(signatureHeader, rawBody)) {

            LOG.warn("Rejecting webhook delivery {}: the X-Hub-Signature did not verify.", requestUuid);
            return Decision.unauthorized("bad signature");
        }

        String body = rawBody == null ? "" : new String(rawBody, java.nio.charset.StandardCharsets.UTF_8);
        Optional<ReviewRequest> request = eventParser.parse(eventKey, body);
        if (request.isEmpty()) {

            LOG.info("Ignoring webhook delivery {}: event '{}' carried no usable pull-request payload.",
                    requestUuid, eventKey);
            return Decision.skipped("unparseable payload");
        }
        return accept(request.get(), requestUuid);
    }

    private Decision accept(ReviewRequest request, String requestUuid) {

        try {

            enqueue.accept(request);
            LOG.info("Accepted webhook delivery {} for {} ({}).", requestUuid, request.key(),
                    request.eventKey());
            return Decision.accepted(request);
        }
        catch (RuntimeException enqueueFailure) {

            LOG.error("Could not enqueue review for {}", request.key(), enqueueFailure);
            return Decision.skipped("could not enqueue");
        }
    }

    /**
     * No secret configured means nothing can be verified, so everything is rejected.
     *
     * Failing closed is the only safe default: accepting unverified deliveries would let anyone who
     * learns the URL drive Anthropic spend and post comments as the bot.
     */
    private boolean isSignatureValid(String signatureHeader, byte[] rawBody) {

        String secret = secretSupplier.get();
        if (secret == null || secret.isBlank()) {

            LOG.error("No Webhook Secret is configured; inbound deliveries cannot be verified and are all "
                    + "being rejected. Set it on the Setup tab and re-run Register Workspace Webhook.");
            return false;
        }
        return new WebhookSignatureVerifier(secret).isValid(signatureHeader, rawBody == null
                ? new byte[0] : rawBody);
    }

    /** What the resource should answer, and the request that was enqueued if any. */
    public record Decision(int httpStatus, String status, String reason, ReviewRequest enqueued) {

        static Decision accepted(ReviewRequest request) {

            return new Decision(202, "ACCEPTED", null, request);
        }

        static Decision skipped(String reason) {

            return new Decision(202, "SKIPPED", reason, null);
        }

        static Decision unauthorized(String reason) {

            return new Decision(401, "REJECTED", reason, null);
        }

        public String toJson() {

            if (reason == null) {

                return "{\"status\":\"" + status + "\"}";
            }
            return "{\"status\":\"" + status + "\",\"reason\":\"" + reason + "\"}";
        }
    }
}
