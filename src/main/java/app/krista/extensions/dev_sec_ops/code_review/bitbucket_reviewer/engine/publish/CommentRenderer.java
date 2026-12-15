package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish;

import java.util.List;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security.SecretRedactor;

/**
 * Renders findings into comment markdown.
 *
 * Every string that reaches a comment body passes through {@link SecretRedactor}, so even if the
 * model echoed a credential back at us it cannot be republished onto the pull request.
 */
public final class CommentRenderer {

    public static final String HUMAN_REVIEW_NOTICE = "Automated review — a human reviewer is still required.";

    /** Secret values harvested from the reviewed source; struck from every body before it is sent. */
    private final java.util.Set<String> knownSecretValues;

    public CommentRenderer() {

        this(java.util.Set.of());
    }

    public CommentRenderer(java.util.Set<String> knownSecretValues) {

        this.knownSecretValues = java.util.Set.copyOf(knownSecretValues);
    }

    /** A copy of this renderer that also knows the secrets found in a specific review's source. */
    public CommentRenderer withKnownSecrets(java.util.Set<String> secrets) {

        return new CommentRenderer(secrets);
    }

    /** One inline comment: badge, title, why, failure scenario, suggested fix, hidden fingerprint. */
    public String renderInline(Finding finding) {

        StringBuilder out = new StringBuilder();
        out.append(CommentMarkers.marker(finding.fingerprint())).append('\n');
        out.append(heading(finding)).append("\n\n");
        appendSection(out, "Why this is a bug", finding.explanation());
        appendSection(out, "Failure scenario", finding.failureScenario());
        appendFix(out, finding.suggestedFix());
        out.append("\n_Confidence ").append(formatConfidence(finding.confidence()))
                .append(" · category `").append(safe(finding.category())).append("`_\n");
        out.append("\n_").append(HUMAN_REVIEW_NOTICE).append("_\n");
        return SecretRedactor.redact(out.toString(), knownSecretValues);
    }

    /** The single summary comment, rebuilt in full on every re-review and PUT over the old body. */
    public String renderSummary(SummaryContext context) {

        StringBuilder out = new StringBuilder();
        out.append(CommentMarkers.SUMMARY_MARKER).append('\n');
        out.append("## AI code review\n\n");
        out.append("Reviewed commit `").append(shortHash(context.commitHash())).append("` · model `")
                .append(safe(context.model())).append("`\n\n");

        appendFileCounts(out, context);
        appendFindingsTable(out, context);
        appendSummaryOnlyFindings(out, context);
        appendTruncationNotice(out, context);
        appendSkippedFiles(out, context);

        out.append("\n---\n");
        out.append('_').append(HUMAN_REVIEW_NOTICE).append("_\n");
        return SecretRedactor.redact(out.toString(), knownSecretValues);
    }

    private void appendFileCounts(StringBuilder out, SummaryContext context) {

        out.append("**Files reviewed:** ").append(context.filesReviewed());
        if (context.filesSkipped() > 0) {

            out.append(" · **skipped:** ").append(context.filesSkipped());
        }
        out.append("\n\n");
    }

    private void appendFindingsTable(StringBuilder out, SummaryContext context) {

        if (context.allFindings().isEmpty()) {

            out.append("**No issues found.** Nothing in this change tripped the review checklists, and\n");
            out.append("no candidate finding survived the verification pass.\n");
            return;
        }
        out.append("| Severity | Location | Finding |\n");
        out.append("|---|---|---|\n");
        for (Finding finding : context.allFindings()) {

            out.append("| ").append(finding.severity().badge()).append(' ').append(finding.severity())
                    .append(" | `").append(safe(finding.path()));
            if (finding.line() > 0) {

                out.append(':').append(finding.line());
            }
            out.append("` | ").append(escapePipes(safe(finding.title()))).append(" |\n");
        }
        out.append('\n');
    }

    /** Findings that could not be anchored to a changed line are reported here instead. */
    private void appendSummaryOnlyFindings(StringBuilder out, SummaryContext context) {

        if (context.summaryOnlyFindings().isEmpty()) {

            return;
        }
        out.append("### Findings not on a changed line\n\n");
        out.append("These could not be posted inline because they do not sit on a line this change\n");
        out.append("added or modified.\n\n");
        for (Finding finding : context.summaryOnlyFindings()) {

            out.append("- ").append(finding.severity().badge()).append(" **").append(safe(finding.title()))
                    .append("** — `").append(safe(finding.path()));
            if (finding.line() > 0) {

                out.append(':').append(finding.line());
            }
            out.append("`\n");
            if (!finding.explanation().isBlank()) {

                out.append("  ").append(oneLine(finding.explanation())).append('\n');
            }
        }
        out.append('\n');
    }

    private void appendTruncationNotice(StringBuilder out, SummaryContext context) {

        if (!context.truncated()) {

            return;
        }
        out.append("> **This review is partial.** The change is larger than the configured Max Diff\n");
        out.append("> Lines budget (").append(context.totalChangedLines())
                .append(" changed lines), so only the highest-risk files were reviewed.\n\n");
    }

    private void appendSkippedFiles(StringBuilder out, SummaryContext context) {

        if (context.skippedFiles().isEmpty()) {

            return;
        }
        out.append("<details><summary>Skipped files (").append(context.skippedFiles().size())
                .append(")</summary>\n\n");
        for (String skipped : context.skippedFiles()) {

            out.append("- `").append(safe(skipped)).append("`\n");
        }
        out.append("\n</details>\n");
    }

    private String heading(Finding finding) {

        return finding.severity().badge() + " **" + finding.severity() + "** — " + safe(finding.title());
    }

    private void appendSection(StringBuilder out, String title, String body) {

        if (body == null || body.isBlank()) {

            return;
        }
        out.append("**").append(title).append(":** ").append(safe(body.strip())).append("\n\n");
    }

    private void appendFix(StringBuilder out, String suggestedFix) {

        if (suggestedFix == null || suggestedFix.isBlank()) {

            return;
        }
        String fix = safe(suggestedFix.strip());
        out.append("**Suggested fix:**\n");
        if (fix.contains("```") || fix.lines().count() == 1) {

            out.append(fix).append('\n');
            return;
        }
        out.append("```\n").append(fix).append("\n```\n");
    }

    private String formatConfidence(double confidence) {

        return String.format(java.util.Locale.ROOT, "%.2f", confidence);
    }

    private String shortHash(String hash) {

        if (hash == null || hash.isBlank()) {

            return "unknown";
        }
        return hash.length() <= 12 ? hash : hash.substring(0, 12);
    }

    private String oneLine(String text) {

        return safe(text).replace('\n', ' ').trim();
    }

    private String escapePipes(String text) {

        return text.replace("|", "\\|");
    }

    private String safe(String text) {

        return text == null ? "" : text;
    }

    /** Everything the summary needs, assembled by the publisher before any call is made. */
    public record SummaryContext(String commitHash,
                                 String model,
                                 int filesReviewed,
                                 int filesSkipped,
                                 List<Finding> allFindings,
                                 List<Finding> summaryOnlyFindings,
                                 List<String> skippedFiles,
                                 boolean truncated,
                                 int totalChangedLines) {

        public SummaryContext {

            allFindings = List.copyOf(allFindings);
            summaryOnlyFindings = List.copyOf(summaryOnlyFindings);
            skippedFiles = List.copyOf(skippedFiles);
        }
    }
}
