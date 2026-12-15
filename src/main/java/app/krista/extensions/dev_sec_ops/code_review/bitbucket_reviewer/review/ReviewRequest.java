package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

/**
 * One unit of review work, whether it arrived by webhook or by the manual catalog request.
 *
 * {@code force} comes only from the "Review Pull Request" request and is the single way to bypass
 * the dedup check.
 */
public record ReviewRequest(String eventKey,
                            String workspace,
                            String repoSlug,
                            String repoFullName,
                            long prId,
                            String sourceCommitHash,
                            boolean force) {

    public static final String EVENT_CREATED = "pullrequest:created";
    public static final String EVENT_UPDATED = "pullrequest:updated";
    public static final String EVENT_MANUAL = "manual";

    /** {@code repo#prId#commit} — the dedup key and the persistence key. */
    public String key() {

        return repoFullName + "#" + prId + "#" + (sourceCommitHash == null ? "unknown" : sourceCommitHash);
    }

    /** Identifies the pull request regardless of commit, used to serialise work per PR. */
    public String pullRequestKey() {

        return repoFullName + "#" + prId;
    }

    public boolean isSupportedEvent() {

        return EVENT_CREATED.equals(eventKey) || EVENT_UPDATED.equals(eventKey) || EVENT_MANUAL.equals(eventKey);
    }

    public ReviewRequest withCommit(String commitHash) {

        return new ReviewRequest(eventKey, workspace, repoSlug, repoFullName, prId, commitHash, force);
    }
}
