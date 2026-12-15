package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.BitbucketClient;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestComment;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.WebhookRegistration;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport.FakeHttpServer;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport.RecordedRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Bitbucket client against a real local server: pagination, retries, and fail-fast on 401. */
class BitbucketClientTest {

    private FakeHttpServer server;
    private BitbucketClient client;

    @BeforeEach
    void start() throws IOException {

        server = new FakeHttpServer();
        client = new BitbucketClient(server.baseUrl() + "/2.0", () -> "Basic dGVzdDp0ZXN0",
                new HttpTransport(), RetryHelper.withoutDelays());
    }

    @AfterEach
    void stop() {

        server.close();
    }

    @Test
    @DisplayName("Pagination follows every 'next' link until it is absent")
    void paginationFollowsNextLinks() throws Exception {

        AtomicInteger page = new AtomicInteger();
        server.on("GET", "/comments", request -> {

            int current = page.incrementAndGet();
            if (current == 1) {

                return FakeHttpServer.Reply.json(200, "{\"page\":1,\"next\":\"" + server.baseUrl()
                        + "/2.0/page2/comments\",\"values\":[" + comment(1) + "," + comment(2) + "]}");
            }
            if (current == 2) {

                return FakeHttpServer.Reply.json(200, "{\"page\":2,\"next\":\"" + server.baseUrl()
                        + "/2.0/page3/comments\",\"values\":[" + comment(3) + "]}");
            }
            return FakeHttpServer.Reply.json(200, "{\"page\":3,\"values\":[" + comment(4) + "]}");
        });

        List<PullRequestComment> comments = client.listComments("ws", "repo", 1);

        assertEquals(4, comments.size(), "every page must be collected");
        assertEquals(3, page.get(), "exactly three pages were fetched");
    }

    @Test
    @DisplayName("A 429 carrying Retry-After is retried and then succeeds")
    void retryAfterIsHonoured() throws Exception {

        AtomicInteger calls = new AtomicInteger();
        server.on("GET", "/workspaces/", request -> {

            if (calls.incrementAndGet() <= 2) {

                return FakeHttpServer.Reply.rateLimited(1);
            }
            return FakeHttpServer.Reply.json(200, "{\"name\":\"SyncApp Inc\"}");
        });

        assertEquals("SyncApp Inc", client.getWorkspaceName("syncappinc"));
        assertEquals(3, calls.get(), "two rate-limited attempts then a success");
    }

    @Test
    @DisplayName("Five consecutive 429s give up rather than retrying forever")
    void retriesAreCappedAtFiveAttempts() {

        AtomicInteger calls = new AtomicInteger();
        server.on("GET", "/workspaces/", request -> {

            calls.incrementAndGet();
            return FakeHttpServer.Reply.rateLimited(1);
        });

        assertThrows(HttpCallException.class, () -> client.getWorkspaceName("syncappinc"));
        assertEquals(RetryHelper.MAX_ATTEMPTS, calls.get());
    }

    @Test
    @DisplayName("A 401 fails fast with an actionable message and is never retried")
    void unauthorizedFailsFast() {

        AtomicInteger calls = new AtomicInteger();
        server.on("GET", "/workspaces/", request -> {

            calls.incrementAndGet();
            return FakeHttpServer.Reply.unauthorized();
        });

        HttpCallException failure = assertThrows(HttpCallException.class,
                () -> client.getWorkspaceName("syncappinc"));

        assertEquals(1, calls.get(), "no retry on an auth failure");
        assertTrue(failure.actionable());
        assertFalse(failure.retryable());
        assertTrue(failure.getMessage().contains("Authentication tab"));
        assertTrue(failure.getMessage().contains("pullrequest:write"));
    }

    @Test
    @DisplayName("A 403 is treated the same way as a 401")
    void forbiddenFailsFast() {

        server.on("GET", "/workspaces/", request -> new FakeHttpServer.Reply(403,
                "{\"error\":{\"message\":\"forbidden\"}}", "application/json", java.util.Map.of()));

        HttpCallException failure = assertThrows(HttpCallException.class,
                () -> client.getWorkspaceName("syncappinc"));

        assertTrue(failure.actionable());
        assertEquals(403, failure.statusCode());
    }

    @Test
    @DisplayName("A 404 on a source file is an empty Optional, not an error")
    void missingSourceFileIsNotAnError() throws Exception {

        server.on("GET", "/src/", request -> FakeHttpServer.Reply.json(404, "{}"));

        Optional<String> rules = client.getRepoRulesFile("ws", "repo", "main", "CLAUDE.md");

        assertTrue(rules.isEmpty());
    }

