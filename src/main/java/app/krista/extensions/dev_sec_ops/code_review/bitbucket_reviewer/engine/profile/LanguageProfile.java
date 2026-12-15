package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile;

import java.util.List;

/**
 * A language review checklist, loaded from {@code src/main/resources/review-profiles/<id>.md}.
 *
 * Keeping the checklist in a resource rather than in code is deliberate: tuning what the reviewer
 * looks for is the main day-two activity and must not require a rebuild.
 */
public record LanguageProfile(String id, String displayName, List<String> filePatterns, String checklist) {

    public LanguageProfile {

        filePatterns = List.copyOf(filePatterns);
    }
}
