package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.AttributeKeys;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewMode;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.ReviewSettings;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.config.SettingsValidator;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.ModelPricing;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.cost.TokenUsage;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.PathGlobMatcher;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.filter.RepositoryFilter;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Finding;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.model.Severity;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.FindingsParser;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.parse.MalformedModelOutputException;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.profile.LanguageDetector;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.publish.CommentMarkers;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.rank.FindingRanker;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security.SecretRedactor;
import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.security.WebhookSignatureVerifier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Focused tests for the pure-Java engine pieces the pipeline depends on. */
class EngineUnitTest {

    @Nested
    @DisplayName("WebhookSignatureVerifier")
    class Signatures {

        private final WebhookSignatureVerifier verifier = new WebhookSignatureVerifier("s3cret");

        @Test
        void acceptsItsOwnSignature() {

            byte[] body = "{\"hello\":\"world\"}".getBytes(StandardCharsets.UTF_8);

            assertTrue(verifier.isValid(verifier.sign(body), body));
        }

        @Test
        void rejectsAnUnprefixedHexDigest() {

            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
            String withoutPrefix = verifier.sign(body).substring("sha256=".length());

            assertFalse(verifier.isValid(withoutPrefix, body));
        }

        @Test
        void rejectsGarbageAndEmptyInput() {

            byte[] body = "{}".getBytes(StandardCharsets.UTF_8);

            assertFalse(verifier.isValid("sha256=zzzz", body));
            assertFalse(verifier.isValid("sha256=", body));
            assertFalse(verifier.isValid("", body));
            assertFalse(verifier.isValid(null, body));
        }

        @Test
        void refusesToConstructWithoutASecret() {

            assertThrows(IllegalArgumentException.class, () -> new WebhookSignatureVerifier(""));
            assertThrows(IllegalArgumentException.class, () -> new WebhookSignatureVerifier(null));
        }
    }

    @Nested
    @DisplayName("SecretRedactor")
    class Secrets {

        @Test
        void masksAssignedCredentialsButKeepsTheSurroundingCode() {

            String redacted = SecretRedactor.redact("datasource.password=Sup3rSecretDbP4ssw0rd!x9");

            assertFalse(redacted.contains("Sup3rSecretDbP4ssw0rd!x9"));
            assertTrue(redacted.contains("datasource.password="));
            assertTrue(redacted.contains(SecretRedactor.PLACEHOLDER));
        }

        @Test
        void masksProviderKeyShapes() {

            assertFalse(SecretRedactor.redact("key: sk-ant-api03-ABCDEFGHIJKLMNOPQRSTUVWXYZ012345")
                    .contains("ABCDEFGHIJKLMNOPQRSTUVWXYZ"));
            assertFalse(SecretRedactor.redact("AKIAIOSFODNN7EXAMPLE").contains("AKIAIOSFODNN7EXAMPLE"));
            assertFalse(SecretRedactor.redact("url=https://user:hunter2pass@example.com/x")
                    .contains("hunter2pass"));
        }

        @Test
        void detectsWithoutModifyingWhenAsked() {

            assertTrue(SecretRedactor.looksLikeSecret("api_key = \"abcd1234efgh5678\""));
            assertFalse(SecretRedactor.looksLikeSecret("int total = orders.size();"));
        }

        @Test
        void leavesOrdinaryCodeAlone() {

            String code = "public BigDecimal totalFor(String customerId) { return BigDecimal.ZERO; }";

            assertEquals(code, SecretRedactor.redact(code));
        }
    }

    @Nested
    @DisplayName("CommentMarkers")
    class Fingerprints {

        @Test
        void sameLogicalFindingProducesTheSameFingerprint() {

            String a = CommentMarkers.fingerprint("A.java", "Null deref on  order", "x = null;");
            String b = CommentMarkers.fingerprint("A.java", "NULL DEREF ON ORDER", "x = null;");

            assertEquals(a, b, "case and whitespace must not change the fingerprint");
        }

        @Test
        void differentPathOrSnippetProducesADifferentFingerprint() {

            String base = CommentMarkers.fingerprint("A.java", "t", "x");

            assertNotEquals(base, CommentMarkers.fingerprint("B.java", "t", "x"));
            assertNotEquals(base, CommentMarkers.fingerprint("A.java", "t", "y"));
        }

        @Test
        void extractsFingerprintsFromLiveCommentBodies() {

            String fingerprint = CommentMarkers.fingerprint("A.java", "t", "x");
            String body = CommentMarkers.marker(fingerprint) + "\nSome comment text";

            assertEquals(java.util.Set.of(fingerprint),
                    CommentMarkers.extractFingerprints(List.of(body)));
        }

