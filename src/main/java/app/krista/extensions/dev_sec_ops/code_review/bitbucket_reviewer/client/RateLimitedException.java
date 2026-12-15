package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client;

/** A 429 / 529 that carried a {@code Retry-After}, so the backoff can honour the server's number. */
public final class RateLimitedException extends HttpCallException implements RetryHelper.RetryAfterAware {

    private final long retryAfterMillis;

    public RateLimitedException(int statusCode, String message, long retryAfterMillis) {

        super(statusCode, message, false);
        this.retryAfterMillis = retryAfterMillis;
    }

    @Override
    public long retryAfterMillis() {

        return retryAfterMillis;
    }
}
