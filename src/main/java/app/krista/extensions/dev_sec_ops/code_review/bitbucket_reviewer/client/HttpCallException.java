package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client;

/**
 * A failed HTTP call, carrying enough to decide retry-vs-fail-fast without re-parsing the response.
 *
 * {@code actionable} marks the 401/403 case, where retrying is pointless and the message is written
 * for the admin rather than for a log grep.
 */
public class HttpCallException extends Exception {

    private final int statusCode;
    private final boolean actionable;

    public HttpCallException(int statusCode, String message, boolean actionable) {

        super(message);
        this.statusCode = statusCode;
        this.actionable = actionable;
    }

    public HttpCallException(int statusCode, String message, boolean actionable, Throwable cause) {

        super(message, cause);
        this.statusCode = statusCode;
        this.actionable = actionable;
    }

    public int statusCode() {

        return statusCode;
    }

    public boolean actionable() {

        return actionable;
    }

    public boolean retryable() {

        return statusCode == 429 || statusCode == 529 || (statusCode >= 500 && statusCode <= 599) || statusCode == 0;
    }
}
