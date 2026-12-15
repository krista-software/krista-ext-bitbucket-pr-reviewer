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
 * One AI review of one pull request at one commit.
 *
 * Named provider-agnostically so a future GitHub or GitLab reviewer in this domain can reuse it.
 * Findings are a multi-field rather than a nested entity: an {@code @Entity} field can never
 * reference another {@code @Entity} (field-types.md, confirmed defect).
 */
@Searchable
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
@Entity(name = "Code Review",
        id = "localDomainEntity_4f2b61c7-9d1e-4a08-b3c5-7e40a9d21f36",
        primaryKey = "Key",
        supportStore = false,
        description = "An automated AI review of a pull request at a specific source commit.")
public class CodeReview {

    @Searchable
    @Field.Text(name = "Key", required = false, description = "repository#pullRequestId#commit.")
    public String key;

    @Searchable
    @Field.Text(name = "Repository", required = false, description = "Repository slug.")
    public String repository;

    @Searchable
    @Field(name = "Pull Request Id", type = "Number", required = false,
            attributes = {@Attribute(name = "visualWidth", value = "S")}, options = {})
    public Double pullRequestId;

    @Field.Text(name = "Pull Request Url", required = false)
    public String pullRequestUrl;

    @ToString
    @Searchable
    @Field.Text(name = "Pull Request Title", required = false)
    public String pullRequestTitle;

    @Searchable
    @Field.Text(name = "Commit Hash", required = false)
    public String commitHash;

    @Field.Text(name = "Destination Branch", required = false)
    public String destinationBranch;

    @Searchable
    @Field.Text(name = "Status", required = false,
            description = "REVIEWED, SKIPPED_INELIGIBLE, SKIPPED_DUPLICATE, SUPERSEDED or FAILED.")
    public String status;

    @Field.Text(name = "Skip Reason", required = false)
    public String skipReason;

    @Field.Text(name = "Failure Reason", required = false)
    public String failureReason;

    @Field.Text(name = "Model", required = false)
    public String model;

    @Field.Text(name = "Review Mode", required = false)
    public String reviewMode;

    @Field(name = "Files Reviewed", type = "Number", required = false, attributes = {}, options = {})
    public Double filesReviewed;

    @Field(name = "Files Skipped", type = "Number", required = false, attributes = {}, options = {})
    public Double filesSkipped;

    @Field.Boolean(name = "Truncated", required = false,
            description = "True when the change exceeded Max Diff Lines and only the highest-risk files "
                    + "were reviewed.")
    public Boolean truncated;

    @Field(name = "Findings Found", type = "Number", required = false, attributes = {}, options = {})
    public Double findingsFound;

    @Field(name = "Findings Verified", type = "Number", required = false, attributes = {}, options = {})
    public Double findingsVerified;

    @Field(name = "Findings Posted", type = "Number", required = false, attributes = {}, options = {})
    public Double findingsPosted;

    @Field.Desc(name = "Findings",
            type = "[ { Path: Text, Line: Number, Severity: Text, Category: Text, Title: Text, "
                    + "Explanation: Paragraph, FailureScenario: Paragraph, SuggestedFix: Paragraph, "
                    + "Confidence: Number, Fingerprint: Text, Posted: Boolean, CommentId: Number } ]",
            required = false,
            description = "The verified findings, after ranking and capping.")
    public List<Map<String, Object>> findings;

    @Field(name = "Summary Comment Id", type = "Number", required = false, attributes = {}, options = {})
    public Double summaryCommentId;

    @Field.Desc(name = "Posted Comment Ids", type = "[ Text ]", required = false)
    public List<String> postedCommentIds;

    @Field(name = "Input Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double inputTokens;

    @Field(name = "Output Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double outputTokens;

    @Field(name = "Cache Read Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double cacheReadTokens;

    @Field(name = "Cache Write Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double cacheWriteTokens;

    @Field(name = "Cost USD", type = "Number", required = false, attributes = {}, options = {})
    public Double costUsd;

    @Field(name = "Duration Ms", type = "Number", required = false, attributes = {}, options = {})
    public Double durationMs;

    @Searchable
    @Field.Date(name = "Started At", required = false, includeTimeOfDay = true,
            allowPast = true, allowToday = true, allowFuture = false,
            attributes = {@Attribute(name = "dateFormat", value = "'MMM DD, yyyy h:mm:ss a'")}, options = {})
    public Long startedAt;

    @Field.Date(name = "Completed At", required = false, includeTimeOfDay = true,
            allowPast = true, allowToday = true, allowFuture = false,
            attributes = {@Attribute(name = "dateFormat", value = "'MMM DD, yyyy h:mm:ss a'")}, options = {})
    public Long completedAt;

    /** Insertion-ordered field map keyed by display name. For the entity store only. */
    public Map<String, Object> toFields() {

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("Key", key);
        fields.put("Repository", repository);
        fields.put("Pull Request Id", pullRequestId);
        fields.put("Pull Request Url", pullRequestUrl);
        fields.put("Pull Request Title", pullRequestTitle);
        fields.put("Commit Hash", commitHash);
        fields.put("Destination Branch", destinationBranch);
        fields.put("Status", status);
        fields.put("Skip Reason", skipReason);
        fields.put("Failure Reason", failureReason);
        fields.put("Model", model);
        fields.put("Review Mode", reviewMode);
        fields.put("Files Reviewed", filesReviewed);
        fields.put("Files Skipped", filesSkipped);
        fields.put("Truncated", truncated);
        fields.put("Findings Found", findingsFound);
        fields.put("Findings Verified", findingsVerified);
        fields.put("Findings Posted", findingsPosted);
        fields.put("Findings", findings);
        fields.put("Summary Comment Id", summaryCommentId);
        fields.put("Posted Comment Ids", postedCommentIds);
        fields.put("Input Tokens", inputTokens);
        fields.put("Output Tokens", outputTokens);
        fields.put("Cache Read Tokens", cacheReadTokens);
        fields.put("Cache Write Tokens", cacheWriteTokens);
        fields.put("Cost USD", costUsd);
        fields.put("Duration Ms", durationMs);
        fields.put("Started At", startedAt);
        fields.put("Completed At", completedAt);
        return fields;
    }
}
