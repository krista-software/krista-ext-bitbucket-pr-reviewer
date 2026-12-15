package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.anthropic;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpCallException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.HttpTransport;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.RetryHelper;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;

/**
 * Anthropic Messages API client.
 *
 * The system prompt is sent as a list of blocks so the static parts (role + untrusted-data rules +
 * output schema, repo rules, language checklists) can carry {@code cache_control: ephemeral}. Only
 * the per-chunk user turn varies, which is what makes prompt caching worth having here.
 *
 * {@code x-api-key} is supplied per call and is never stored on a field, logged, or included in an
 * exception message.
 */
public final class AnthropicClient {

    public static final String DEFAULT_BASE_URL = "https://api.anthropic.com";
    public static final String ANTHROPIC_VERSION = "2023-06-01";
    public static final String PROMPT_CACHING_BETA = "prompt-caching-2024-07-31";

    private final String baseUrl;
    private final String apiKey;
    private final HttpTransport transport;
    private final RetryHelper retryHelper;

    public AnthropicClient(String baseUrl, String apiKey, HttpTransport transport, RetryHelper retryHelper) {

        this.baseUrl = stripTrailingSlash(baseUrl);
        this.apiKey = apiKey;
        this.transport = transport;
        this.retryHelper = retryHelper;
    }

    /**
     * @param cacheableSystemBlocks static prompt text, marked for prompt caching
     * @param userContent           the per-chunk turn, never cached
     */
    public AnthropicResponse createMessage(String model, int maxTokens, List<String> cacheableSystemBlocks,
                                           String userContent) throws HttpCallException {

        String payload = buildPayload(model, maxTokens, cacheableSystemBlocks, userContent);
        URI uri = URI.create(baseUrl + "/v1/messages");
        HttpTransport.HttpResult result = retryHelper.execute("Anthropic createMessage",
                () -> transport.send("POST", uri, headers(), payload));
        return parse(result.body());
    }

    /** Minimal probe used by Test Connection / Health Check — one token, no caching. */
    public AnthropicResponse ping(String model) throws HttpCallException {

        return createMessage(model, 1, List.of(), "ping");
    }

    private String buildPayload(String model, int maxTokens, List<String> cacheableSystemBlocks,
                                String userContent) {

        JsonObject payload = new JsonObject();
        payload.addProperty("model", model);
        payload.addProperty("max_tokens", maxTokens);
        payload.addProperty("temperature", 0);

        if (!cacheableSystemBlocks.isEmpty()) {

            payload.add("system", systemBlocks(cacheableSystemBlocks));
        }

        JsonObject userMessage = new JsonObject();
        userMessage.addProperty("role", "user");
        userMessage.addProperty("content", userContent);
        JsonArray messages = new JsonArray();
        messages.add(userMessage);
        payload.add("messages", messages);
        return payload.toString();
    }

    private JsonArray systemBlocks(List<String> blocks) {

        JsonArray array = new JsonArray();
        for (String block : blocks) {

            if (block == null || block.isBlank()) {

                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("type", "text");
            entry.addProperty("text", block);
            JsonObject cacheControl = new JsonObject();
            cacheControl.addProperty("type", "ephemeral");
            entry.add("cache_control", cacheControl);
            array.add(entry);
        }
        return array;
    }

    private Map<String, String> headers() {

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-api-key", apiKey == null ? "" : apiKey);
        headers.put("anthropic-version", ANTHROPIC_VERSION);
        headers.put("anthropic-beta", PROMPT_CACHING_BETA);
        headers.put("content-type", "application/json");
        headers.put("accept", "application/json");
        return headers;
    }

    private AnthropicResponse parse(String body) throws HttpCallException {

        if (body == null || body.isBlank()) {

            throw new HttpCallException(0, "Anthropic returned an empty response body", false);
        }
        JsonObject root;
        try {

            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) {

                throw new HttpCallException(0, "Anthropic response was not a JSON object", false);
            }
            root = parsed.getAsJsonObject();
        }
        catch (JsonParseException badJson) {

            throw new HttpCallException(0, "Anthropic response was not valid JSON", false, badJson);
        }

        StringBuilder text = new StringBuilder();
        if (root.has("content") && root.get("content").isJsonArray()) {

            for (JsonElement element : root.getAsJsonArray("content")) {

                if (!element.isJsonObject()) {

                    continue;
                }
                JsonObject block = element.getAsJsonObject();
                if ("text".equals(optString(block, "type")) && block.has("text")) {

                    text.append(block.get("text").getAsString());
                }
            }
        }
        return new AnthropicResponse(text.toString(), optString(root, "model"),
                optString(root, "stop_reason"), usageOf(root));
    }

    private TokenUsage usageOf(JsonObject root) {

        if (!root.has("usage") || !root.get("usage").isJsonObject()) {

            return TokenUsage.ZERO;
        }
        JsonObject usage = root.getAsJsonObject("usage");
        return new TokenUsage(
                optLong(usage, "input_tokens"),
                optLong(usage, "output_tokens"),
                optLong(usage, "cache_creation_input_tokens"),
                optLong(usage, "cache_read_input_tokens"));
    }

    private static String optString(JsonObject object, String key) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return null;
        }
        return element.getAsString();
    }

    private static long optLong(JsonObject object, String key) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return 0L;
        }
        try {

            return element.getAsLong();
        }
        catch (NumberFormatException notANumber) {

            return 0L;
        }
    }

    private static String stripTrailingSlash(String url) {

        if (url == null || url.isBlank()) {

            return DEFAULT_BASE_URL;
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