        @Test
        void recognisesTheSummaryMarker() {

            assertTrue(CommentMarkers.isSummaryComment(CommentMarkers.SUMMARY_MARKER + "\n## AI review"));
            assertFalse(CommentMarkers.isSummaryComment("an ordinary human comment"));
        }
    }

    @Nested
    @DisplayName("FindingsParser")
    class Parsing {

        private final FindingsParser parser = new FindingsParser();

        @Test
        void parsesTheDocumentedSchema() throws Exception {

            List<Finding> findings = parser.parseFindings("""
                    {"findings":[{"path":"A.java","line":7,"severity":"CRITICAL","category":"security",
                    "title":"SQL injection","explanation":"e","failure_scenario":"f",
                    "suggested_fix":"s","confidence":0.91}]}
                    """);

            assertEquals(1, findings.size());
            Finding finding = findings.get(0);
            assertEquals("A.java", finding.path());
            assertEquals(7, finding.line());
            assertEquals(Severity.CRITICAL, finding.severity());
            assertEquals("security", finding.category());
            assertEquals(0.91d, finding.confidence(), 0.0001d);
        }

        @Test
        void toleratesAMarkdownFenceAndSurroundingProse() throws Exception {

            List<Finding> findings = parser.parseFindings(
                    "Here you go:\n```json\n{\"findings\": []}\n```\nHope that helps!");

            assertTrue(findings.isEmpty());
        }

        @Test
        void clampsConfidenceAndTruncatesAnOverlongTitle() throws Exception {

            String longTitle = "x".repeat(200);
            List<Finding> findings = parser.parseFindings("""
                    {"findings":[{"path":"A.java","line":1,"severity":"LOW","category":"nonsense",
                    "title":"%s","confidence":7.5}]}
                    """.formatted(longTitle));

            Finding finding = findings.get(0);
            assertEquals(80, finding.title().length(), "titles are capped at 80 characters");
            assertEquals(1.0d, finding.confidence(), 0.0001d);
            assertEquals("correctness", finding.category(), "an unknown category falls back");
        }

        @Test
        void rejectsOutputWithNoJsonAtAll() {

            assertThrows(MalformedModelOutputException.class,
                    () -> new FindingsParser().parseFindings("I had a look and it seems fine."));
        }

        @Test
        void rejectsAFindingMissingItsPathOrSeverity() {

            assertThrows(MalformedModelOutputException.class, () -> new FindingsParser()
                    .parseFindings("{\"findings\":[{\"line\":1,\"severity\":\"LOW\",\"title\":\"t\"}]}"));
            assertThrows(MalformedModelOutputException.class, () -> new FindingsParser()
                    .parseFindings("{\"findings\":[{\"path\":\"A\",\"severity\":\"NOPE\",\"title\":\"t\"}]}"));
        }

        @Test
        void parsesBothVerdictShapes() throws Exception {

            assertTrue(parser.parseVerdict(
                    "{\"verdict\":\"CONFIRMED\",\"reason\":\"r\",\"revised_confidence\":0.8}").confirmed());
            assertFalse(parser.parseVerdict(
                    "{\"verdict\":\"REJECTED\",\"reason\":\"r\"}").confirmed());
        }

        @Test
        void rejectsAnUnknownVerdict() {

            assertThrows(MalformedModelOutputException.class,
                    () -> new FindingsParser().parseVerdict("{\"verdict\":\"MAYBE\"}"));
        }
    }

    @Nested
    @DisplayName("FindingRanker")
    class Ranking {

        private final FindingRanker ranker = new FindingRanker(Severity.MEDIUM, 0.7d, 3);

        @Test
        void ordersBySeverityThenConfidenceAndCapsTheList() {

            List<Finding> ranked = ranker.rank(List.of(
                    finding("A.java", 1, Severity.LOW, "low", 0.99d),
                    finding("B.java", 2, Severity.CRITICAL, "crit", 0.8d),
                    finding("C.java", 3, Severity.HIGH, "high-a", 0.75d),
                    finding("D.java", 4, Severity.HIGH, "high-b", 0.95d),
                    finding("E.java", 5, Severity.MEDIUM, "med", 0.9d)));

            assertEquals(3, ranked.size(), "capped at Max Findings");
            assertEquals(Severity.CRITICAL, ranked.get(0).severity());
            assertEquals("high-b", ranked.get(1).title(), "higher confidence wins within a severity");
            assertEquals("high-a", ranked.get(2).title());
            assertTrue(ranked.stream().noneMatch(f -> f.severity() == Severity.LOW),
                    "LOW is below the MEDIUM floor");
        }

