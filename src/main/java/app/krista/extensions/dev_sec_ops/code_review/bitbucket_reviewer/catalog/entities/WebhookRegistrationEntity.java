package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.krista.extension.impl.anno.Attribute;
import app.krista.extension.impl.anno.Domain;
import app.krista.extension.impl.anno.Entity;
import app.krista.extension.impl.anno.Field;
import app.krista.extension.impl.anno.Searchable;
import app.krista.extension.impl.anno.ToString;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;

/**
 * A registered workspace-level webhook subscription.
 *
 * The shared secret is deliberately absent from this entity — it is written to Bitbucket and never
 * read back, logged, or surfaced in a catalog response.
 */
@Searchable
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
@Entity(name = "Webhook Registration",
        id = "localDomainEntity_b07e4c92-5f38-41d6-8a7b-c5932e1d60af",
        primaryKey = "Uuid",
        supportStore = false,
        description = "A workspace-level webhook subscription that delivers pull-request events.")
public class WebhookRegistrationEntity {

    @Searchable
    @Field.Text(name = "Uuid", required = false)
    public String uuid;

    @ToString
    @Field.Text(name = "Url", required = false)
    public String url;

    @Field.Text(name = "Description", required = false)
    public String description;

    @Field.Boolean(name = "Active", required = false)
    public Boolean active;

    @Field.Text(name = "Subject Type", required = false)
    public String subjectType;

    @Searchable
    @Field.Text(name = "Workspace", required = false)
    public String workspace;

    @Field.Desc(name = "Events", type = "[ Text ]", required = false)
    public List<String> events;

    @Field.Date(name = "Created At", required = false, includeTimeOfDay = true,
            allowPast = true, allowToday = true, allowFuture = false,
            attributes = {@Attribute(name = "dateFormat", value = "'MMM DD, yyyy h:mm:ss a'")}, options = {})
    public Long createdAt;

    public Map<String, Object> toFields() {

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("Uuid", uuid);
        fields.put("Url", url);
        fields.put("Description", description);
        fields.put("Active", active);
        fields.put("Subject Type", subjectType);
        fields.put("Workspace", workspace);
        fields.put("Events", events);
        fields.put("Created At", createdAt);
        return fields;
    }
}
