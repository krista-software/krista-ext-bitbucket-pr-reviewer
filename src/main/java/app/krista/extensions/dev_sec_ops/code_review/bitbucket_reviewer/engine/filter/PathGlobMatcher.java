package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter;

import java.nio.file.FileSystems;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.List;

/**
 * Compiles the comma-separated "Excluded Path Globs" attribute once, so a bad glob is rejected at
 * VALIDATE_ATTRIBUTES time rather than blowing up mid-review.
 */
public final class PathGlobMatcher {

    private final List<PathMatcher> matchers;
    private final List<String> patterns;

    private PathGlobMatcher(List<PathMatcher> matchers, List<String> patterns) {

        this.matchers = List.copyOf(matchers);
        this.patterns = List.copyOf(patterns);
    }

    /**
     * @throws IllegalArgumentException if any entry is not a valid glob — surfaced to the admin.
     */
    public static PathGlobMatcher compile(String commaSeparatedGlobs) {

        List<PathMatcher> matchers = new ArrayList<>();
        List<String> patterns = new ArrayList<>();
        if (commaSeparatedGlobs == null || commaSeparatedGlobs.isBlank()) {

            return new PathGlobMatcher(matchers, patterns);
        }
        for (String raw : commaSeparatedGlobs.split(",")) {

            String glob = raw.trim();
            if (glob.isEmpty()) {

                continue;
            }
            try {

                matchers.add(FileSystems.getDefault().getPathMatcher("glob:" + glob));
                patterns.add(glob);
            }
            catch (IllegalArgumentException | UnsupportedOperationException badGlob) {

                throw new IllegalArgumentException("Invalid path glob '" + glob + "': " + badGlob.getMessage(), badGlob);
            }
        }
        return new PathGlobMatcher(matchers, patterns);
    }

    public boolean isExcluded(String repoRelativePath) {

        if (repoRelativePath == null || repoRelativePath.isBlank()) {

            return false;
        }
        java.nio.file.Path path = java.nio.file.Path.of(repoRelativePath);
        for (PathMatcher matcher : matchers) {

            if (matcher.matches(path)) {

                return true;
            }
        }
        return false;
    }

    public List<String> patterns() {

        return patterns;
    }
}
