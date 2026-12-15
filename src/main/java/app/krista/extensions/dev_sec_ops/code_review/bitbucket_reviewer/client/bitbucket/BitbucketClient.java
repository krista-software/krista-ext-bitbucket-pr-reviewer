package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;

/**
 * Bitbucket Cloud REST v2 client.
 *
 * Composition, not inheritance: it owns an {@link HttpTransport} and a {@link RetryHelper} and adds
 * only the Bitbucket-specific knowledge — pagination via {@code next}, the diff redirect, and the
 * JSON shapes. The {@code Authorization} header is produced per call by the supplied
 * {@link AuthorizationSupplier} so the credential is never held as a field on this object and never
 * appears in a log line or an exception message.
 */
public final class BitbucketClient {

    public static final String DEFAULT_BASE_URL = "https://api.bitbucket.org/2.0";

    private static final int PAGE_LENGTH = 100;
    private static final int MAX_PAGES = 100;

    private final String baseUrl;
    private final AuthorizationSupplier authorization;
    private final HttpTransport transport;
    private final RetryHelper retryHelper;

    public BitbucketClient(String baseUrl, AuthorizationSupplier authorization, HttpTransport transport,
                           RetryHelper retryHelper) {

        this.baseUrl = stripTrailingSlash(baseUrl);
        this.authorization = authorization;
        this.transport = transport;
        this.retryHelper = retryHelper;
    }

    // ---------------------------------------------------------------- connection / identity

    /** {@code GET /workspaces/{workspace}} — the Test Connection probe. */
    public String getWorkspaceName(String workspace) throws HttpCallException {

        JsonObject json = getJson("Get workspace", path("/workspaces/" + encode(workspace)));
        return optString(json, "name", workspace);
    }

    /** {@code GET /user} — resolves the bot's own account id so "author is the bot" can be filtered. */
    public Optional<String> getCurrentAccountId() throws HttpCallException {

        try {

            JsonObject json = getJson("Get current user", path("/user"));
            String accountId = optString(json, "account_id", null);
            return Optional.ofNullable(accountId);
        }
        catch (HttpCallException failure) {

            if (failure.statusCode() == 403 || failure.statusCode() == 401) {

                // A workspace access token has no user identity; the bot-author filter then relies on
                // the configured nickname instead. Not fatal.
                return Optional.empty();
            }
            throw failure;
        }
    }

    // ---------------------------------------------------------------- pull request reads

