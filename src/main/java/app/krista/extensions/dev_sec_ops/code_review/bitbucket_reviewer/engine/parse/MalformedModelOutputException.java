package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse;

/** Raised when model output cannot be coerced into the findings schema. Triggers one repair retry. */
public class MalformedModelOutputException extends Exception {

    public MalformedModelOutputException(String message) {

        super(message);
    }

    public MalformedModelOutputException(String message, Throwable cause) {

        super(message, cause);
    }
}
