package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.client.bitbucket;

import java.util.List;

/** A workspace-level webhook subscription. {@code updated} records whether it already existed. */
public record WebhookRegistration(String uuid,
                                  String url,
                                  String description,
                                  boolean active,
                                  String subjectType,
                                  List<String> events,
                                  boolean updated) {

    public WebhookRegistration {

        events = List.copyOf(events);
    }
}
