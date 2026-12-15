package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/** All hunks for one file, plus the metadata the publisher needs to decide where a comment may go. */
public record FileDiff(String oldPath, String newPath, ChangeKind kind, List<Hunk> hunks) {

    public FileDiff {

        hunks = List.copyOf(hunks);
    }

    /** The path a comment should be anchored to — the new side, falling back to the old for deletions. */
    public String path() {

        return newPath != null ? newPath : oldPath;
    }

    public boolean reviewable() {

        return kind != ChangeKind.BINARY && kind != ChangeKind.DELETED && !hunks.isEmpty();
    }

    /**
     * Every new-side line number this diff actually added or modified.
     *
     * The publisher refuses to post an inline comment on any line outside this set; such findings are
     * demoted into the summary instead.
     */
    public Set<Integer> commentableLines() {

        Set<Integer> lines = new TreeSet<>();
        for (Hunk hunk : hunks) {

            for (DiffLine line : hunk.lines()) {

                if (line.added() && line.newLine() > 0) {

                    lines.add(line.newLine());
                }
            }
        }
        return lines;
    }

    public int addedLineCount() {

        return commentableLines().size();
    }

    public int changedLineCount() {

        int count = 0;
        for (Hunk hunk : hunks) {

            for (DiffLine line : hunk.lines()) {

                if (line.added() || line.removed()) {

                    count++;
                }
            }
        }
        return count;
    }
}