        @Test
        void dropsAnythingBelowTheConfidenceFloor() {

            List<Finding> ranked = ranker.rank(List.of(
                    finding("A.java", 1, Severity.CRITICAL, "unsure", 0.5d)));

            assertTrue(ranked.isEmpty());
        }

        @Test
        void collapsesDuplicatesKeepingTheHighestConfidence() {

            List<Finding> deduped = ranker.dedup(List.of(
                    finding("A.java", 1, Severity.HIGH, "Same Title", 0.72d),
                    finding("A.java", 1, Severity.HIGH, "same title", 0.91d)));

            assertEquals(1, deduped.size());
            assertEquals(0.91d, deduped.get(0).confidence(), 0.0001d);
        }

        @Test
        void prefersTheFingerprintAsTheDedupKey() {

            Finding a = finding("A.java", 1, Severity.HIGH, "one wording", 0.8d).withFingerprint("ff00");
            Finding b = finding("A.java", 9, Severity.HIGH, "another wording", 0.9d).withFingerprint("ff00");

            assertEquals(1, ranker.dedup(List.of(a, b)).size());
        }

        private Finding finding(String path, int line, Severity severity, String title, double confidence) {

            return new Finding(path, line, severity, "correctness", title, "e", "f", "s",
                    confidence, null, false, null);
        }
    }

    @Nested
    @DisplayName("Filters")
    class Filters {

        @Test
        void globMatcherAppliesTheDocumentedDefaults() {

            PathGlobMatcher matcher = PathGlobMatcher.compile(AttributeKeys.DEFAULT_EXCLUDED_GLOBS);

            assertTrue(matcher.isExcluded("web/package-lock.json"));
            assertTrue(matcher.isExcluded("web/dist/app.js"));
            assertTrue(matcher.isExcluded("a/b/generated/Thing.java"));
            assertTrue(matcher.isExcluded("ui/icon.svg"));
            assertTrue(matcher.isExcluded("test/__snapshots__/a.snap"));
            assertFalse(matcher.isExcluded("src/main/java/com/example/Order.java"));
        }

        @Test
        void globMatcherRejectsInvalidSyntaxLoudly() {

            assertThrows(IllegalArgumentException.class, () -> PathGlobMatcher.compile("**/[unclosed"));
        }

        @Test
        void emptyGlobListExcludesNothing() {

            assertFalse(PathGlobMatcher.compile("").isExcluded("anything.java"));
            assertFalse(PathGlobMatcher.compile(null).isExcluded("anything.java"));
        }

        @Test
        void emptyAllowlistMeansEveryRepository() {

            RepositoryFilter filter = RepositoryFilter.of("", "");

            assertTrue(filter.isAllowed("global-services"));
            assertTrue(filter.isAllowed("webmono"));
        }

        @Test
        void denylistBeatsAllowlist() {

            RepositoryFilter filter = RepositoryFilter.of("global-services, webmono", "webmono");

            assertTrue(filter.isAllowed("global-services"));
            assertFalse(filter.isAllowed("webmono"));
            assertFalse(filter.isAllowed("something-else"));
        }

        @Test
        void matchingIsCaseInsensitiveAndTrimmed() {

            RepositoryFilter filter = RepositoryFilter.of("  Global-Services ", "");

            assertTrue(filter.isAllowed("global-services"));
        }
    }

    @Nested
    @DisplayName("LanguageDetector")
    class Profiles {

        private final LanguageDetector detector = new LanguageDetector();

        @Test
        void mapsEachDocumentedPatternToItsProfile() {

            assertEquals("Java", detector.detect("src/main/java/A.java").displayName());
            assertEquals("TypeScript / Angular", detector.detect("src/app/a.component.ts").displayName());
            assertEquals("TypeScript / Angular", detector.detect("src/app/a.component.html").displayName());
            assertEquals("JavaScript / Node", detector.detect("server/index.js").displayName());
            assertEquals("Python", detector.detect("tools/run.py").displayName());
            assertEquals("Gradle (Groovy)", detector.detect("build.gradle").displayName());
            assertEquals("Dockerfile", detector.detect("Dockerfile").displayName());
            assertEquals("Dockerfile", detector.detect("docker/Dockerfile.prod").displayName());
            assertEquals("SQL / migrations", detector.detect("db/V3__add_index.sql").displayName());
            assertEquals("YAML / config", detector.detect("deploy/values.yaml").displayName());
            assertEquals("Generic fallback", detector.detect("README.md").displayName());
        }

        @Test
        void everyProfileShipsANonEmptyChecklist() {

            for (var profile : detector.all()) {

                assertFalse(profile.checklist().isBlank(),
                        "profile " + profile.id() + " has no checklist resource");
            }
        }

