package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.audit;

import java.util.Map;

import javax.inject.Inject;

import org.jvnet.hk2.annotations.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;
import app.krista.extensions.util.KeyValueStore;
import app.krista.sdk.atlassian.audit.KeyValueAuditStore;

/**
 * Owns THE one {@link KeyValueAuditStore}.
 *
 * Both the Authentication-tab resource and the Audit-tab resource must obtain the store from here
 * (Trap 5). Constructing a second one in either resource splits the data and the dashboard shows
 * half of it.
 *
 * Every method swallows its own failure by design — auditing must never break a catalog request —
 * but it logs at DEBUG rather than silently discarding, so a broken audit store is still findable.
 */
@Service
public final class BitbucketPrReviewerAuditService {

    private static final Logger LOG = LoggerFactory.getLogger(BitbucketPrReviewerAuditService.class);

    private static final String TRIGGERED = "CATALOG_REQUEST_TRIGGERED";
    private static final String SUCCESS = "CATALOG_REQUEST_SUCCESS";
    private static final String FAILURE = "CATALOG_REQUEST_FAILURE";

    private final KeyValueAuditStore auditStore;

    @Inject
    public BitbucketPrReviewerAuditService(KeyValueStore keyValueStore) {

        this.auditStore = new KeyValueAuditStore(keyValueStore, BitbucketPrReviewerConstants.EXTENSION_TYPE);
    }

    public KeyValueAuditStore getAuditStore() {

        return auditStore;
    }

    public void triggered(String invokerId, String catalogName) {

        record(invokerId, catalogName, TRIGGERED, "INFO", null);
    }

    public void success(String invokerId, String catalogName) {

        record(invokerId, catalogName, SUCCESS, "SUCCESS", null);
    }

    public void failure(String invokerId, String catalogName, Throwable cause) {

        record(invokerId, catalogName, FAILURE, "FAILURE", cause);
    }

    private void record(String invokerId, String catalogName, String type, String status, Throwable cause) {

        try {

            String message = cause == null
                    ? catalogName
                    : catalogName + ": " + cause.getClass().getSimpleName() + " - " + cause.getMessage();
            auditStore.record(invokerId, type, status, catalogName, message,
                    BitbucketPrReviewerConstants.EXTENSION_TYPE, Map.of());
        }
        catch (RuntimeException auditFailure) {

            LOG.debug("Audit record '{}' for '{}' could not be written", type, catalogName, auditFailure);
        }
    }
}
