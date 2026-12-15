package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

import java.util.List;

/** A single {@code @@ -a,b +c,d @@} block with its lines resolved to absolute line numbers. */
public record Hunk(int oldStart, int oldCount, int newStart, int newCount, String heading, List<DiffLine> lines) {

    public Hunk {

        lines = List.copyOf(lines);
    }

    /** Rendered back to unified-diff text so it can be handed to the model verbatim. */
    public String toUnifiedText() {

        StringBuilder out = new StringBuilder();
        out.append("@@ -").append(oldStart).append(',').append(oldCount)
                .append(" +").append(newStart).append(',').append(newCount).append(" @@");
        if (heading != null && !heading.isBlank()) {

            out.append(' ').append(heading);
        }
        out.append('\n');
        for (DiffLine line : lines) {

            char marker = line.added() ? '+' : (line.removed() ? '-' : ' ');
            out.append(marker).append(line.content()).append('\n');
        }
        return out.toString();
    }
}
