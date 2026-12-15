package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model;

import java.util.Locale;

/** Finding severity, ordered most severe first so {@code ordinal()} doubles as the ranking key. */
public enum Severity {

    CRITICAL("🔴"),
    HIGH("🟠"),
    MEDIUM("🟡"),
    LOW("⚪");

    private final String badge;

    Severity(String badge) {

        this.badge = badge;
    }

    public String badge() {

        return badge;
    }

    /** True when this severity is at least as severe as the configured posting floor. */
    public boolean atLeast(Severity floor) {

        return this.ordinal() <= floor.ordinal();
    }

    public static Severity parse(String raw, Severity fallback) {

        if (raw == null || raw.isBlank()) {

            return fallback;
        }
        try {

            return Severity.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException notAKnownSeverity) {

            return fallback;
        }
    }
}
