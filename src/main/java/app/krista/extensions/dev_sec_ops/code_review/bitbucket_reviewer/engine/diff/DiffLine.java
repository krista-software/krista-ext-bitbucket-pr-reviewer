package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

/**
 * One line inside a hunk.
 *
 * {@code newLine} is the 1-based line number on the NEW side of the diff, or {@code -1} for a removed
 * line (which has no new-side position). Only lines with {@code added == true} are eligible to carry
 * an inline comment — that is the whole anti-noise rule, expressed as data.
 */
public record DiffLine(int newLine, int oldLine, boolean added, boolean removed, String content) {

    public boolean isContext() {

        return !added && !removed;
    }
}