        @Test
        void distinctProfilesAreReturnedInPrecedenceOrder() {

            var profiles = detector.detectAll(List.of("A.java", "B.java", "c.ts", "d.sql"));

            assertEquals(List.of("Java", "TypeScript / Angular", "SQL / migrations"),
                    profiles.stream().map(p -> p.displayName()).toList());
        }
    }

    @Nested
    @DisplayName("Cost and settings")
    class CostAndSettings {

        @Test
        void unpricedModelCostsNothingAndSaysSo() {

            assertFalse(ModelPricing.UNPRICED.isConfigured());
            assertEquals(0.0d, ModelPricing.UNPRICED.costUsd(new TokenUsage(1000, 1000, 1000, 1000)));
        }

        @Test
        void costIsPerMillionTokensAcrossAllFourBuckets() {

            ModelPricing pricing = new ModelPricing(10.0d, 20.0d, 2.0d, 1.0d);
            TokenUsage usage = new TokenUsage(1_000_000L, 1_000_000L, 1_000_000L, 1_000_000L);

            assertEquals(33.0d, pricing.costUsd(usage), 0.0001d);
            assertTrue(pricing.isConfigured());
        }

        @Test
        void usageAddsUpAcrossCalls() {

            TokenUsage total = new TokenUsage(1, 2, 3, 4).plus(new TokenUsage(10, 20, 30, 40));

            assertEquals(11, total.inputTokens());
            assertEquals(22, total.outputTokens());
            assertEquals(33, total.cacheCreationInputTokens());
            assertEquals(44, total.cacheReadInputTokens());
        }

        @Test
        void settingsCarryTheDocumentedDefaults() {

            ReviewSettings settings = ReviewSettings.from(Map.of());

            assertEquals("syncappinc", settings.workspace());
            assertEquals("claude-opus-5-5", settings.model());
            assertEquals(ReviewMode.DRY_RUN, settings.reviewMode());
            assertEquals(Severity.MEDIUM, settings.minimumSeverity());
            assertEquals(0.7d, settings.minimumConfidence(), 0.0001d);
            assertEquals(10, settings.maxFindingsPerPr());
            assertEquals(3000, settings.maxDiffLines());
            assertFalse(settings.budgetEnforced());
        }

        @Test
        void sonnetSelectsItsOwnRateCard() {

            ReviewSettings settings = ReviewSettings.from(Map.of(
                    AttributeKeys.MODEL, "claude-sonnet-5-5",
                    AttributeKeys.SONNET_INPUT_RATE, 3.0d,
                    AttributeKeys.OPUS_INPUT_RATE, 15.0d));

            assertEquals(3.0d, settings.pricingForModel().inputPerMTok(), 0.0001d);
        }

        @Test
        void validationReportsEveryProblemAtOnce() {

            IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                    () -> SettingsValidator.validate(Map.of(
                            AttributeKeys.MINIMUM_CONFIDENCE, 4.2d,
                            AttributeKeys.EXCLUDED_PATH_GLOBS, "**/[bad")));

            String message = failure.getMessage();
            assertTrue(message.contains(AttributeKeys.WORKSPACE), "missing required field reported");
            assertTrue(message.contains(AttributeKeys.ANTHROPIC_API_KEY));
            assertTrue(message.contains("must be between 0.0 and 1.0"), "range reported");
            assertTrue(message.contains("Invalid path glob"), "glob syntax reported");
        }

        @Test
        void aFullyConfiguredSetPassesValidation() {

            SettingsValidator.validate(Map.of(
                    AttributeKeys.WORKSPACE, "syncappinc",
                    AttributeKeys.WEBHOOK_SECRET, "s",
                    AttributeKeys.ANTHROPIC_API_KEY, "k",
                    AttributeKeys.MODEL, "claude-opus-5-5",
                    AttributeKeys.REVIEW_MODE, "DRY_RUN",
                    AttributeKeys.MINIMUM_CONFIDENCE, 0.7d,
                    AttributeKeys.MAX_FINDINGS, 10.0d,
                    AttributeKeys.MAX_DIFF_LINES, 3000.0d,
                    AttributeKeys.EXCLUDED_PATH_GLOBS, AttributeKeys.DEFAULT_EXCLUDED_GLOBS));
        }

        @Test
        void reviewModeControlsWhatMayBePublished() {

            assertFalse(ReviewMode.DRY_RUN.postsComments());
            assertTrue(ReviewMode.COMMENT.postsComments());
            assertFalse(ReviewMode.COMMENT.publishesInsights());
            assertTrue(ReviewMode.COMMENT_AND_INSIGHTS.publishesInsights());
            assertEquals(ReviewMode.DRY_RUN, ReviewMode.parse("nonsense"),
                    "an unrecognised mode must fail safe to DRY_RUN");
        }
    }
}
