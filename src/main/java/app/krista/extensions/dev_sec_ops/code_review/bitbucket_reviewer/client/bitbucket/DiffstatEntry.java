package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket;

/** One row of {@code /diffstat}, used to size the change before the full diff is fetched. */
public record DiffstatEntry(String status, String oldPath, String newPath, int linesAdded, int linesRemoved) {

    public String path() {

        return newPath != null ? newPath : oldPath;
    }

    public int totalLines() {

        return linesAdded + linesRemoved;
    }
}
