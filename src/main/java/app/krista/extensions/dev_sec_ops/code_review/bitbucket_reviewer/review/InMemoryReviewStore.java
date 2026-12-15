package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe in-memory {@link ReviewStore}.
 *
 * Used by the integration tests and as the fallback when the platform KeyValueStore is unavailable
 * (losing records only costs a re-review, never a duplicate comment — the publisher reads the live
 * pull request as well).
 */
public final class InMemoryReviewStore implements ReviewStore {

    private final Map<String, ReviewRecord> records = new ConcurrentHashMap<>();

    @Override
    public void save(ReviewRecord record) {

        records.put(record.key(), record);
        purgeExpired(System.currentTimeMillis());
    }

    @Override
    public Optional<ReviewRecord> findByKey(String key) {

        return Optional.ofNullable(records.get(key));
    }

    @Override
    public List<ReviewRecord> findByPullRequest(String repoFullName, long prId) {

        List<ReviewRecord> matches = new ArrayList<>();
        for (ReviewRecord record : records.values()) {

            if (record.repoFullName().equals(repoFullName) && record.prId() == prId) {

                matches.add(record);
            }
        }
        return newestFirst(matches);
    }

    @Override
    public List<ReviewRecord> findSince(long sinceEpochMillis) {

        List<ReviewRecord> matches = new ArrayList<>();
        for (ReviewRecord record : records.values()) {

            if (record.startedAt() >= sinceEpochMillis) {

                matches.add(record);
            }
        }
        return newestFirst(matches);
    }

    @Override
    public void purgeExpired(long nowEpochMillis) {

        long cutoff = nowEpochMillis - Duration.ofDays(RETENTION_DAYS).toMillis();
        records.values().removeIf(record -> record.startedAt() < cutoff);
    }

    public int size() {

        return records.size();
    }
}
