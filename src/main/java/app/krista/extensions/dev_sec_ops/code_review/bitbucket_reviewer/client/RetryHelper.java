package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Exponential backoff with jitter, honouring {@code Retry-After}, capped at 5 attempts.
 *
 * Fail-fast on 401/403 is a first-class case rather than "a retry that happens to give up": retrying
 * a credential problem five times just delays an error the admin needs to see now.
 */
public final class RetryHelper {

    private static final Logger LOG = LoggerFactory.getLogger(RetryHelper.class);

    public static final int MAX_ATTEMPTS = 5;

    private final Duration baseDelay;
    private final Sleeper sleeper;

    public RetryHelper() {

        this(Duration.ofMillis(500), RetryHelper::sleepQuietly);
    }

    public RetryHelper(Duration baseDelay, Sleeper sleeper) {

        this.baseDelay = baseDelay;
        this.sleeper = sleeper;
    }

    /** Test seam: no real waiting, so a 429-then-200 test does not cost wall-clock seconds. */
    public static RetryHelper withoutDelays() {

        return new RetryHelper(Duration.ZERO, millis -> { });
    }

    public <T> T execute(String operation, RetryableCall<T> call) throws HttpCallException {

        HttpCallException last = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {

            try {

                return call.run();
            }
            catch (HttpCallException failure) {

                last = failure;
                if (!failure.retryable()) {

                    throw failure;
                }
                if (attempt == MAX_ATTEMPTS) {

                    break;
                }
                long waitMillis = backoffMillis(attempt, retryAfterMillis(failure));
                LOG.warn("{} failed with HTTP {} (attempt {}/{}); retrying in {} ms",
                        operation, failure.statusCode(), attempt, MAX_ATTEMPTS, waitMillis);
                sleeper.sleep(waitMillis);
            }
        }
        throw new HttpCallException(last == null ? 0 : last.statusCode(),
                operation + " failed after " + MAX_ATTEMPTS + " attempts: "
                        + (last == null ? "unknown error" : last.getMessage()),
                false,
                last);
    }

    private long retryAfterMillis(HttpCallException failure) {

        if (failure instanceof RetryAfterAware aware) {

            return aware.retryAfterMillis();
        }
        return -1L;
    }

    private long backoffMillis(int attempt, long retryAfterMillis) {

        if (retryAfterMillis > 0) {

            return retryAfterMillis;
        }
        long exponential = baseDelay.toMillis() * (1L << (attempt - 1));
        if (exponential <= 0) {

            return 0L;
        }
        long jitter = ThreadLocalRandom.current().nextLong(exponential / 2 + 1);
        return exponential + jitter;
    }

    private static void sleepQuietly(long millis) {

        if (millis <= 0) {

            return;
        }
        try {

            Thread.sleep(millis);
        }
        catch (InterruptedException interrupted) {

            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while backing off before a retry", interrupted);
        }
    }

    @FunctionalInterface
    public interface RetryableCall<T> {

        T run() throws HttpCallException;
    }

    @FunctionalInterface
    public interface Sleeper {

        void sleep(long millis);
    }

    /** Implemented by exceptions that carry a server-supplied {@code Retry-After}. */
    public interface RetryAfterAware {

        long retryAfterMillis();
    }
}
