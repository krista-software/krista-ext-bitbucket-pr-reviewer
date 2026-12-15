package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * A fake Bitbucket Cloud over real HTTP.
 *
 * Keeps server-side comment state, so re-review, fingerprint suppression and the single-summary
 * rule are all observable exactly as they would be against the real API.
 */
public final class FakeBitbucket implements AutoCloseable {

    public static final String WORKSPACE = "syncappinc";
    public static final String BOT_ACCOUNT_ID = "bot:557058:aaaa-bbbb";

    private final FakeHttpServer server;
    private final Map<Long, JsonObject> comments = new LinkedHashMap<>();
    private final AtomicLong nextCommentId = new AtomicLong(9000);

    private String pullRequestJson;
    private String unifiedDiff = "";
    private final Map<String, String> filesAtCommit = new LinkedHashMap<>();
    private final Map<String, String> rulesFiles = new LinkedHashMap<>();

    public FakeBitbucket() throws IOException {

        this.server = new FakeHttpServer();
        this.pullRequestJson = Fixtures.pullRequest(42, "Add retry handling", "Please review.",
                false, "author:123", "alice", "abc123def456", "feature/retry", "main", "OPEN");
        registerRoutes();
    }

    public String baseUrl() {

        return server.baseUrl() + "/2.0";
    }

    public FakeHttpServer server() {

        return server;
    }

    // ------------------------------------------------------------------ scenario configuration

    public FakeBitbucket withPullRequest(String json) {

        this.pullRequestJson = json;
        return this;
    }

    public FakeBitbucket withDiff(String diff) {

        this.unifiedDiff = diff;
        return this;
    }

    public FakeBitbucket withFile(String path, String content) {

        filesAtCommit.put(path, content);
        return this;
    }

    public FakeBitbucket withRulesFile(String fileName, String content) {

        rulesFiles.put(fileName, content);
        return this;
    }

    /** Seeds a comment as if a previous review had posted it. */
    public long seedComment(String rawBody, String inlinePath, Integer inlineTo, boolean resolved) {

        long id = nextCommentId.incrementAndGet();
        comments.put(id, buildComment(id, rawBody, inlinePath, inlineTo, resolved));
        return id;
    }

    public List<JsonObject> storedComments() {

        return new ArrayList<>(comments.values());
    }

    public List<String> storedCommentBodies() {

        List<String> bodies = new ArrayList<>();
        for (JsonObject comment : comments.values()) {

            bodies.add(comment.getAsJsonObject("content").get("raw").getAsString());
        }
        return bodies;
    }

    public List<RecordedRequest> receivedMatching(String method, String pathFragment) {

        return server.receivedMatching(method, pathFragment);
    }

    public void on(String method, String pathFragment, FakeHttpServer.Responder responder) {

        server.on(method, pathFragment, responder);
    }

    // ------------------------------------------------------------------ routes

    /**
     * Registration order matters: {@code on} prepends, so a LATER registration wins. The generic
     * routes go first and the more specific sub-resources after them.
     */
    private void registerRoutes() {

        // Generic: anything under /pullrequests/ that no more specific route claims is the PR itself.
        server.on("GET", "/pullrequests/", request -> FakeHttpServer.Reply.json(200, pullRequestJson));

        server.on("GET", "/workspaces/", request ->
                FakeHttpServer.Reply.json(200, "{\"uuid\":\"{ws}\",\"slug\":\"" + WORKSPACE
                        + "\",\"name\":\"SyncApp Inc\"}"));

        server.on("GET", "/2.0/user", request ->
                FakeHttpServer.Reply.json(200, "{\"account_id\":\"" + BOT_ACCOUNT_ID
                        + "\",\"nickname\":\"krista-reviewer\"}"));

        server.on("GET", "/diffstat", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"pagelen\":100,\"size\":0,\"values\":[]}"));

        server.on("GET", "/diff", request -> FakeHttpServer.Reply.text(200, unifiedDiff));

        server.on("GET", "/src/", this::serveSource);

        server.on("GET", "/comments", request -> FakeHttpServer.Reply.json(200, commentsPage()));

        server.on("POST", "/comments", this::createComment);

        server.on("PUT", "/comments/", this::updateComment);

        server.on("PUT", "/reports/", request ->
                FakeHttpServer.Reply.json(200, "{\"title\":\"Krista AI code review\"}"));

