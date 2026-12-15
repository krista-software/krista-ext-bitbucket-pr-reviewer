package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.inject.Inject;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.QueryParam;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import com.google.gson.Gson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.MetricsCalculator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewMetrics;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.ReviewRecord;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/**
 * The read-only "Reviews" custom tab.
 *
 * Serves its own small static page plus two JSON endpoints. Read-only by construction: there is no
 * POST, PUT or DELETE anywhere on this resource.
 */
@Path("/reviews")
public final class ReviewsDashboardResource {

    private static final Logger LOG = LoggerFactory.getLogger(ReviewsDashboardResource.class);
    private static final Gson GSON = new Gson();
    private static final int DEFAULT_DAYS = 30;
    private static final int MAX_ROWS = 200;

    private final ReviewService reviewService;

    @Inject
    public ReviewsDashboardResource(ReviewService reviewService) {

        this.reviewService = reviewService;
    }

    @GET
    @Produces(MediaType.TEXT_HTML)
    public Response page() {

        try (InputStream in = ReviewsDashboardResource.class.getResourceAsStream("/reviews/index.html")) {

            if (in == null) {

                return Response.status(Response.Status.NOT_FOUND)
                        .entity("<html><body><p>Reviews dashboard resource is missing from the jar.</p>"
                                + "</body></html>")
                        .build();
            }
            return Response.ok(new String(in.readAllBytes(), StandardCharsets.UTF_8)).build();
        }
        catch (IOException readFailure) {

            LOG.error("Could not read the Reviews dashboard page", readFailure);
            return Response.serverError().entity("<html><body><p>Could not load the dashboard.</p>"
                    + "</body></html>").build();
        }
    }

    @GET
    @Path("/api/recent")
    @Produces(MediaType.APPLICATION_JSON)
    public Response recent(@QueryParam("days") Integer days) {

        try {

            long since = sinceFor(days);
            List<ReviewRecord> records = reviewService.reviewStore().findSince(since);
            List<Map<String, Object>> rows = new ArrayList<>();
            for (ReviewRecord record : records) {

                if (rows.size() >= MAX_ROWS) {

                    break;
                }
                rows.add(toRow(record));
            }
            return Response.ok(GSON.toJson(Map.of("reviews", rows, "since", since))).build();
        }
        catch (RuntimeException failure) {

            LOG.error("Reviews dashboard could not list recent reviews", failure);
            return Response.serverError().entity(errorJson(failure)).build();
        }
    }

    @GET
    @Path("/api/metrics")
    @Produces(MediaType.APPLICATION_JSON)
    public Response metrics(@QueryParam("days") Integer days) {

        try {

            ReviewSettings settings = reviewService.settings();
            MetricsCalculator calculator = new MetricsCalculator(reviewService.reviewStore(),
                    reviewService.bitbucketClient(), new LanguageDetector(), settings.workspace(),
                    settings.monthlyBudgetUsd());
            ReviewMetrics metrics = calculator.calculate(sinceFor(days), null);
            return Response.ok(GSON.toJson(metrics)).build();
        }
        catch (RuntimeException failure) {

            LOG.error("Reviews dashboard could not compute metrics", failure);
            return Response.serverError().entity(errorJson(failure)).build();
        }
    }

    private Map<String, Object> toRow(ReviewRecord record) {

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("repository", record.repoSlug());
        row.put("pullRequestId", record.prId());
        row.put("pullRequestUrl", record.pullRequestUrl());
        row.put("pullRequestTitle", record.pullRequestTitle());
        row.put("commit", shortHash(record.commitHash()));
        row.put("status", record.status());
        row.put("skipReason", record.skipReason());
        row.put("findings", record.findingsPosted());
        row.put("costUsd", record.costUsd());
        row.put("model", record.model());
        row.put("startedAt", record.startedAt());
        return row;
    }

    private long sinceFor(Integer days) {

        int window = (days == null || days < 1) ? DEFAULT_DAYS : Math.min(days, 365);
        return System.currentTimeMillis() - Duration.ofDays(window).toMillis();
    }

    private String shortHash(String hash) {

        if (hash == null || hash.isBlank()) {

            return "";
        }
        return hash.length() <= 12 ? hash : hash.substring(0, 12);
    }

    private String errorJson(RuntimeException failure) {

        return GSON.toJson(Map.of("error", failure.getClass().getSimpleName(),
                "message", String.valueOf(failure.getMessage())));
    }
}
