package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** Loads the recorded payloads under {@code src/test/resources/fixtures/}. */
public final class Fixtures {

    private Fixtures() {

        throw new AssertionError("utility class");
    }

    public static String load(String name) {

        String resource = "/fixtures/" + name;
        try (InputStream in = Fixtures.class.getResourceAsStream(resource)) {

            if (in == null) {

                throw new IllegalStateException("Missing test fixture " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException cause) {

            throw new UncheckedIOException("Could not read " + resource, cause);
        }
    }

    public static String pullRequest(long id, String title, String description, boolean draft,
                                     String authorAccountId, String authorNickname, String commitHash,
                                     String sourceBranch, String destinationBranch, String state) {

        return load("pullrequest-template.json")
                .replace("{{ID}}", String.valueOf(id))
                .replace("{{TITLE}}", escape(title))
                .replace("{{DESCRIPTION}}", escape(description))
                .replace("{{DRAFT}}", String.valueOf(draft))
                .replace("{{AUTHOR_ACCOUNT_ID}}", escape(authorAccountId))
                .replace("{{AUTHOR_NICKNAME}}", escape(authorNickname))
                .replace("{{COMMIT_HASH}}", escape(commitHash))
                .replace("{{SOURCE_BRANCH}}", escape(sourceBranch))
                .replace("{{DESTINATION_BRANCH}}", escape(destinationBranch))
                .replace("{{STATE}}", escape(state));
    }

    public static String webhookEvent(String repoFullName, long prId, String commitHash) {

        return load("webhook-pullrequest-event.json")
                .replace("{{REPO_FULL_NAME}}", escape(repoFullName))
                .replace("{{REPO_SLUG}}", escape(repoFullName.substring(repoFullName.indexOf('/') + 1)))
                .replace("{{PR_ID}}", String.valueOf(prId))
                .replace("{{COMMIT_HASH}}", escape(commitHash));
    }

    private static String escape(String value) {

        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
