package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.List;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.FileDiff;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.Hunk;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageProfile;

/** One unit of work for pass 1: a file's hunks plus whatever surrounding context fits the budget. */
public record ReviewChunk(FileDiff fileDiff, LanguageProfile profile, String contextSnippet, boolean fullFile) {

    /** Renders the chunk as the model sees it, with line numbers that match the new side exactly. */
    public String renderForPrompt() {

        StringBuilder out = new StringBuilder();
        out.append("### File: ").append(fileDiff.path()).append('\n');
        out.append("change: ").append(fileDiff.kind()).append('\n');
        out.append("language profile: ").append(profile.displayName()).append('\n');
        out.append('\n');
        out.append("#### Diff hunks (new-side line numbers are authoritative)\n");
        out.append("```diff\n");
        for (Hunk hunk : fileDiff.hunks()) {

            out.append(hunk.toUnifiedText());
        }
        out.append("```\n");

        if (contextSnippet != null && !contextSnippet.isBlank()) {

            out.append('\n');
            out.append(fullFile ? "#### Full file at the source commit\n" : "#### Surrounding file context\n");
            out.append("```\n").append(contextSnippet).append("\n```\n");
        }

        List<Integer> commentable = List.copyOf(fileDiff.commentableLines());
        out.append("\nLines added or modified by this change (only these may carry an inline finding): ");
        out.append(commentable.isEmpty() ? "none" : commentable.toString());
        out.append('\n');
        return out.toString();
    }
}
