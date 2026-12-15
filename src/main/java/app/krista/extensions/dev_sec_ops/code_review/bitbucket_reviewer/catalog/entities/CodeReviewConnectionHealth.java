package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.catalog.entities;

import java.util.LinkedHashMap;
import java.util.Map;

import app.krista.extension.impl.anno.Attribute;
import app.krista.extension.impl.anno.Domain;
import app.krista.extension.impl.anno.Entity;
import app.krista.extension.impl.anno.Field;
import app.krista.extension.impl.anno.Searchable;
import app.krista.extension.impl.anno.ToString;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.BitbucketPrReviewerConstants;

/**
 * Connectivity status for both sides of the pipeline.
 *
 * Reporting the two independently is the point: "it does not work" is useless, "Bitbucket is fine,
 * Anthropic rejected the key" is actionable.
 */
@Searchable
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
@Entity(name = "Code Review Connection Health",
        id = "localDomainEntity_d94a7f03-6c25-48be-91f7-2a30b8e5c417",
        primaryKey = "Bitbucket Workspace",
        supportStore = false,
        description = "Per-side connectivity status for the code-review provider and the AI provider.")
public class CodeReviewConnectionHealth {

    @Field.Boolean(name = "Bitbucket Reachable", required = false)
    public Boolean bitbucketReachable;

    @ToString
    @Field.Text(name = "Bitbucket Workspace", required = false)
    public String bitbucketWorkspace;

    @Field.Text(name = "Bitbucket Message", required = false)
    public String bitbucketMessage;

    @Field.Boolean(name = "Anthropic Reachable", required = false)
    public Boolean anthropicReachable;

    @Field.Text(name = "Anthropic Model", required = false)
    public String anthropicModel;

    @Field.Text(name = "Anthropic Message", required = false)
    public String anthropicMessage;

    @Field.Text(name = "Review Mode", required = false)
    public String reviewMode;

    @Field.Date(name = "Checked At", required = false, includeTimeOfDay = true,
            allowPast = true, allowToday = true, allowFuture = false,
            attributes = {@Attribute(name = "dateFormat", value = "'MMM DD, yyyy h:mm:ss a'")}, options = {})
    public Long checkedAt;

    public Map<String, Object> toFields() {

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("Bitbucket Reachable", bitbucketReachable);
        fields.put("Bitbucket Workspace", bitbucketWorkspace);
        fields.put("Bitbucket Message", bitbucketMessage);
        fields.put("Anthropic Reachable", anthropicReachable);
        fields.put("Anthropic Model", anthropicModel);
        fields.put("Anthropic Message", anthropicMessage);
        fields.put("Review Mode", reviewMode);
        fields.put("Checked At", checkedAt);
        return fields;
    }
}
