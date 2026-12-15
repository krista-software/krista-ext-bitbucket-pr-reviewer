package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;

/**
 * Bounded virtual-thread queue with per-pull-request serialisation.
 *
 * Two behaviours matter here. Work for the same pull request is chained, never run concurrently, so
 * two commits cannot both be publishing comments at once. And when a newer commit arrives for a PR
 * that already has work queued, the older one is marked superseded and short-circuits at its next
 * checkpoint — reviewing a commit nobody is looking at any more wastes money and posts comments on
 * stale lines.
 */
public final class ReviewQueue implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ReviewQueue.class);

    private final ExecutorService executor;
    private final Semaphore capacity;
    private final Map<String, CompletableFuture<Void>> chainByPullRequest = new ConcurrentHashMap<>();
    private final Map<String, String> latestCommitByPullRequest = new ConcurrentHashMap<>();
    private final AtomicInteger inFlight = new AtomicInteger();

    public ReviewQueue(int maxQueued) {

        this.executor = Executors.newThreadPerTaskExecutor(
                Thread.ofVirtual().name("bb-pr-review-", 0).factory());
        this.capacity = new Semaphore(Math.max(1, maxQueued));
    }

    /**
     * @return a future completing with the outcome, or completing immediately with
     *         {@code SkippedIneligible} when the queue is full
     */
    public CompletableFuture<ReviewOutcome> submit(ReviewRequest request, ReviewTask task) {

        if (!capacity.tryAcquire()) {

            LOG.warn("Review queue is full; rejecting {} so the webhook still answers in time.", request.key());
            return CompletableFuture.completedFuture(
                    new ReviewOutcome.Failed(request.key(), "Review queue is full; retry with Review Pull Request."));
        }

        latestCommitByPullRequest.put(request.pullRequestKey(), request.sourceCommitHash());
        CompletableFuture<ReviewOutcome> result = new CompletableFuture<>();

        chainByPullRequest.compute(request.pullRequestKey(), (pullRequestKey, previous) -> {

            CompletableFuture<Void> head = previous == null ? CompletableFuture.completedFuture(null) : previous;
            return head.handleAsync((ignored, previousFailure) -> {

                runOne(request, task, result);
                return null;
            }, executor);
        });
        return result;
    }

    private void runOne(ReviewRequest request, ReviewTask task, CompletableFuture<ReviewOutcome> result) {

        inFlight.incrementAndGet();
        try {

            if (isSuperseded(request)) {

                result.complete(new ReviewOutcome.Superseded(request.key(),
                        latestCommitByPullRequest.get(request.pullRequestKey())));
                return;
            }
            result.complete(task.run(() -> isSuperseded(request)));
        }
        catch (Exception failure) {

            LOG.error("Review task for {} threw out of the pipeline", request.key(), failure);
            result.complete(new ReviewOutcome.Failed(request.key(), failure.getMessage()));
        }
        finally {

            inFlight.decrementAndGet();
            capacity.release();
        }
    }

    /** True once a newer commit for the same pull request has been submitted. */
    public boolean isSuperseded(ReviewRequest request) {

        String latest = latestCommitByPullRequest.get(request.pullRequestKey());
        return latest != null && !latest.equals(request.sourceCommitHash());
    }

    public int inFlight() {

        return inFlight.get();
    }

    @Override
    public void close() {

        executor.shutdown();
        try {

            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {

                executor.shutdownNow();
            }
        }
        catch (InterruptedException interrupted) {

            Thread.currentThread().interrupt();
            executor.shutdownNow();
        }
    }

    /** The orchestrator call, given a supplier it should poll at each checkpoint. */
    @FunctionalInterface
    public interface ReviewTask {

        ReviewOutcome run(SupersededCheck supersededCheck) throws Exception;
    }

    @FunctionalInterface
    public interface SupersededCheck {

        boolean isSuperseded();
    }
}
