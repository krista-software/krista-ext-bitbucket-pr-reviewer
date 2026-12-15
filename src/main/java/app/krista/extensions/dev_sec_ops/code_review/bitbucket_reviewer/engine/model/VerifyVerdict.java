package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model;

/** Pass-2 adversarial result for a single candidate finding. */
public record VerifyVerdict(boolean confirmed, String reason, double revisedConfidence) {

    public static VerifyVerdict rejected(String reason) {

        return new VerifyVerdict(false, reason, 0.0d);
    }
}
