package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Maps a changed file to its language profile.
 *
 * Profiles and their file patterns are declared here (the mapping is code) while the checklist text
 * itself lives in an editable resource (the content is data). The first matching profile wins, so the
 * order below is the precedence order, with the generic fallback last.
 */
public final class LanguageDetector {

    private static final String RESOURCE_DIR = "/review-profiles/";

    /**
     * Patterns are declared as bare globs and expanded to match at any depth.
     *
     * A glob of {@code **}{@code /*.java} does NOT match a repository-root file such as
     * {@code build.gradle} or {@code Dockerfile}, because {@code **}{@code /} requires at least one
     * separator. Root-level build files are exactly the ones that matter, so each pattern below is
     * registered in both forms — see {@link #expand(String)}.
     */
    private static final List<ProfileSpec> SPECS = List.of(
            new ProfileSpec("java", "Java", expand("*.java")),
            new ProfileSpec("typescript-angular", "TypeScript / Angular", expand("*.ts", "*.html")),
            new ProfileSpec("javascript-node", "JavaScript / Node", expand("*.js", "*.mjs", "*.cjs")),
            new ProfileSpec("python", "Python", expand("*.py")),
            new ProfileSpec("gradle", "Gradle (Groovy)", expand("*.gradle")),
            new ProfileSpec("dockerfile", "Dockerfile", expand("Dockerfile*")),
            new ProfileSpec("sql", "SQL / migrations", expand("*.sql")),
            new ProfileSpec("yaml-config", "YAML / config",
                    expand("*.yml", "*.yaml", "*.properties", "*.json")),
            new ProfileSpec("generic", "Generic fallback", List.of("**", "*")));

    /** Each bare pattern, plus its any-depth form. */
    private static List<String> expand(String... barePatterns) {

        List<String> expanded = new ArrayList<>(barePatterns.length * 2);
        for (String pattern : barePatterns) {

            expanded.add(pattern);
            expanded.add("**/" + pattern);
        }
        return List.copyOf(expanded);
    }

    private final Map<String, LanguageProfile> profilesById;

    public LanguageDetector() {

        this.profilesById = loadAll();
    }

    public LanguageProfile detect(String path) {

        for (ProfileSpec spec : SPECS) {

            if (spec.matches(path)) {

                LanguageProfile profile = profilesById.get(spec.id());
                if (profile != null) {

                    return profile;
                }
            }
        }
        return profilesById.get("generic");
    }

    /** Distinct profiles covering the given paths, in detector precedence order. */
    public List<LanguageProfile> detectAll(List<String> paths) {

        LinkedHashMap<String, LanguageProfile> distinct = new LinkedHashMap<>();
        for (String path : paths) {

            LanguageProfile profile = detect(path);
            distinct.putIfAbsent(profile.id(), profile);
        }
        return new ArrayList<>(distinct.values());
    }

    public Optional<LanguageProfile> byId(String id) {

        return Optional.ofNullable(profilesById.get(id));
    }

    public List<LanguageProfile> all() {

        return List.copyOf(profilesById.values());
    }

    private Map<String, LanguageProfile> loadAll() {

        Map<String, LanguageProfile> loaded = new LinkedHashMap<>();
        for (ProfileSpec spec : SPECS) {

            loaded.put(spec.id(), new LanguageProfile(spec.id(), spec.displayName(), spec.patterns(),
                    readChecklist(spec.id())));
        }
        return loaded;
    }

    private String readChecklist(String id) {

        String resource = RESOURCE_DIR + id + ".md";
        try (InputStream in = LanguageDetector.class.getResourceAsStream(resource)) {

            if (in == null) {

                throw new IllegalStateException("Missing review profile resource " + resource
                        + " — the jar was built without its review-profiles directory.");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException cause) {

            throw new IllegalStateException("Could not read review profile " + resource, cause);
        }
    }

    private record ProfileSpec(String id, String displayName, List<String> patterns) {

        boolean matches(String path) {

            if (path == null || path.isBlank()) {

                return false;
            }
            Path candidate = Path.of(path);
            for (String pattern : patterns) {

                PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + pattern);
                if (matcher.matches(candidate)) {

                    return true;
                }
            }
            return false;
        }
    }
}
