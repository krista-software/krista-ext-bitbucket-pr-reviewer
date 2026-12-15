package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket;

/** An existing comment on a pull request, as read back for fingerprint and resolved-rate checks. */
public record PullRequestComment(long id,
                                 String rawContent,
                                 String authorAccountId,
                                 String inlinePath,
                                 Integer inlineTo,
                                 boolean resolved,
                                 boolean deleted) {

    public boolean isInline() {

        return inlinePath != null;
    }
}