        server.on("POST", "/annotations", request -> FakeHttpServer.Reply.json(200, "[]"));

        server.on("GET", "/hooks", request ->
                FakeHttpServer.Reply.json(200, "{\"page\":1,\"pagelen\":100,\"size\":0,\"values\":[]}"));

        server.on("POST", "/hooks", request ->
                FakeHttpServer.Reply.json(201, "{\"uuid\":\"{hook-1}\",\"url\":\"" + urlOf(request.body())
                        + "\",\"active\":true,\"subject_type\":\"workspace\","
                        + "\"events\":[\"pullrequest:created\",\"pullrequest:updated\"]}"));
    }

    private FakeHttpServer.Reply serveSource(RecordedRequest request) {

        String path = request.path();
        for (Map.Entry<String, String> rule : rulesFiles.entrySet()) {

            if (path.endsWith("/" + rule.getKey())) {

                return FakeHttpServer.Reply.text(200, rule.getValue());
            }
        }
        for (Map.Entry<String, String> file : filesAtCommit.entrySet()) {

            if (path.endsWith("/" + file.getKey())) {

                return FakeHttpServer.Reply.text(200, file.getValue());
            }
        }
        return FakeHttpServer.Reply.json(404, "{\"type\":\"error\",\"error\":{\"message\":\"not found\"}}");
    }

    private FakeHttpServer.Reply createComment(RecordedRequest request) {

        JsonObject payload = JsonParser.parseString(request.body()).getAsJsonObject();
        String raw = payload.getAsJsonObject("content").get("raw").getAsString();
        String inlinePath = null;
        Integer inlineTo = null;
        if (payload.has("inline")) {

            JsonObject inline = payload.getAsJsonObject("inline");
            inlinePath = inline.get("path").getAsString();
            inlineTo = inline.get("to").getAsInt();
        }
        long id = nextCommentId.incrementAndGet();
        JsonObject stored = buildComment(id, raw, inlinePath, inlineTo, false);
        comments.put(id, stored);
        return FakeHttpServer.Reply.json(201, stored.toString());
    }

    private FakeHttpServer.Reply updateComment(RecordedRequest request) {

        long id = commentIdOf(request.path());
        JsonObject existing = comments.get(id);
        if (existing == null) {

            return FakeHttpServer.Reply.json(404, "{}");
        }
        JsonObject payload = JsonParser.parseString(request.body()).getAsJsonObject();
        String raw = payload.getAsJsonObject("content").get("raw").getAsString();
        existing.getAsJsonObject("content").addProperty("raw", raw);
        return FakeHttpServer.Reply.json(200, existing.toString());
    }

    private long commentIdOf(String path) {

        String tail = path.substring(path.lastIndexOf('/') + 1);
        try {

            return Long.parseLong(tail);
        }
        catch (NumberFormatException notAnId) {

            return -1L;
        }
    }

    private JsonObject buildComment(long id, String raw, String inlinePath, Integer inlineTo,
                                    boolean resolved) {

        JsonObject content = new JsonObject();
        content.addProperty("raw", raw);

        JsonObject user = new JsonObject();
        user.addProperty("account_id", BOT_ACCOUNT_ID);
        user.addProperty("nickname", "krista-reviewer");

        JsonObject comment = new JsonObject();
        comment.addProperty("id", id);
        comment.add("content", content);
        comment.add("user", user);
        comment.addProperty("deleted", false);
        if (inlinePath != null) {

            JsonObject inline = new JsonObject();
            inline.addProperty("path", inlinePath);
            inline.addProperty("to", inlineTo);
            comment.add("inline", inline);
        }
        if (resolved) {

            JsonObject resolution = new JsonObject();
            resolution.addProperty("type", "comment_resolution");
            comment.add("resolution", resolution);
        }
        return comment;
    }

    private String commentsPage() {

        StringBuilder values = new StringBuilder();
        for (JsonObject comment : comments.values()) {

            if (values.length() > 0) {

                values.append(',');
            }
            values.append(comment);
        }
        return "{\"page\":1,\"pagelen\":100,\"size\":" + comments.size()
                + ",\"values\":[" + values + "]}";
    }

    private String urlOf(String body) {

        try {

            return JsonParser.parseString(body).getAsJsonObject().get("url").getAsString();
        }
        catch (RuntimeException notJson) {

            return "";
        }
    }

    @Override
    public void close() {

        server.close();
    }
}
