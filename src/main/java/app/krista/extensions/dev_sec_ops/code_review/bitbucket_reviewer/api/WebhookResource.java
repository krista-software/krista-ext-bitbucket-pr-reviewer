package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import java.nio.charset.StandardCharsets;

import javax.inject.Inject;
import javax.ws.rs.Consumes;
import javax.ws.rs.HeaderParam;
import javax.ws.rs.POST;
import javax.ws.rs.Path;
import javax.ws.rs.Produces;
import javax.ws.rs.core.MediaType;
import javax.ws.rs.core.Response;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.review.WebhookGateway;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.runtime.ReviewService;

/**
 * The workspace webhook endpoint: {@code POST {jaxrsId}/webhook}.
 *
 * A thin adapter. The admission decision — signature verification, parsing, enqueue — lives in
 * {@link WebhookGateway} so it can be tested as production code. This class only turns a
 * {@link WebhookGateway.Decision} into an HTTP response, and it returns immediately: Bitbucket
 * gives roughly ten seconds before treating a delivery as failed, and a review takes far longer.
 */
@Path("/")
public final class WebhookResource {

    private final WebhookGateway gateway;

    @Inject
    public WebhookResource(ReviewService reviewService) {

        this.gateway = new WebhookGateway(
                () -> reviewService.settings().webhookSecret(),
                reviewService::enqueue);
    }

    @POST
    @Path("/webhook")
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    public Response onPullRequestEvent(@HeaderParam("X-Hub-Signature") String signature,
                                       @HeaderParam("X-Event-Key") String eventKey,
                                       @HeaderParam("X-Request-UUID") String requestUuid,
                                       String body) {

        byte[] rawBody = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        WebhookGateway.Decision decision = gateway.handle(signature, eventKey, rawBody, requestUuid);
        return Response.status(decision.httpStatus())
                .type(MediaType.APPLICATION_JSON)
                .entity(decision.toJson())
                .build();
    }
}
