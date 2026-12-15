package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config;

import java.util.Locale;

/** How far a completed review is allowed to go. Defaults to the safest option. */
public enum ReviewMode {

    /** Review and store the record, but post absolutely nothing to Bitbucket. */
    DRY_RUN,

    /** Post inline comments and the single summary comment. */
    COMMENT,

    /** COMMENT, plus a Code Insights report and annotations on the commit. */
    COMMENT_AND_INSIGHTS;

    public boolean postsComments() {

        return this != DRY_RUN;
    }

    public boolean publishesInsights() {

        return this == COMMENT_AND_INSIGHTS;
    }

    public static ReviewMode parse(String raw) {

        if (raw == null || raw.isBlank()) {

            return DRY_RUN;
        }
        try {

            return ReviewMode.valueOf(raw.trim().toUpperCase(Locale.ROOT));
        }
        catch (IllegalArgumentException notAKnownMode) {

            return DRY_RUN;
        }
    }
}
