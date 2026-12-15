package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

/** One HTTP call a fake server received, kept so assertions can inspect exactly what was sent. */
public record RecordedRequest(String method, String path, String query, String body,
                              java.util.Map<String, String> headers) {

    public boolean isPostTo(String pathSuffix) {

        return "POST".equals(method) && path.endsWith(pathSuffix);
    }

    public boolean isPutTo(String pathFragment) {

        return "PUT".equals(method) && path.contains(pathFragment);
    }
}
