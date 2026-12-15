package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket;

/**
 * The pull-request facts the pipeline needs.
 *
 * Every string on here originated in the pull request and is therefore UNTRUSTED. It is passed to
 * the model inside explicit untrusted-data delimiters and is never interpreted as an instruction.
 */
public record PullRequestInfo(long id,
                              String title,
                              String description,
                              String state,
                              boolean draft,
                              String authorAccountId,
                              String authorNickname,
                              String sourceCommitHash,
                              String sourceBranch,
                              String destinationBranch,
                              String htmlUrl) {

    public boolean isOpen() {

        return "OPEN".equalsIgnoreCase(state);
    }
}