    @Test
    @DisplayName("A file path keeps its slashes and each segment is escaped")
    void filePathSegmentsAreEscapedIndividually() throws Exception {

        server.on("GET", "/src/", request -> FakeHttpServer.Reply.text(200, "content"));

        client.getFileAtCommit("ws", "repo", "abc", "src/main/java/My Class.java");

        RecordedRequest request = server.receivedMatching("GET", "/src/").get(0);
        assertTrue(request.path().contains("/src/abc/src/main/java/"),
                "slashes are preserved: " + request.path());
        assertTrue(request.path().contains("My+Class.java") || request.path().contains("My%20Class.java"),
                "the space is escaped: " + request.path());
    }

    @Test
    @DisplayName("Webhook registration updates an existing hook with the same URL instead of duplicating")
    void webhookRegistrationIsIdempotent() throws Exception {

        String callbackUrl = "https://krista.example.com/extension/api/inv1/bitbucket_pr_reviewer/webhook";
        server.on("GET", "/hooks", request -> FakeHttpServer.Reply.json(200,
                "{\"page\":1,\"values\":[{\"uuid\":\"{existing}\",\"url\":\"" + callbackUrl + "\"}]}"));
        server.on("PUT", "/hooks/", request -> FakeHttpServer.Reply.json(200,
                "{\"uuid\":\"{existing}\",\"url\":\"" + callbackUrl + "\",\"active\":true,"
                        + "\"subject_type\":\"workspace\",\"events\":[\"pullrequest:created\"]}"));

        WebhookRegistration registration = client.registerWorkspaceWebhook("ws", callbackUrl, "secret",
                List.of("pullrequest:created", "pullrequest:updated"));

        assertTrue(registration.updated(), "an existing hook must be updated, not duplicated");
        assertEquals("{existing}", registration.uuid());
        assertTrue(server.receivedMatching("POST", "/hooks").isEmpty(),
                "no second hook may be created");
    }

    @Test
    @DisplayName("Webhook registration creates a hook when none matches the URL")
    void webhookRegistrationCreatesWhenAbsent() throws Exception {

        server.on("GET", "/hooks", request -> FakeHttpServer.Reply.json(200,
                "{\"page\":1,\"values\":[{\"uuid\":\"{other}\",\"url\":\"https://elsewhere/x\"}]}"));
        server.on("POST", "/hooks", request -> FakeHttpServer.Reply.json(201,
                "{\"uuid\":\"{new}\",\"url\":\"https://here/webhook\",\"active\":true,"
                        + "\"subject_type\":\"workspace\",\"events\":[\"pullrequest:created\"]}"));

        WebhookRegistration registration = client.registerWorkspaceWebhook("ws", "https://here/webhook",
                "secret", List.of("pullrequest:created", "pullrequest:updated"));

        assertFalse(registration.updated());
        assertEquals("{new}", registration.uuid());
    }

    @Test
    @DisplayName("The webhook secret is sent to Bitbucket but never echoed back in the result")
    void webhookSecretIsSentButNotReturned() throws Exception {

        server.on("GET", "/hooks", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"values\":[]}"));
        server.on("POST", "/hooks", request -> FakeHttpServer.Reply.json(201,
                "{\"uuid\":\"{new}\",\"url\":\"https://here/webhook\",\"active\":true,"
                        + "\"subject_type\":\"workspace\",\"events\":[]}"));

        WebhookRegistration registration = client.registerWorkspaceWebhook("ws", "https://here/webhook",
                "top-secret-value", List.of("pullrequest:created"));

        RecordedRequest created = server.receivedMatching("POST", "/hooks").get(0);
        assertTrue(created.body().contains("top-secret-value"), "Bitbucket needs the secret");
        assertFalse(registration.toString().contains("top-secret-value"),
                "but it must never come back out of this extension");
    }

    @Test
    @DisplayName("Every request carries the Authorization header from the supplier")
    void authorizationHeaderIsSuppliedPerCall() throws Exception {

        server.on("GET", "/workspaces/", request -> FakeHttpServer.Reply.json(200, "{\"name\":\"x\"}"));

        client.getWorkspaceName("ws");

        RecordedRequest request = server.receivedMatching("GET", "/workspaces/").get(0);
        assertEquals("Basic dGVzdDp0ZXN0", request.headers().get("authorization"));
    }

    private String comment(long id) {

        return "{\"id\":" + id + ",\"content\":{\"raw\":\"body " + id + "\"},"
                + "\"user\":{\"account_id\":\"a\"},\"deleted\":false}";
    }
}
