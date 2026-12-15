package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.Locale;
import java.util.Optional;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket.PullRequestInfo;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.SkipReason;

/**
 * The eligibility filters, in the order a webhook delivery meets them.
 *
 * Split into a pre-fetch check (cheap, from the event alone) and a post-fetch check (needs the PR),
 * so an ineligible delivery costs at most one API call and never a model call.
 */
public final class EligibilityChecker {

    public static final String SKIP_MARKER = "[skip-review]";

    private final ReviewSettings settings;
    private final String botAccountId;
    private final String botNickname;

    public EligibilityChecker(ReviewSettings settings, String botAccountId, String botNickname) {

        this.settings = settings;
        this.botAccountId = botAccountId;
        this.botNickname = botNickname;
    }

    /** Checks that need only the delivery itself. */
    public Optional<SkipReason> checkEvent(ReviewRequest request) {

        if (!request.isSupportedEvent()) {

            return Optional.of(SkipReason.UNSUPPORTED_EVENT);
        }
        if (!settings.repositoryFilter().isAllowed(request.repoSlug())) {

            return Optional.of(SkipReason.REPO_FILTER);
        }
        return Optional.empty();
    }

    /**
     * Checks that need the fetched pull request.
     *
     * @param previouslyReviewedCommit the commit of the newest stored review for this PR, or null
     */
    public Optional<SkipReason> checkPullRequest(ReviewRequest request, PullRequestInfo pullRequest,
                                                 String previouslyReviewedCommit) {

        if (!pullRequest.isOpen()) {

            return Optional.of(SkipReason.PR_NOT_OPEN);
        }
        if (pullRequest.draft()) {

            return Optional.of(SkipReason.DRAFT);
        }
        if (isBotAuthored(pullRequest)) {

            return Optional.of(SkipReason.BOT_AUTHOR);
        }
        if (hasSkipMarker(pullRequest.title())) {

            return Optional.of(SkipReason.SKIP_MARKER);
        }
        if (isTitleOnlyUpdate(request, pullRequest, previouslyReviewedCommit)) {

            return Optional.of(SkipReason.TITLE_ONLY_UPDATE);
        }
        return Optional.empty();
    }

    private boolean isBotAuthored(PullRequestInfo pullRequest) {

        if (botAccountId != null && !botAccountId.isBlank()
                && botAccountId.equals(pullRequest.authorAccountId())) {

            return true;
        }
        return botNickname != null && !botNickname.isBlank()
                && botNickname.equalsIgnoreCase(pullRequest.authorNickname());
    }

    private boolean hasSkipMarker(String title) {

        return title != null && title.toLowerCase(Locale.ROOT).contains(SKIP_MARKER);
    }

    /**
     * A {@code pullrequest:updated} whose source commit is unchanged is a title or description edit.
     *
     * The event's own commit hash is compared against the last reviewed one rather than against the
     * freshly fetched PR, because the PR always reports its current head.
     */
    private boolean isTitleOnlyUpdate(ReviewRequest request, PullRequestInfo pullRequest,
                                      String previouslyReviewedCommit) {

        if (request.force() || !ReviewRequest.EVENT_UPDATED.equals(request.eventKey())) {

            return false;
        }
        if (previouslyReviewedCommit == null || previouslyReviewedCommit.isBlank()) {

            return false;
        }
        String currentCommit = pullRequest.sourceCommitHash();
        return previouslyReviewedCommit.equals(currentCommit);
    }
}
