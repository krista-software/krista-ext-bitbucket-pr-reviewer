package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.api;

import java.util.Set;

import javax.ws.rs.ApplicationPath;
import javax.ws.rs.core.Application;

import org.jvnet.hk2.annotations.ContractsProvided;
import org.jvnet.hk2.annotations.Service;

import app.krista.sdk.atlassian.extension.authentication.AtlassianManagedCallbackResource;

/**
 * The JAX-RS application.
 *
 * Registers resource CLASSES, never injected instances. An {@code @Inject} field or constructor
 * parameter of a resource type on this class produces an {@code UnsatisfiedDependencyException} at
 * invoker-add time and blanks EVERY custom tab, not just the one that failed. Each resource keeps
 * its own {@code @Inject} constructor instead.
 */
@Service
@ApplicationPath("/")
@ContractsProvided(Application.class)
public final class BitbucketPrReviewerApplication extends Application {

    @Override
    public Set<Class<?>> getClasses() {

        return Set.of(
                BitbucketPrReviewerAuthUiResource.class,
                BitbucketPrReviewerAuditResource.class,
                BitbucketPrReviewerOAuthCallbackResource.class,
                AtlassianManagedCallbackResource.class,
                WebhookResource.class,
                ReviewsDashboardResource.class);
    }
}
