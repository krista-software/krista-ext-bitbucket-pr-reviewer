package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.ReviewOutcome;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Scenario 5 at the queue level: per-PR serialisation and supersession. */
class ReviewQueueTest {

    private ReviewRequest request(long prId, String commit) {

        return new ReviewRequest(ReviewRequest.EVENT_UPDATED, "syncappinc", "global-services",
                "syncappinc/global-services", prId, commit, false);
    }

    @Test
    @DisplayName("A newer commit on the same PR supersedes the one already queued")
    void newerCommitSupersedesTheOlderOne() throws Exception {

        try (ReviewQueue queue = new ReviewQueue(8)) {

            CountDownLatch firstStarted = new CountDownLatch(1);
            CountDownLatch releaseFirst = new CountDownLatch(1);

            CompletableFuture<ReviewOutcome> first = queue.submit(request(1, "old-commit"), check -> {

                firstStarted.countDown();
                releaseFirst.await(5, TimeUnit.SECONDS);
                if (check.isSuperseded()) {

                    return new ReviewOutcome.Superseded("syncappinc/global-services#1#old-commit",
                            "new-commit");
                }
                return new ReviewOutcome.Reviewed("syncappinc/global-services#1#old-commit", 0, 0, 0, 0);
            });

            assertTrue(firstStarted.await(5, TimeUnit.SECONDS));
            CompletableFuture<ReviewOutcome> second = queue.submit(request(1, "new-commit"),
                    check -> new ReviewOutcome.Reviewed("syncappinc/global-services#1#new-commit",
                            0, 0, 1, 0));
            releaseFirst.countDown();

            assertInstanceOf(ReviewOutcome.Superseded.class, first.get(10, TimeUnit.SECONDS));
            assertInstanceOf(ReviewOutcome.Reviewed.class, second.get(10, TimeUnit.SECONDS));
        }
    }

    @Test
    @DisplayName("Work for one pull request never runs concurrently")
    void workForOnePullRequestIsSerialised() throws Exception {

        try (ReviewQueue queue = new ReviewQueue(16)) {

            AtomicInteger concurrent = new AtomicInteger();
            AtomicInteger maxConcurrent = new AtomicInteger();
            List<CompletableFuture<ReviewOutcome>> futures = new CopyOnWriteArrayList<>();

            for (int i = 0; i < 6; i++) {

                String commit = "commit-" + i;
                futures.add(queue.submit(request(7, commit), check -> {

                    maxConcurrent.accumulateAndGet(concurrent.incrementAndGet(), Math::max);
                    Thread.sleep(20);
                    concurrent.decrementAndGet();
                    return new ReviewOutcome.Reviewed(commit, 0, 0, 0, 0);
                }));
            }
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(30, TimeUnit.SECONDS);

            assertEquals(1, maxConcurrent.get(),
                    "two reviews of the same pull request must never overlap");
        }
    }

    @Test
    @DisplayName("Different pull requests are allowed to run in parallel")
    void differentPullRequestsRunInParallel() throws Exception {

        try (ReviewQueue queue = new ReviewQueue(16)) {

            CountDownLatch bothRunning = new CountDownLatch(2);
            List<CompletableFuture<ReviewOutcome>> futures = List.of(
                    queue.submit(request(1, "a"), check -> {

                        bothRunning.countDown();
                        assertTrue(bothRunning.await(5, TimeUnit.SECONDS));
                        return new ReviewOutcome.Reviewed("a", 0, 0, 0, 0);
                    }),
                    queue.submit(request(2, "b"), check -> {

                        bothRunning.countDown();
                        assertTrue(bothRunning.await(5, TimeUnit.SECONDS));
                        return new ReviewOutcome.Reviewed("b", 0, 0, 0, 0);
                    }));

            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).get(15, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("A task that throws becomes Failed rather than escaping the queue")
    void thrownExceptionBecomesFailed() throws Exception {

        try (ReviewQueue queue = new ReviewQueue(4)) {

            CompletableFuture<ReviewOutcome> future = queue.submit(request(3, "c"), check -> {

                throw new IllegalStateException("pipeline exploded");
            });

            ReviewOutcome.Failed failed = assertInstanceOf(ReviewOutcome.Failed.class,
                    future.get(10, TimeUnit.SECONDS));
            assertTrue(failed.reason().contains("pipeline exploded"));
        }
    }

    @Test
    @DisplayName("A full queue rejects rather than blocking the webhook thread")
    void fullQueueRejectsImmediately() throws Exception {

        try (ReviewQueue queue = new ReviewQueue(1)) {

            CountDownLatch hold = new CountDownLatch(1);
            queue.submit(request(1, "a"), check -> {

                hold.await(5, TimeUnit.SECONDS);
                return new ReviewOutcome.Reviewed("a", 0, 0, 0, 0);
            });

            CompletableFuture<ReviewOutcome> rejected = queue.submit(request(2, "b"),
                    check -> new ReviewOutcome.Reviewed("b", 0, 0, 0, 0));

            assertInstanceOf(ReviewOutcome.Failed.class, rejected.get(5, TimeUnit.SECONDS));
            hold.countDown();
        }
    }
}
