package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse;

import java.util.Optional;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRequest;

/** Turns a verified Bitbucket webhook body into a {@link ReviewRequest}. */
public final class WebhookEventParser {

    public Optional<ReviewRequest> parse(String eventKey, String rawBody) {

        JsonObject root = asObject(rawBody);
        if (root == null) {

            return Optional.empty();
        }
        JsonObject repository = child(root, "repository");
        JsonObject pullRequest = child(root, "pullrequest");
        if (repository == null || pullRequest == null) {

            return Optional.empty();
        }
        String fullName = string(repository, "full_name");
        if (fullName == null || fullName.isBlank()) {

            return Optional.empty();
        }
        long prId = (long) number(pullRequest, "id", 0);
        if (prId <= 0) {

            return Optional.empty();
        }
        return Optional.of(new ReviewRequest(
                eventKey,
                workspaceOf(fullName),
                repoSlugOf(fullName),
                fullName,
                prId,
                sourceCommitHash(pullRequest),
                false));
    }

    private String sourceCommitHash(JsonObject pullRequest) {

        JsonObject source = child(pullRequest, "source");
        if (source == null) {

            return null;
        }
        JsonObject commit = child(source, "commit");
        return commit == null ? null : string(commit, "hash");
    }

    private String workspaceOf(String fullName) {

        int slash = fullName.indexOf('/');
        return slash < 0 ? fullName : fullName.substring(0, slash);
    }

    private String repoSlugOf(String fullName) {

        int slash = fullName.indexOf('/');
        return slash < 0 ? fullName : fullName.substring(slash + 1);
    }

    private JsonObject asObject(String rawBody) {

        if (rawBody == null || rawBody.isBlank()) {

            return null;
        }
        try {

            JsonElement parsed = JsonParser.parseString(rawBody);
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        }
        catch (JsonParseException badJson) {

            return null;
        }
    }

    private JsonObject child(JsonObject parent, String key) {

        if (parent == null || !parent.has(key) || !parent.get(key).isJsonObject()) {

            return null;
        }
        return parent.getAsJsonObject(key);
    }

    private String string(JsonObject object, String key) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return null;
        }
        return element.getAsString();
    }

    private double number(JsonObject object, String key, double fallback) {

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
}
