package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.rank;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;

/**
 * Dedup, threshold, rank, cap — the last filter before anything is written anywhere.
 *
 * Ordering is severity first, then confidence descending, then path/line so the output is stable
 * across runs (an unstable order would churn the summary comment on every re-review).
 */
public final class FindingRanker {

    private final Severity minimumSeverity;
    private final double minimumConfidence;
    private final int maxFindings;

    public FindingRanker(Severity minimumSeverity, double minimumConfidence, int maxFindings) {

        this.minimumSeverity = minimumSeverity;
        this.minimumConfidence = minimumConfidence;
        this.maxFindings = Math.max(0, maxFindings);
    }

    public List<Finding> rank(List<Finding> findings) {

        List<Finding> eligible = new ArrayList<>();
        for (Finding finding : dedup(findings)) {

            if (meetsThresholds(finding)) {

                eligible.add(finding);
            }
        }
        eligible.sort(ordering());
        if (eligible.size() > maxFindings) {

            return List.copyOf(eligible.subList(0, maxFindings));
        }
        return List.copyOf(eligible);
    }

    public boolean meetsThresholds(Finding finding) {

        return finding.severity().atLeast(minimumSeverity) && finding.confidence() >= minimumConfidence;
    }

    /**
     * Collapses duplicates by fingerprint where one exists, otherwise by path + line + normalised
     * title. The highest-confidence copy of each duplicate survives.
     */
    public List<Finding> dedup(List<Finding> findings) {

        Map<String, Finding> best = new LinkedHashMap<>();
        for (Finding finding : findings) {

            if (finding == null) {

                continue;
            }
            String key = dedupKey(finding);
            Finding existing = best.get(key);
            if (existing == null || finding.confidence() > existing.confidence()) {

                best.put(key, finding);
            }
        }
        return new ArrayList<>(best.values());
    }

    private String dedupKey(Finding finding) {

        if (finding.fingerprint() != null && !finding.fingerprint().isBlank()) {

            return "fp:" + finding.fingerprint();
        }
        String title = finding.title() == null ? "" : finding.title().trim().toLowerCase(Locale.ROOT);
        return "pl:" + finding.path() + '#' + finding.line() + '#' + title;
    }

    private Comparator<Finding> ordering() {

        return Comparator.comparingInt((Finding f) -> f.severity().ordinal())
                .thenComparing(Comparator.comparingDouble(Finding::confidence).reversed())
                .thenComparing(f -> f.path() == null ? "" : f.path())
                .thenComparingInt(Finding::line);
    }
}
