package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

/**
 * What happened to a file in the diff.
 *
 * {@code BINARY} and {@code DELETED} files carry no reviewable new-side content, which is why the
 * planner drops them before any model call is made.
 */
public enum ChangeKind {

    ADDED,
    MODIFIED,
    DELETED,
    RENAMED,
    MODE_CHANGED,
    BINARY
}
