package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model;

/**
 * The result of one review attempt.
 *
 * Sealed so every consumer has to handle all five cases; the orchestrator, the catalog requests and
 * the webhook resource all pattern-match on this rather than inspecting a status string.
 */
public sealed interface ReviewOutcome
        permits ReviewOutcome.Reviewed,
                ReviewOutcome.SkippedIneligible,
                ReviewOutcome.SkippedDuplicate,
                ReviewOutcome.Superseded,
                ReviewOutcome.Failed {

    /** {@code repo#prId#commit} — every variant carries it as a record component. */
    String key();

    /** A review ran to completion. {@code posted} is 0 in DRY_RUN or when nothing survived. */
    record Reviewed(String key, int findingsFound, int findingsVerified, int posted, double costUsd)
            implements ReviewOutcome { }

    record SkippedIneligible(String key, SkipReason reason) implements ReviewOutcome { }

    record SkippedDuplicate(String key, String alreadyReviewedCommit) implements ReviewOutcome { }

    record Superseded(String key, String supersededByCommit) implements ReviewOutcome { }

    record Failed(String key, String reason) implements ReviewOutcome { }

    /** Stable label used for persistence and the metrics breakdown. */
    default String statusLabel() {

        return switch (this) {

            case Reviewed ignored -> "REVIEWED";
            case SkippedIneligible ignored -> "SKIPPED_INELIGIBLE";
            case SkippedDuplicate ignored -> "SKIPPED_DUPLICATE";
            case Superseded ignored -> "SUPERSEDED";
            case Failed ignored -> "FAILED";
        };
    }
}
