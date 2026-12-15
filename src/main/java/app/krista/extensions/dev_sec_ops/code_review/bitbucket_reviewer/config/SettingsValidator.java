package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.PathGlobMatcher;

/** VALIDATE_ATTRIBUTES: required fields, numeric ranges, and glob syntax, reported all at once. */
public final class SettingsValidator {

    private SettingsValidator() {

        throw new AssertionError("utility class");
    }

    /**
     * @throws IllegalArgumentException listing every problem found, so the admin fixes them in one
     *         pass instead of discovering them one save at a time.
     */
    public static void validate(Map<String, Object> attributes) {

        List<String> problems = new ArrayList<>();
        Map<String, Object> safe = attributes == null ? Map.of() : attributes;

        requireText(safe, AttributeKeys.WORKSPACE, problems);
        requireText(safe, AttributeKeys.WEBHOOK_SECRET, problems);
        requireText(safe, AttributeKeys.ANTHROPIC_API_KEY, problems);
        requireText(safe, AttributeKeys.MODEL, problems);

        requireRange(safe, AttributeKeys.MINIMUM_CONFIDENCE, 0.0d, 1.0d,
                AttributeKeys.DEFAULT_MINIMUM_CONFIDENCE, problems);
        requireRange(safe, AttributeKeys.MAX_FINDINGS, 1.0d, 100.0d,
                AttributeKeys.DEFAULT_MAX_FINDINGS, problems);
        requireRange(safe, AttributeKeys.MAX_DIFF_LINES, 1.0d, 1_000_000.0d,
                AttributeKeys.DEFAULT_MAX_DIFF_LINES, problems);
        requireRange(safe, AttributeKeys.MONTHLY_BUDGET_USD, 0.0d, 1_000_000.0d, 0.0d, problems);

        validateMode(safe, problems);
        validateGlobs(safe, problems);

        if (!problems.isEmpty()) {

            throw new IllegalArgumentException(String.join("; ", problems));
        }
    }

    private static void validateMode(Map<String, Object> attributes, List<String> problems) {

        Object raw = attributes.get(AttributeKeys.REVIEW_MODE);
        if (raw == null || String.valueOf(raw).isBlank()) {

            return;
        }
        String value = String.valueOf(raw).trim();
        boolean known = false;
        for (ReviewMode mode : ReviewMode.values()) {

            if (mode.name().equalsIgnoreCase(value)) {

                known = true;
            }
        }
        if (!known) {

            problems.add(AttributeKeys.REVIEW_MODE + " must be DRY_RUN, COMMENT or COMMENT_AND_INSIGHTS");
        }
    }

    private static void validateGlobs(Map<String, Object> attributes, List<String> problems) {

        Object raw = attributes.get(AttributeKeys.EXCLUDED_PATH_GLOBS);
        String value = raw == null ? AttributeKeys.DEFAULT_EXCLUDED_GLOBS : String.valueOf(raw);
        try {

            PathGlobMatcher.compile(value);
        }
        catch (IllegalArgumentException badGlob) {

            problems.add(AttributeKeys.EXCLUDED_PATH_GLOBS + ": " + badGlob.getMessage());
        }
    }

    private static void requireText(Map<String, Object> attributes, String key, List<String> problems) {

        Object value = attributes.get(key);
        if (value == null || String.valueOf(value).isBlank()) {

            problems.add(key + " is required");
        }
    }

    private static void requireRange(Map<String, Object> attributes, String key, double min, double max,
                                     double fallback, List<String> problems) {

        Object raw = attributes.get(key);
        if (raw == null || String.valueOf(raw).isBlank()) {

            return;
        }
        double value;
        if (raw instanceof Number number) {

            value = number.doubleValue();
        }
        else {

            try {

                value = Double.parseDouble(String.valueOf(raw).trim());
            }
            catch (NumberFormatException notANumber) {

                problems.add(key + " must be a number (default " + fallback + ")");
                return;
            }
        }
        if (value < min || value > max) {

            problems.add(key + " must be between " + min + " and " + max + " (was " + value + ")");
        }
    }
}
