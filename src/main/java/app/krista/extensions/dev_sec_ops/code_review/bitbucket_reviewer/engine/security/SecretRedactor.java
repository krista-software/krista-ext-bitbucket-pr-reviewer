package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Last line of defence before any text leaves this extension.
 *
 * Two jobs. {@link #redact(String)} scrubs anything that looks like a credential out of a comment
 * body or a log line, so a secret the model quoted back at us is never republished onto the pull
 * request. {@link #looksLikeSecret(String)} lets the renderer decide to describe a finding by
 * location only.
 *
 * This runs on EVERY posted comment body and every logged diff excerpt — not only on findings the
 * model happened to label as secrets.
 */
public final class SecretRedactor {

    public static final String PLACEHOLDER = "[REDACTED]";

    /** Below this length a "secret" is more likely to be an ordinary word than a credential. */
    private static final int MIN_SECRET_LENGTH = 8;

    private static final List<Pattern> SECRET_PATTERNS = List.of(
            // Bitbucket / Atlassian API tokens and app passwords.
            Pattern.compile("ATATT[A-Za-z0-9_\\-=]{20,}"),
            Pattern.compile("ATCTT[A-Za-z0-9_\\-=]{20,}"),
            Pattern.compile("BBDC-[A-Za-z0-9_\\-=]{20,}"),
            // Anthropic keys.
            Pattern.compile("sk-ant-[A-Za-z0-9_\\-]{20,}"),
            // Generic provider keys.
            Pattern.compile("gh[pousr]_[A-Za-z0-9]{20,}"),
            Pattern.compile("AKIA[0-9A-Z]{16}"),
            Pattern.compile("AIza[0-9A-Za-z_\\-]{30,}"),
            Pattern.compile("xox[baprs]-[A-Za-z0-9\\-]{10,}"),
            // PEM private keys.
            Pattern.compile("-----BEGIN[A-Z ]*PRIVATE KEY-----[\\s\\S]*?-----END[A-Z ]*PRIVATE KEY-----"),
            // JWTs.
            Pattern.compile("eyJ[A-Za-z0-9_\\-]{10,}\\.[A-Za-z0-9_\\-]{10,}\\.[A-Za-z0-9_\\-]{10,}"),
            // key = "value" / password: 'value' / "the password Hunter2Abc" — the separator is
            // optional because a model describing a finding writes the second form, not the first.
            Pattern.compile("(?i)\\b(?:api[_\\-]?key|apikey|secret|password|passwd|token|client[_\\-]?secret|"
                    + "access[_\\-]?key|private[_\\-]?key|auth[_\\-]?token)\\b[\\s:=]{1,4}"
                    + "[\"']?([A-Za-z0-9/+_\\-=.!@#$%^&*]{8,})[\"']?"),
            // Credentials embedded in a URL.
            Pattern.compile("(?i)\\b[a-z][a-z0-9+.\\-]*://[^\\s/:@]+:([^\\s/@]{4,})@"));

    private SecretRedactor() {

        throw new AssertionError("utility class");
    }

    /**
     * Replaces every credential-looking run with {@link #PLACEHOLDER}.
     *
     * For the {@code key = value} and {@code user:pass@host} shapes only the captured secret is
     * replaced, so the surrounding code stays readable and the reviewer still sees WHERE the problem
     * is — which is exactly what the requirement asks for.
     */
    public static String redact(String text) {

        if (text == null || text.isEmpty()) {

            return text;
        }
        String result = text;
        for (Pattern pattern : SECRET_PATTERNS) {

            result = replaceAll(pattern, result);
        }
        return result;
    }

    /**
     * Redacts known secret VALUES literally, then applies the pattern rules.
     *
     * This is the stronger of the two mechanisms. Pattern matching can only catch a credential whose
     * shape it recognises in the text it is handed; by first harvesting the actual secret values out
     * of the reviewed source ({@link #findSecretValues(String)}) and striking those exact strings,
     * a secret cannot be republished however the model chose to phrase it — in prose, split across a
     * sentence, or quoted inside an explanation.
     */
    public static String redact(String text, java.util.Collection<String> knownSecretValues) {

        if (text == null || text.isEmpty()) {

            return text;
        }
        String result = text;
        for (String secret : knownSecretValues) {

            if (secret != null && secret.length() >= MIN_SECRET_LENGTH) {

                result = result.replace(secret, PLACEHOLDER);
            }
        }
        return redact(result);
    }

    /**
     * Harvests the credential values present in a piece of source, so they can be struck from any
     * outgoing text later. Only the captured value is returned, never the surrounding code.
     */
    public static java.util.Set<String> findSecretValues(String source) {

        java.util.Set<String> values = new java.util.LinkedHashSet<>();
        if (source == null || source.isEmpty()) {

            return values;
        }
        for (Pattern pattern : SECRET_PATTERNS) {

            java.util.regex.Matcher matcher = pattern.matcher(source);
            while (matcher.find()) {

                String value = matcher.groupCount() >= 1 && matcher.group(1) != null
                        ? matcher.group(1)
                        : matcher.group();
                if (value.length() >= MIN_SECRET_LENGTH) {

                    values.add(value);
                }
            }
        }
        return values;
    }

    public static boolean looksLikeSecret(String text) {

        if (text == null || text.isEmpty()) {

            return false;
        }
        for (Pattern pattern : SECRET_PATTERNS) {

            if (pattern.matcher(text).find()) {

                return true;
            }
        }
        return false;
    }

    private static String replaceAll(Pattern pattern, String input) {

        java.util.regex.Matcher matcher = pattern.matcher(input);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {

            String replacement = buildReplacement(matcher);
            matcher.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** Keeps the non-secret prefix (e.g. {@code apiKey = }) and masks only the captured group. */
    private static String buildReplacement(java.util.regex.Matcher matcher) {

        if (matcher.groupCount() < 1 || matcher.group(1) == null) {

            return PLACEHOLDER;
        }
        String whole = matcher.group();
        String secret = matcher.group(1);
        int secretOffset = whole.lastIndexOf(secret);
        if (secretOffset < 0) {

            return PLACEHOLDER;
        }
        return whole.substring(0, secretOffset) + PLACEHOLDER + whole.substring(secretOffset + secret.length());
    }
}
