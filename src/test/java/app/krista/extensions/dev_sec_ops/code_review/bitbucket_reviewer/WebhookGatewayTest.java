package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security.WebhookSignatureVerifier;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRequest;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.WebhookGateway;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport.Fixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Scenarios 1 and 2: webhook admission — a valid signature is accepted, anything else is a 401. */
class WebhookGatewayTest {

    private static final String SECRET = "test-webhook-secret";

    private final List<ReviewRequest> enqueued = new ArrayList<>();
    private final WebhookGateway gateway = new WebhookGateway(() -> SECRET, enqueued::add);

    @Test
    @DisplayName("1. A correctly signed delivery returns 202 and enqueues exactly one review")
    void validSignatureIsAcceptedAndEnqueued() {

        byte[] body = eventBody("abc123def456");
        String signature = new WebhookSignatureVerifier(SECRET).sign(body);

        WebhookGateway.Decision decision = gateway.handle(signature,
                ReviewRequest.EVENT_CREATED, body, "req-1");

        assertEquals(202, decision.httpStatus());
        assertEquals("ACCEPTED", decision.status());
        assertEquals(1, enqueued.size());

        ReviewRequest request = enqueued.get(0);
        assertEquals("syncappinc/global-services", request.repoFullName());
        assertEquals("global-services", request.repoSlug());
        assertEquals("syncappinc", request.workspace());
        assertEquals(42L, request.prId());
        assertEquals("abc123def456", request.sourceCommitHash());
        assertEquals("syncappinc/global-services#42#abc123def456", request.key());
    }

    @Test
    @DisplayName("2a. A tampered signature returns 401 and nothing is processed")
    void badSignatureIsRejected() {

        byte[] body = eventBody("abc123def456");
        String wrong = new WebhookSignatureVerifier("a-different-secret").sign(body);

        WebhookGateway.Decision decision = gateway.handle(wrong,
                ReviewRequest.EVENT_CREATED, body, "req-2");

        assertEquals(401, decision.httpStatus());
        assertEquals("REJECTED", decision.status());
        assertTrue(enqueued.isEmpty(), "a rejected delivery must never be enqueued");
        assertNull(decision.enqueued());
    }

    @Test
    @DisplayName("2b. A missing signature header returns 401")
    void missingSignatureIsRejected() {

        WebhookGateway.Decision decision = gateway.handle(null,
                ReviewRequest.EVENT_CREATED, eventBody("abc"), "req-3");

        assertEquals(401, decision.httpStatus());
        assertTrue(enqueued.isEmpty());
    }

    @Test
    @DisplayName("2c. A body modified after signing returns 401")
    void modifiedBodyIsRejected() {

        byte[] original = eventBody("abc123def456");
        String signature = new WebhookSignatureVerifier(SECRET).sign(original);
        byte[] tampered = eventBody("evil999999999");

        WebhookGateway.Decision decision = gateway.handle(signature,
                ReviewRequest.EVENT_CREATED, tampered, "req-4");

        assertEquals(401, decision.httpStatus());
        assertTrue(enqueued.isEmpty());
    }

    @Test
    @DisplayName("2d. With no secret configured every delivery is rejected — fail closed")
    void noSecretConfiguredRejectsEverything() {

        List<ReviewRequest> captured = new ArrayList<>();
        WebhookGateway unconfigured = new WebhookGateway(() -> "", captured::add);
        byte[] body = eventBody("abc123def456");

        WebhookGateway.Decision decision = unconfigured.handle(
                new WebhookSignatureVerifier(SECRET).sign(body),
                ReviewRequest.EVENT_CREATED, body, "req-5");

        assertEquals(401, decision.httpStatus());
        assertTrue(captured.isEmpty());
    }

    @Test
    @DisplayName("A signed but unparseable payload is accepted-but-skipped, never enqueued")
    void unparseablePayloadIsSkipped() {

        byte[] body = "{\"not\":\"a pull request event\"}".getBytes(StandardCharsets.UTF_8);
        String signature = new WebhookSignatureVerifier(SECRET).sign(body);

        WebhookGateway.Decision decision = gateway.handle(signature,
                ReviewRequest.EVENT_CREATED, body, "req-6");

        assertEquals(202, decision.httpStatus());
        assertEquals("SKIPPED", decision.status());
        assertTrue(enqueued.isEmpty());
    }

    @Test
    @DisplayName("An unsupported event key still parses but is marked unsupported downstream")
    void unsupportedEventKeyIsCarriedThrough() {

        byte[] body = eventBody("abc123def456");
        String signature = new WebhookSignatureVerifier(SECRET).sign(body);

        WebhookGateway.Decision decision = gateway.handle(signature, "repo:push", body, "req-7");

        assertEquals(202, decision.httpStatus());
        assertNotNull(decision.enqueued());
        assertEquals("repo:push", decision.enqueued().eventKey());
        assertTrue(!decision.enqueued().isSupportedEvent(),
                "the orchestrator will skip it with UNSUPPORTED_EVENT");
    }

    private byte[] eventBody(String commitHash) {

        return Fixtures.webhookEvent("syncappinc/global-services", 42L, commitHash)
                .getBytes(StandardCharsets.UTF_8);
    }
}
