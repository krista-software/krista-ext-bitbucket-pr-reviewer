package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model;

/** Why a delivery was not reviewed. Logged at INFO and recorded for the skipped-by-reason metric. */
public enum SkipReason {

    UNSUPPORTED_EVENT("event is not pullrequest:created or pullrequest:updated"),
    TITLE_ONLY_UPDATE("pullrequest:updated with an unchanged source commit"),
    DRAFT("pull request is a draft"),
    BOT_AUTHOR("pull request author is the reviewer bot itself"),
    SKIP_MARKER("title contains [skip-review]"),
    REPO_FILTER("repository is not allowlisted, or is denylisted"),
    NOTHING_TO_REVIEW("every changed file was excluded by the path globs"),
    BUDGET("monthly token budget exceeded"),
    PR_NOT_OPEN("pull request is not in the OPEN state");

    private final String description;

    SkipReason(String description) {

        this.description = description;
    }

    public String description() {

        return description;
    }
}
