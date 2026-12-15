package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.DiffLine;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.FileDiff;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff.Hunk;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.PathGlobMatcher;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageProfile;

/**
 * Decides what gets reviewed and with how much context.
 *
 * Over the Max Diff Lines ceiling the planner keeps the highest-risk files rather than silently
 * truncating the tail; the summary then says so explicitly, because a review that quietly skipped
 * half the change is worse than one that admits it.
 */
public final class ReviewPlanner {

    /** Full file is sent when it is under this many lines; otherwise hunks plus a context window. */
    public static final int FULL_FILE_LINE_LIMIT = 800;
    public static final int CONTEXT_LINES_AROUND_HUNK = 60;

    private final LanguageDetector languageDetector;

    public ReviewPlanner(LanguageDetector languageDetector) {

        this.languageDetector = languageDetector;
    }

    public Plan plan(List<FileDiff> fileDiffs, PathGlobMatcher excludedPaths, int maxDiffLines) {

        List<FileDiff> candidates = new ArrayList<>();
        List<String> excluded = new ArrayList<>();

        for (FileDiff fileDiff : fileDiffs) {

            if (!fileDiff.reviewable()) {

                excluded.add(fileDiff.path() + " (" + fileDiff.kind() + ")");
                continue;
            }
            if (excludedPaths.isExcluded(fileDiff.path())) {

                excluded.add(fileDiff.path() + " (excluded by path glob)");
                continue;
            }
            candidates.add(fileDiff);
        }

        int totalChangedLines = candidates.stream().mapToInt(FileDiff::changedLineCount).sum();
        if (totalChangedLines <= maxDiffLines) {

            return new Plan(candidates, excluded, false, totalChangedLines);
        }
        return truncateToHighestRisk(candidates, excluded, maxDiffLines, totalChangedLines);
    }

    /**
     * Risk order: source files before config/docs, then larger changes first. The cheapest useful
     * heuristic — it keeps the files where a defect actually hurts.
     */
    private Plan truncateToHighestRisk(List<FileDiff> candidates, List<String> excluded, int maxDiffLines,
                                       int totalChangedLines) {

        List<FileDiff> ordered = new ArrayList<>(candidates);
        ordered.sort(Comparator
                .comparingInt((FileDiff f) -> riskRank(f.path()))
                .thenComparing(Comparator.comparingInt(FileDiff::changedLineCount).reversed()));

        List<FileDiff> kept = new ArrayList<>();
        List<String> dropped = new ArrayList<>(excluded);
        int budget = 0;
        for (FileDiff fileDiff : ordered) {

            int cost = fileDiff.changedLineCount();
            if (!kept.isEmpty() && budget + cost > maxDiffLines) {

                dropped.add(fileDiff.path() + " (over the Max Diff Lines budget)");
                continue;
            }
            kept.add(fileDiff);
            budget += cost;
        }
        return new Plan(kept, dropped, true, totalChangedLines);
    }

    private int riskRank(String path) {

        LanguageProfile profile = languageDetector.detect(path);
        return switch (profile.id()) {

            case "java", "typescript-angular", "javascript-node", "python" -> 0;
            case "sql", "dockerfile" -> 1;
            case "gradle", "yaml-config" -> 2;
            default -> 3;
        };
    }

    /** Builds the chunk for one file, choosing full-file vs windowed context. */
    public ReviewChunk toChunk(FileDiff fileDiff, String fileContentAtSourceCommit) {

        LanguageProfile profile = languageDetector.detect(fileDiff.path());
        if (fileContentAtSourceCommit == null || fileContentAtSourceCommit.isBlank()) {

            return new ReviewChunk(fileDiff, profile, "", false);
        }
        String[] lines = fileContentAtSourceCommit.split("\n", -1);
        if (lines.length <= FULL_FILE_LINE_LIMIT) {

            return new ReviewChunk(fileDiff, profile, numbered(lines, 1, lines.length), true);
        }
        return new ReviewChunk(fileDiff, profile, windowed(fileDiff, lines), false);
    }

    private String windowed(FileDiff fileDiff, String[] lines) {

        StringBuilder out = new StringBuilder();
        int previousEnd = 0;
        for (Hunk hunk : fileDiff.hunks()) {

            int first = firstNewLine(hunk, hunk.newStart());
            int from = Math.max(1, first - CONTEXT_LINES_AROUND_HUNK);
            int to = Math.min(lines.length, first + hunk.newCount() + CONTEXT_LINES_AROUND_HUNK);
            if (from <= previousEnd) {

                from = previousEnd + 1;
            }
            if (from > to) {

                continue;
            }
            if (previousEnd > 0 && from > previousEnd + 1) {

                out.append("...\n");
            }
            out.append(numbered(lines, from, to));
            previousEnd = to;
        }
        return out.toString();
    }

    private int firstNewLine(Hunk hunk, int fallback) {

        for (DiffLine line : hunk.lines()) {

            if (line.newLine() > 0) {

                return line.newLine();
            }
        }
        return fallback;
    }

    /** Numbered so the model's `line` values line up with the new side without guesswork. */
    private String numbered(String[] lines, int fromInclusive, int toInclusive) {

        StringBuilder out = new StringBuilder();
        for (int i = fromInclusive; i <= toInclusive && i <= lines.length; i++) {

            out.append(i).append(": ").append(lines[i - 1]).append('\n');
        }
        return out.toString();
    }

    /** What the planner decided, including what it had to leave out and why. */
    public record Plan(List<FileDiff> filesToReview, List<String> skippedFiles, boolean truncated,
                       int totalChangedLines) {

        public Plan {

            filesToReview = List.copyOf(filesToReview);
            skippedFiles = List.copyOf(skippedFiles);
        }

        public boolean isEmpty() {

            return filesToReview.isEmpty();
        }
    }
}
