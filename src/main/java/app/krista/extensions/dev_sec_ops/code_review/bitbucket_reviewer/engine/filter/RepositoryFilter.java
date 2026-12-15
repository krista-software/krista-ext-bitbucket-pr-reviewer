package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Allowlist / denylist over repository slugs. An empty allowlist means "every repository". */
public final class RepositoryFilter {

    private final Set<String> allowlist;
    private final Set<String> denylist;

    private RepositoryFilter(Set<String> allowlist, Set<String> denylist) {

        this.allowlist = Set.copyOf(allowlist);
        this.denylist = Set.copyOf(denylist);
    }

    public static RepositoryFilter of(String allowCsv, String denyCsv) {

        return new RepositoryFilter(parse(allowCsv), parse(denyCsv));
    }

    public boolean isAllowed(String repoSlug) {

        if (repoSlug == null || repoSlug.isBlank()) {

            return false;
        }
        String slug = repoSlug.trim().toLowerCase(Locale.ROOT);
        if (denylist.contains(slug)) {

            return false;
        }
        return allowlist.isEmpty() || allowlist.contains(slug);
    }

    private static Set<String> parse(String csv) {

        Set<String> values = new LinkedHashSet<>();
        if (csv == null || csv.isBlank()) {

            return values;
        }
        for (String raw : csv.split(",")) {

            String slug = raw.trim().toLowerCase(Locale.ROOT);
            if (!slug.isEmpty()) {

                values.add(slug);
            }
        }
        return values;
    }
}
