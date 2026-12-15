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

/** Aggregated review statistics for a window, including the resolved-comment precision proxy. */
@Searchable
@Domain(id = BitbucketPrReviewerConstants.DOMAIN_ID,
        name = BitbucketPrReviewerConstants.DOMAIN_NAME,
        ecosystemId = BitbucketPrReviewerConstants.ECOSYSTEM_ID,
        ecosystemName = BitbucketPrReviewerConstants.ECOSYSTEM_NAME,
        ecosystemVersion = BitbucketPrReviewerConstants.ECOSYSTEM_VERSION)
@Entity(name = "Code Review Metrics",
        id = "localDomainEntity_8c31d5ae-20b7-4f93-9a6d-1be8c07f4452",
        primaryKey = "Window",
        supportStore = false,
        description = "Review volume, findings breakdown, spend and the resolved-comment rate for a window.")
public class CodeReviewMetrics {

    @ToString
    @Searchable
    @Field.Text(name = "Window", required = false,
            description = "Identifies the window these figures cover, e.g. since=1737072000000;repo=all.")
    public String window;

    @Field.Date(name = "Since", required = false, includeTimeOfDay = true,
            allowPast = true, allowToday = true, allowFuture = false,
            attributes = {@Attribute(name = "dateFormat", value = "'MMM DD, yyyy h:mm:ss a'")}, options = {})
    public Long since;

    @Searchable
    @Field.Text(name = "Repository", required = false, description = "Blank when every repository is included.")
    public String repository;

    @Field(name = "Pull Requests Reviewed", type = "Number", required = false, attributes = {}, options = {})
    public Double pullRequestsReviewed;

    @Field(name = "Reviews Succeeded", type = "Number", required = false, attributes = {}, options = {})
    public Double reviewsSucceeded;

    @Field(name = "Reviews Failed", type = "Number", required = false, attributes = {}, options = {})
    public Double reviewsFailed;

    @Field(name = "Reviews Skipped", type = "Number", required = false, attributes = {}, options = {})
    public Double reviewsSkipped;

    @Field(name = "Findings Total", type = "Number", required = false, attributes = {}, options = {})
    public Double findingsTotal;

    @Field.Desc(name = "Findings By Severity", type = "[ { Severity: Text, Count: Number } ]", required = false)
    public List<Map<String, Object>> findingsBySeverity;

    @Field.Desc(name = "Findings By Category", type = "[ { Category: Text, Count: Number } ]", required = false)
    public List<Map<String, Object>> findingsByCategory;

    @Field.Desc(name = "Findings By Language", type = "[ { Language: Text, Count: Number } ]", required = false)
    public List<Map<String, Object>> findingsByLanguage;

    @Field.Desc(name = "Skipped By Reason", type = "[ { Reason: Text, Count: Number } ]", required = false)
    public List<Map<String, Object>> skippedByReason;

    @Field(name = "Comments Posted", type = "Number", required = false, attributes = {}, options = {})
    public Double commentsPosted;

    @Field(name = "Comments Resolved", type = "Number", required = false, attributes = {}, options = {})
    public Double commentsResolved;

    @Field(name = "Comments Open", type = "Number", required = false, attributes = {}, options = {})
    public Double commentsOpen;

    @Field(name = "Resolved Rate Percent", type = "Number", required = false, attributes = {}, options = {},
            description = "Share of AI comments a human has resolved — the precision proxy.")
    public Double resolvedRatePercent;

    @Field.Boolean(name = "Resolved Rate Available", required = false,
            description = "False when Bitbucket could not be reached to read live comment state.")
    public Boolean resolvedRateAvailable;

    @Field(name = "Total Cost USD", type = "Number", required = false, attributes = {}, options = {})
    public Double totalCostUsd;

    @Field(name = "Month To Date Cost USD", type = "Number", required = false, attributes = {}, options = {})
    public Double monthToDateCostUsd;

    @Field(name = "Monthly Budget USD", type = "Number", required = false, attributes = {}, options = {})
    public Double monthlyBudgetUsd;

    @Field(name = "Budget Remaining USD", type = "Number", required = false, attributes = {}, options = {})
    public Double budgetRemainingUsd;

    @Field(name = "Total Input Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double totalInputTokens;

    @Field(name = "Total Output Tokens", type = "Number", required = false, attributes = {}, options = {})
    public Double totalOutputTokens;

    public Map<String, Object> toFields() {

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("Window", window);
        fields.put("Since", since);
        fields.put("Repository", repository);
        fields.put("Pull Requests Reviewed", pullRequestsReviewed);
        fields.put("Reviews Succeeded", reviewsSucceeded);
        fields.put("Reviews Failed", reviewsFailed);
        fields.put("Reviews Skipped", reviewsSkipped);
        fields.put("Findings Total", findingsTotal);
        fields.put("Findings By Severity", findingsBySeverity);
        fields.put("Findings By Category", findingsByCategory);
        fields.put("Findings By Language", findingsByLanguage);
        fields.put("Skipped By Reason", skippedByReason);
        fields.put("Comments Posted", commentsPosted);
        fields.put("Comments Resolved", commentsResolved);
        fields.put("Comments Open", commentsOpen);
        fields.put("Resolved Rate Percent", resolvedRatePercent);
        fields.put("Resolved Rate Available", resolvedRateAvailable);
        fields.put("Total Cost USD", totalCostUsd);
        fields.put("Month To Date Cost USD", monthToDateCostUsd);
        fields.put("Monthly Budget USD", monthlyBudgetUsd);
        fields.put("Budget Remaining USD", budgetRemainingUsd);
        fields.put("Total Input Tokens", totalInputTokens);
        fields.put("Total Output Tokens", totalOutputTokens);
        return fields;
    }
}
