package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Persistence for review records, keyed {@code repo#prId#commit}, retained 90 days.
 *
 * An interface rather than a concrete class so the integration tests can exercise the whole pipeline
 * against an in-memory implementation while production uses the platform KeyValueStore. Note the
 * dedup contract: the store is an OPTIMISATION. The live pull request is always consulted too, so a
 * wiped store costs an extra review, never a duplicate comment.
 */
public interface ReviewStore {

    long RETENTION_DAYS = 90L;

    void save(ReviewRecord record);

    Optional<ReviewRecord> findByKey(String key);

    /** Every retained record for one pull request, newest first. */
    List<ReviewRecord> findByPullRequest(String repoFullName, long prId);

    /** Every retained record started at or after {@code sinceEpochMillis}, newest first. */
    List<ReviewRecord> findSince(long sinceEpochMillis);

    /** Drops records older than the retention window. Safe to call on every write. */
    void purgeExpired(long nowEpochMillis);

    /** True when this exact commit already has a completed review. */
    default boolean isAlreadyReviewed(String key) {

        return findByKey(key).filter(record -> "REVIEWED".equals(record.status())).isPresent();
    }

    default List<ReviewRecord> newestFirst(List<ReviewRecord> records) {

        List<ReviewRecord> sorted = new ArrayList<>(records);
        sorted.sort(Comparator.comparingLong(ReviewRecord::startedAt).reversed());
        return sorted;
    }
}
