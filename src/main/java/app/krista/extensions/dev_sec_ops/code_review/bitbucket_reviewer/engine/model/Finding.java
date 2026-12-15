package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model;

/**
 * One candidate defect, exactly matching the JSON schema the model is asked to return.
 *
 * {@code fingerprint} and {@code postedInline} are filled in locally after parsing; the model never
 * supplies them.
 */
public record Finding(String path,
                      int line,
                      Severity severity,
                      String category,
                      String title,
                      String explanation,
                      String failureScenario,
                      String suggestedFix,
                      double confidence,
                      String fingerprint,
                      boolean postedInline,
                      Long commentId) {

    public Finding withFingerprint(String newFingerprint) {

        return new Finding(path, line, severity, category, title, explanation, failureScenario,
                suggestedFix, confidence, newFingerprint, postedInline, commentId);
    }

    public Finding withConfidence(double newConfidence) {

        return new Finding(path, line, severity, category, title, explanation, failureScenario,
                suggestedFix, newConfidence, fingerprint, postedInline, commentId);
    }

    public Finding withPosted(boolean inline, Long newCommentId) {

        return new Finding(path, line, severity, category, title, explanation, failureScenario,
                suggestedFix, confidence, fingerprint, inline, newCommentId);
    }
}
