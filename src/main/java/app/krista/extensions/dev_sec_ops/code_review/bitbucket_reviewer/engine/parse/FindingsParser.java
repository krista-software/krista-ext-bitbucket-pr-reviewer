package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.VerifyVerdict;

/**
 * Turns raw model text into typed records, or refuses.
 *
 * Raw model output never reaches a comment body: either it parses into {@link Finding} records that
 * the renderer formats itself, or the review fails. The only leniency allowed is stripping a
 * markdown code fence and locating the outermost JSON object, because models wrap JSON in prose
 * often enough that failing on it would be pure noise.
 */
public final class FindingsParser {

    private static final Set<String> KNOWN_CATEGORIES = Set.of(
            "correctness", "security", "concurrency", "resource-leak", "error-handling",
            "performance", "api-contract", "test-gap", "project-rule");

    private static final int MAX_TITLE_LENGTH = 80;

    public List<Finding> parseFindings(String rawModelText) throws MalformedModelOutputException {

        JsonObject root = asJsonObject(rawModelText);
        if (!root.has("findings")) {

            throw new MalformedModelOutputException("Model output has no \"findings\" key.");
        }
        JsonElement findingsElement = root.get("findings");
        if (!findingsElement.isJsonArray()) {

            throw new MalformedModelOutputException("\"findings\" is not an array.");
        }
        JsonArray array = findingsElement.getAsJsonArray();
        List<Finding> findings = new ArrayList<>(array.size());
        for (int i = 0; i < array.size(); i++) {

            JsonElement element = array.get(i);
            if (!element.isJsonObject()) {

                throw new MalformedModelOutputException("findings[" + i + "] is not an object.");
            }
            findings.add(toFinding(element.getAsJsonObject(), i));
        }
        return findings;
    }

    public VerifyVerdict parseVerdict(String rawModelText) throws MalformedModelOutputException {

        JsonObject root = asJsonObject(rawModelText);
        String verdict = optString(root, "verdict");
        if (verdict == null || verdict.isBlank()) {

            throw new MalformedModelOutputException("Verify output has no \"verdict\" key.");
        }
        String normalised = verdict.trim().toUpperCase(Locale.ROOT);
        boolean confirmed = "CONFIRMED".equals(normalised);
        if (!confirmed && !"REJECTED".equals(normalised)) {

            throw new MalformedModelOutputException("verdict must be CONFIRMED or REJECTED, was: " + verdict);
        }
        String reason = optString(root, "reason");
        double revised = clampConfidence(optDouble(root, "revised_confidence", 0.0d));
        return new VerifyVerdict(confirmed, reason == null ? "" : reason, confirmed ? revised : 0.0d);
    }

    private Finding toFinding(JsonObject object, int index) throws MalformedModelOutputException {

        String path = optString(object, "path");
        if (path == null || path.isBlank()) {

            throw new MalformedModelOutputException("findings[" + index + "].path is missing.");
        }
        String title = optString(object, "title");
        if (title == null || title.isBlank()) {

            throw new MalformedModelOutputException("findings[" + index + "].title is missing.");
        }
        Severity severity = Severity.parse(optString(object, "severity"), null);
        if (severity == null) {

            throw new MalformedModelOutputException("findings[" + index + "].severity is not a known severity.");
        }
        return new Finding(
                path.trim(),
                (int) optDouble(object, "line", 0.0d),
                severity,
                normaliseCategory(optString(object, "category")),
                truncateTitle(title.trim()),
                orEmpty(optString(object, "explanation")),
                orEmpty(optString(object, "failure_scenario")),
                orEmpty(optString(object, "suggested_fix")),
                clampConfidence(optDouble(object, "confidence", 0.0d)),
                null,
                false,
                null);
    }

    /** Finds the outermost JSON object, tolerating a {@code ```json} fence or surrounding prose. */
    private JsonObject asJsonObject(String rawModelText) throws MalformedModelOutputException {

        if (rawModelText == null || rawModelText.isBlank()) {

            throw new MalformedModelOutputException("Model returned an empty response.");
        }
        String candidate = stripCodeFence(rawModelText.trim());
        int start = candidate.indexOf('{');
        int end = candidate.lastIndexOf('}');
        if (start < 0 || end <= start) {

            throw new MalformedModelOutputException("Model response contains no JSON object.");
        }
        String json = candidate.substring(start, end + 1);
        try {

            JsonElement parsed = JsonParser.parseString(json);
            if (!parsed.isJsonObject()) {

                throw new MalformedModelOutputException("Model response is not a JSON object.");
            }
            return parsed.getAsJsonObject();
        }
        catch (JsonParseException badJson) {

            throw new MalformedModelOutputException("Model response is not valid JSON: " + badJson.getMessage(), badJson);
        }
    }

    private String stripCodeFence(String text) {

        if (!text.startsWith("```")) {

            return text;
        }
        int firstNewline = text.indexOf('\n');
        if (firstNewline < 0) {

            return text;
        }
        String body = text.substring(firstNewline + 1);
        int closing = body.lastIndexOf("```");
        return closing < 0 ? body : body.substring(0, closing);
    }

    private String normaliseCategory(String raw) {

        if (raw == null || raw.isBlank()) {

            return "correctness";
        }
        String value = raw.trim().toLowerCase(Locale.ROOT);
        return KNOWN_CATEGORIES.contains(value) ? value : "correctness";
    }

    private String truncateTitle(String title) {

        if (title.length() <= MAX_TITLE_LENGTH) {

            return title;
        }
        return title.substring(0, MAX_TITLE_LENGTH - 1) + "…";
    }

    private double clampConfidence(double value) {

        if (Double.isNaN(value) || value < 0.0d) {

            return 0.0d;
        }
        return Math.min(value, 1.0d);
    }

    private String orEmpty(String value) {

        return value == null ? "" : value;
    }

    private String optString(JsonObject object, String key) {

        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {

            return null;
        }
        return element.getAsString();
    }

    private double optDouble(JsonObject object, String key, double fallback) {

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
