package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;

/**
 * The hidden HTML markers that make re-review idempotent.
 *
 * Every inline comment carries {@code <!-- ai-review:fp=... -->} and the single summary carries
 * {@code <!-- ai-review:summary -->}. Both are read back off the live pull request before anything is
 * posted, so a lost or stale store can never produce a duplicate comment.
 */
public final class CommentMarkers {

    public static final String SUMMARY_MARKER = "<!-- ai-review:summary -->";

    private static final Pattern FINGERPRINT_PATTERN = Pattern.compile("<!--\\s*ai-review:fp=([0-9a-f]{16})\\s*-->");
    private static final Pattern NORMALISE_WHITESPACE = Pattern.compile("\\s+");

    private CommentMarkers() {

        throw new AssertionError("utility class");
    }

    /**
     * {@code hash(path + normalized title + code snippet)}, truncated to 16 hex chars.
     *
     * The title is lower-cased and whitespace-collapsed so a cosmetic rewording between two model runs
     * does not resurrect a comment that is already on the pull request.
     */
    public static String fingerprint(String path, String title, String codeSnippet) {

        String normalisedTitle = normalise(title);
        String normalisedSnippet = normalise(codeSnippet);
        String material = (path == null ? "" : path) + "\u0000" + normalisedTitle + "\u0000" + normalisedSnippet;
        return sha256Hex(material).substring(0, 16);
    }

    public static String fingerprintOf(Finding finding, String codeSnippet) {

        return fingerprint(finding.path(), finding.title(), codeSnippet);
    }

    public static String marker(String fingerprint) {

        return "<!-- ai-review:fp=" + fingerprint + " -->";
    }

    /** Every {@code ai-review:fp} already present in the given comment bodies. */
    public static Set<String> extractFingerprints(Iterable<String> commentBodies) {

        Set<String> found = new HashSet<>();
        for (String body : commentBodies) {

            if (body == null) {

                continue;
            }
            Matcher matcher = FINGERPRINT_PATTERN.matcher(body);
            while (matcher.find()) {

                found.add(matcher.group(1));
            }
        }
        return found;
    }

    public static boolean isSummaryComment(String body) {

        return body != null && body.contains(SUMMARY_MARKER);
    }

    private static String normalise(String value) {

        if (value == null) {

            return "";
        }
        return NORMALISE_WHITESPACE.matcher(value.trim().toLowerCase(Locale.ROOT)).replaceAll(" ");
    }

    private static String sha256Hex(String material) {

        try {

            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(material.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte b : hash) {

                hex.append(Character.forDigit((b >> 4) & 0xF, 16));
                hex.append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        }
        catch (NoSuchAlgorithmException impossibleOnAnySupportedJvm) {

            throw new IllegalStateException("SHA-256 is required but unavailable", impossibleOnAnySupportedJvm);
        }
    }
}
