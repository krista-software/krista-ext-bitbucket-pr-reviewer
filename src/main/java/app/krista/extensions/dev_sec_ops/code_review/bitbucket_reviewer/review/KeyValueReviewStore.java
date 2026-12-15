package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import javax.inject.Inject;

import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import org.jvnet.hk2.annotations.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.util.KeyValueStore;

/**
 * {@link ReviewStore} on the platform {@link KeyValueStore}.
 *
 * Records are stored as JSON strings under a {@code review:} prefix, because the KeyValueStore's
 * supported value types vary by deployment and a string is always safe. Read failures degrade to
 * "not found" rather than throwing: a corrupt record must cost a re-review, never a crashed
 * pipeline — and the publisher still reads the live pull request, so no duplicate comment results.
 */
@Service
public final class KeyValueReviewStore implements ReviewStore {

    private static final Logger LOG = LoggerFactory.getLogger(KeyValueReviewStore.class);
    private static final String PREFIX = "review:";
    private static final Gson GSON = new Gson();

    private final KeyValueStore keyValueStore;

    @Inject
    public KeyValueReviewStore(KeyValueStore keyValueStore) {

        this.keyValueStore = keyValueStore;
    }

    @Override
    public void save(ReviewRecord record) {

        try {

            keyValueStore.put(PREFIX + record.key(), GSON.toJson(record));
        }
        catch (RuntimeException writeFailure) {

            LOG.error("Could not persist review record {}; the review itself was unaffected.",
                    record.key(), writeFailure);
        }
        purgeExpired(System.currentTimeMillis());
    }

    @Override
    public Optional<ReviewRecord> findByKey(String key) {

        return read(PREFIX + key);
    }

    @Override
    public List<ReviewRecord> findByPullRequest(String repoFullName, long prId) {

        List<ReviewRecord> matches = new ArrayList<>();
        for (ReviewRecord record : readAll()) {

            if (record.repoFullName().equals(repoFullName) && record.prId() == prId) {

                matches.add(record);
            }
        }
        return newestFirst(matches);
    }

    @Override
    public List<ReviewRecord> findSince(long sinceEpochMillis) {

        List<ReviewRecord> matches = new ArrayList<>();
        for (ReviewRecord record : readAll()) {

            if (record.startedAt() >= sinceEpochMillis) {

                matches.add(record);
            }
        }
        return newestFirst(matches);
    }

    @Override
    public void purgeExpired(long nowEpochMillis) {

        long cutoff = nowEpochMillis - Duration.ofDays(RETENTION_DAYS).toMillis();
        for (String key : reviewKeys()) {

            Optional<ReviewRecord> record = read(key);
            if (record.isPresent() && record.get().startedAt() < cutoff) {

                remove(key);
            }
        }
    }

    private List<ReviewRecord> readAll() {

        List<ReviewRecord> records = new ArrayList<>();
        for (String key : reviewKeys()) {

            read(key).ifPresent(records::add);
        }
        return records;
    }

    private Set<String> reviewKeys() {

        Set<String> keys = new LinkedHashSet<>();
        try {

            for (Object key : keyValueStore.getKeys()) {

                String asText = String.valueOf(key);
                if (asText.startsWith(PREFIX)) {

                    keys.add(asText);
                }
            }
        }
        catch (RuntimeException scanFailure) {

            LOG.error("Could not enumerate review records from the key-value store", scanFailure);
        }
        return keys;
    }

    private Optional<ReviewRecord> read(String storeKey) {

        try {

            Object raw = keyValueStore.get(storeKey);
            if (raw == null) {

                return Optional.empty();
            }
            return Optional.ofNullable(GSON.fromJson(String.valueOf(raw), ReviewRecord.class));
        }
        catch (JsonSyntaxException corrupt) {

            LOG.error("Review record at {} is corrupt and will be ignored; the pull request will simply be "
                    + "re-reviewed.", storeKey, corrupt);
            return Optional.empty();
        }
        catch (RuntimeException readFailure) {

            LOG.error("Could not read review record at {}", storeKey, readFailure);
            return Optional.empty();
        }
    }

    private void remove(String storeKey) {

        try {

            keyValueStore.remove(storeKey);
        }
        catch (RuntimeException removeFailure) {

            LOG.warn("Could not purge expired review record {}", storeKey, removeFailure);
        }
    }
}