    public PullRequestInfo getPullRequest(String workspace, String repoSlug, long prId) throws HttpCallException {

        JsonObject json = getJson("Get pull request",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug) + "/pullrequests/" + prId));
        return toPullRequestInfo(json);
    }

    public List<DiffstatEntry> getDiffstat(String workspace, String repoSlug, long prId) throws HttpCallException {

        List<JsonObject> values = getPaginated("Get diffstat",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/pullrequests/" + prId + "/diffstat?pagelen=" + PAGE_LENGTH));
        List<DiffstatEntry> entries = new ArrayList<>(values.size());
        for (JsonObject value : values) {

            entries.add(new DiffstatEntry(
                    optString(value, "status", "modified"),
                    nestedString(value, "old", "path"),
                    nestedString(value, "new", "path"),
                    (int) optNumber(value, "lines_added", 0),
                    (int) optNumber(value, "lines_removed", 0)));
        }
        return entries;
    }

    /** {@code GET .../diff} — Bitbucket 302s to a signed URL; the transport follows it. */
    public String getUnifiedDiff(String workspace, String repoSlug, long prId) throws HttpCallException {

        HttpTransport.HttpResult result = get("Get pull request diff",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/pullrequests/" + prId + "/diff"));
        return result.body() == null ? "" : result.body();
    }

    /** {@code GET /src/{commit}/{path}} — {@link Optional#empty()} on 404, which is not an error. */
    public Optional<String> getFileAtCommit(String workspace, String repoSlug, String commit, String filePath)
            throws HttpCallException {

        HttpTransport.HttpResult result = get("Get file at commit",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/src/" + encode(commit) + "/" + encodePath(filePath)));
        if (result.notFound()) {

            return Optional.empty();
        }
        return Optional.ofNullable(result.body());
    }

    /** CLAUDE.md / REVIEW.md at the destination branch. A 404 is the normal case. */
    public Optional<String> getRepoRulesFile(String workspace, String repoSlug, String destinationBranch,
                                             String rulesFileName) throws HttpCallException {

        return getFileAtCommit(workspace, repoSlug, destinationBranch, rulesFileName);
    }

    public List<PullRequestComment> listComments(String workspace, String repoSlug, long prId)
            throws HttpCallException {

        List<JsonObject> values = getPaginated("List pull request comments",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/pullrequests/" + prId + "/comments?pagelen=" + PAGE_LENGTH));
        List<PullRequestComment> comments = new ArrayList<>(values.size());
        for (JsonObject value : values) {

            comments.add(toComment(value));
        }
        return comments;
    }

    // ---------------------------------------------------------------- pull request writes

    public PullRequestComment createInlineComment(String workspace, String repoSlug, long prId, String body,
                                                  String filePath, int newLine) throws HttpCallException {

        JsonObject inline = new JsonObject();
        inline.addProperty("path", filePath);
        inline.addProperty("to", newLine);
        return postComment(workspace, repoSlug, prId, body, inline);
    }

    public PullRequestComment createComment(String workspace, String repoSlug, long prId, String body)
            throws HttpCallException {

        return postComment(workspace, repoSlug, prId, body, null);
    }

    public PullRequestComment updateComment(String workspace, String repoSlug, long prId, long commentId,
                                            String body) throws HttpCallException {

        JsonObject payload = commentPayload(body, null);
        JsonObject json = sendJson("Update pull request comment", "PUT",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/pullrequests/" + prId + "/comments/" + commentId),
                payload.toString());
        return toComment(json);
    }

    // ---------------------------------------------------------------- code insights

    public void putCodeInsightsReport(String workspace, String repoSlug, String commit, String reportKey,
                                      String title, String details, String result, int findingCount)
            throws HttpCallException {

        JsonObject payload = new JsonObject();
        payload.addProperty("title", title);
        payload.addProperty("details", details);
        payload.addProperty("report_type", "BUG");
        payload.addProperty("reporter", "Krista Bitbucket AI PR Reviewer");
        payload.addProperty("result", result);

        JsonArray data = new JsonArray();
        JsonObject countRow = new JsonObject();
        countRow.addProperty("title", "Findings");
        countRow.addProperty("type", "NUMBER");
        countRow.addProperty("value", findingCount);
        data.add(countRow);
        payload.add("data", data);

        sendJson("Put Code Insights report", "PUT",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/commit/" + encode(commit) + "/reports/" + encode(reportKey)),
                payload.toString());
    }

    public void postCodeInsightsAnnotations(String workspace, String repoSlug, String commit, String reportKey,
                                            List<Map<String, Object>> annotations) throws HttpCallException {

        if (annotations.isEmpty()) {

            return;
        }
        JsonArray payload = new JsonArray();
        for (Map<String, Object> annotation : annotations) {

            JsonObject row = new JsonObject();
            annotation.forEach((key, value) -> {

                if (value instanceof Number number) {

                    row.addProperty(key, number);
                }
                else {

                    row.addProperty(key, String.valueOf(value));
                }
            });
            payload.add(row);
        }
        send("Post Code Insights annotations", "POST",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/commit/" + encode(commit) + "/reports/" + encode(reportKey) + "/annotations"),
                payload.toString());
    }

    // ---------------------------------------------------------------- webhook administration

    /** Idempotent: an existing hook with the same URL is updated in place rather than duplicated. */
    public WebhookRegistration registerWorkspaceWebhook(String workspace, String callbackUrl, String secret,
                                                        List<String> events) throws HttpCallException {

        Optional<String> existingUuid = findWebhookUuidByUrl(workspace, callbackUrl);
        JsonObject payload = webhookPayload(callbackUrl, secret, events);

        if (existingUuid.isPresent()) {

            JsonObject updated = sendJson("Update workspace webhook", "PUT",
                    path("/workspaces/" + encode(workspace) + "/hooks/" + encode(existingUuid.get())),
                    payload.toString());
            return toWebhookRegistration(updated, true);
        }
        JsonObject created = sendJson("Create workspace webhook", "POST",
                path("/workspaces/" + encode(workspace) + "/hooks"), payload.toString());
        return toWebhookRegistration(created, false);
    }

    private Optional<String> findWebhookUuidByUrl(String workspace, String callbackUrl) throws HttpCallException {

        List<JsonObject> hooks = getPaginated("List workspace webhooks",
                path("/workspaces/" + encode(workspace) + "/hooks?pagelen=" + PAGE_LENGTH));
        for (JsonObject hook : hooks) {

            if (callbackUrl.equals(optString(hook, "url", null))) {

                return Optional.ofNullable(optString(hook, "uuid", null));
            }
        }
        return Optional.empty();
    }

    private JsonObject webhookPayload(String callbackUrl, String secret, List<String> events) {

        JsonObject payload = new JsonObject();
        payload.addProperty("description", "Krista Bitbucket AI PR Reviewer");
        payload.addProperty("url", callbackUrl);
        payload.addProperty("active", true);
        if (secret != null && !secret.isBlank()) {

            payload.addProperty("secret", secret);
        }
        JsonArray eventArray = new JsonArray();
        events.forEach(eventArray::add);
        payload.add("events", eventArray);
        return payload;
    }

    // ---------------------------------------------------------------- plumbing

    private PullRequestComment postComment(String workspace, String repoSlug, long prId, String body,
                                           JsonObject inline) throws HttpCallException {

        JsonObject json = sendJson("Create pull request comment", "POST",
                path("/repositories/" + encode(workspace) + "/" + encode(repoSlug)
                        + "/pullrequests/" + prId + "/comments"),
                commentPayload(body, inline).toString());
        return toComment(json);
    }

    private JsonObject commentPayload(String body, JsonObject inline) {

        JsonObject content = new JsonObject();
        content.addProperty("raw", body);
        JsonObject payload = new JsonObject();
        payload.add("content", content);
        if (inline != null) {

            payload.add("inline", inline);
        }
        return payload;
    }

    private PullRequestInfo toPullRequestInfo(JsonObject json) {

        JsonObject author = json.getAsJsonObject("author");
        return new PullRequestInfo(
                (long) optNumber(json, "id", 0),
                optString(json, "title", ""),
                optString(json, "description", ""),
                optString(json, "state", "OPEN"),
                optBoolean(json, "draft", false),
                author == null ? null : optString(author, "account_id", null),
                author == null ? null : optString(author, "nickname", null),
                nestedString(json, "source", "commit", "hash"),
                nestedString(json, "source", "branch", "name"),
                nestedString(json, "destination", "branch", "name"),
                nestedString(json, "links", "html", "href"));
    }

    private PullRequestComment toComment(JsonObject json) {

        JsonObject user = json.getAsJsonObject("user");
        JsonObject inline = json.has("inline") && json.get("inline").isJsonObject()
                ? json.getAsJsonObject("inline") : null;
        boolean resolved = json.has("resolution") && !json.get("resolution").isJsonNull();
        Integer inlineTo = null;
        if (inline != null && inline.has("to") && !inline.get("to").isJsonNull()) {

            inlineTo = (int) optNumber(inline, "to", 0);
        }
        return new PullRequestComment(
                (long) optNumber(json, "id", 0),
                nestedString(json, "content", "raw"),
                user == null ? null : optString(user, "account_id", null),
                inline == null ? null : optString(inline, "path", null),
                inlineTo,
                resolved,
                optBoolean(json, "deleted", false));
    }

    private WebhookRegistration toWebhookRegistration(JsonObject json, boolean updated) {

        List<String> events = new ArrayList<>();
        if (json.has("events") && json.get("events").isJsonArray()) {

            for (JsonElement element : json.getAsJsonArray("events")) {

                events.add(element.getAsString());
            }
        }
        return new WebhookRegistration(
                optString(json, "uuid", ""),
                optString(json, "url", ""),
                optString(json, "description", ""),
                optBoolean(json, "active", true),
                optString(json, "subject_type", "workspace"),
                events,
                updated);
    }

    /** Walks {@code next} until exhausted, with a hard page cap so a server bug cannot loop forever. */
    private List<JsonObject> getPaginated(String operation, URI firstPage) throws HttpCallException {

        List<JsonObject> all = new ArrayList<>();
        URI next = firstPage;
        int page = 0;
        while (next != null && page < MAX_PAGES) {

            JsonObject json = getJson(operation, next);
            if (json.has("values") && json.get("values").isJsonArray()) {

                for (JsonElement element : json.getAsJsonArray("values")) {

                    if (element.isJsonObject()) {

                        all.add(element.getAsJsonObject());
                    }
                }
            }
            String nextUrl = optString(json, "next", null);
            next = (nextUrl == null || nextUrl.isBlank()) ? null : URI.create(nextUrl);
            page++;
        }
        return all;
    }

    private JsonObject getJson(String operation, URI uri) throws HttpCallException {

        return parseObject(get(operation, uri).body(), operation);
    }

    private JsonObject sendJson(String operation, String method, URI uri, String body) throws HttpCallException {

        return parseObject(send(operation, method, uri, body).body(), operation);
    }

    private HttpTransport.HttpResult get(String operation, URI uri) throws HttpCallException {

        return retryHelper.execute(operation, () -> transport.send("GET", uri, readHeaders(), null));
    }

    private HttpTransport.HttpResult send(String operation, String method, URI uri, String body)
            throws HttpCallException {

        return retryHelper.execute(operation, () -> transport.send(method, uri, writeHeaders(), body));
    }

    private Map<String, String> readHeaders() throws HttpCallException {

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Authorization", authorization.authorizationHeader());
        headers.put("Accept", "application/json");
        return headers;
    }

    private Map<String, String> writeHeaders() throws HttpCallException {

        Map<String, String> headers = readHeaders();
        headers.put("Content-Type", "application/json");
        return headers;
    }

    private JsonObject parseObject(String body, String operation) throws HttpCallException {

        if (body == null || body.isBlank()) {

            return new JsonObject();
        }
        try {

            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) {

                throw new HttpCallException(0, operation + ": expected a JSON object from Bitbucket", false);
            }
            return parsed.getAsJsonObject();
        }
        catch (com.google.gson.JsonParseException badJson) {

            throw new HttpCallException(0, operation + ": Bitbucket returned unparseable JSON", false, badJson);
        }
    }

    private URI path(String relative) {

        return URI.create(baseUrl + relative);
    }

    private static String encode(String value) {

        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
    }

    /** File paths keep their slashes; only each segment is escaped. */
    private static String encodePath(String filePath) {

        if (filePath == null || filePath.isBlank()) {

            return "";
        }
        String[] segments = filePath.split("/");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {

            if (i > 0) {

                out.append('/');
            }
            out.append(encode(segments[i]));
        }
        return out.toString();
    }

    private static String stripTrailingSlash(String url) {

        if (url == null || url.isBlank()) {

            return DEFAULT_BASE_URL;
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static String optString(JsonObject object, String key, String fallback) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return fallback;
        }
        return element.getAsString();
    }

    private static double optNumber(JsonObject object, String key, double fallback) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return fallback;
        }
        try {

            return element.getAsDouble();
        }
        catch (NumberFormatException notANumber) {

            return fallback;
        }
    }

    private static boolean optBoolean(JsonObject object, String key, boolean fallback) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return fallback;
        }
        try {

            return element.getAsBoolean();
        }
        catch (RuntimeException notABoolean) {

            return fallback;
        }
    }

    private static String nestedString(JsonObject root, String... pathSegments) {

        JsonObject current = root;
        for (int i = 0; i < pathSegments.length - 1; i++) {

            if (current == null || !current.has(pathSegments[i]) || !current.get(pathSegments[i]).isJsonObject()) {

                return null;
            }
            current = current.getAsJsonObject(pathSegments[i]);
        }
        if (current == null) {

            return null;
        }
        return optString(current, pathSegments[pathSegments.length - 1], null);
    }

    /** Supplies a fresh {@code Authorization} header value per call (Basic, or Bearer for OAuth). */
    @FunctionalInterface
    public interface AuthorizationSupplier {

        String authorizationHeader() throws HttpCallException;
    }
}
