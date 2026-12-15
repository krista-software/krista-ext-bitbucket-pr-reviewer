package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.testsupport.Fixtures;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link DiffParser} against real unified diffs.
 *
 * The new-side line numbers are the whole reason this class exists: if they drift, every inline
 * comment lands on the wrong line, so they are asserted exactly rather than approximately.
 */
class DiffParserTest {

    private final DiffParser parser = new DiffParser();

    @Test
    @DisplayName("A multi-hunk file resolves exact new-side line numbers for every added line")
    void multiHunkNewSideLineNumbers() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));
        FileDiff retryPolicy = find(files, "src/main/java/com/example/RetryPolicy.java");

        assertEquals(ChangeKind.MODIFIED, retryPolicy.kind());
        assertEquals(2, retryPolicy.hunks().size());

        // Hunk 1 starts at new line 10: two context lines (10, 11), a blank (12) then the additions.
        Set<Integer> commentable = retryPolicy.commentableLines();
        assertTrue(commentable.contains(13), "the added baseDelayMillis field is new line 13");
        assertTrue(commentable.contains(15), "the new constructor signature is new line 15");

        // Hunk 2 starts at new line 42 with three context lines, so its five additions begin at 45.
        assertTrue(commentable.contains(45), "delayFor() opens at new line 45");

        assertEquals(Set.of(13, 14, 15, 45, 46, 47, 48, 49), commentable,
                "exactly the added lines, blank added lines included");
        assertFalse(commentable.contains(10), "a context line is never commentable");
        assertFalse(commentable.contains(16), "the context line after the first hunk's additions is not");
        assertFalse(commentable.contains(50), "the context line after the second hunk's additions is not");
    }

    @Test
    @DisplayName("Context and removed lines keep the old and new cursors independent")
    void cursorsAdvanceIndependently() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));
        Hunk first = find(files, "src/main/java/com/example/RetryPolicy.java").hunks().get(0);

        DiffLine removed = first.lines().stream().filter(DiffLine::removed).findFirst().orElseThrow();
        assertEquals(-1, removed.newLine(), "a removed line has no new-side line number");
        assertTrue(removed.oldLine() > 0, "but it does have an old-side one");

        DiffLine added = first.lines().stream().filter(DiffLine::added).findFirst().orElseThrow();
        assertTrue(added.newLine() > 0);
        assertEquals(-1, added.oldLine(), "an added line has no old-side line number");
    }

    @Test
    @DisplayName("'\\ No newline at end of file' consumes no line number")
    void noNewlineMarkerIsNotCounted() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));
        FileDiff notes = find(files, "docs/notes.md");

        assertEquals(1, notes.hunks().size());
        List<DiffLine> lines = notes.hunks().get(0).lines();
        assertTrue(lines.stream().noneMatch(line -> line.content().startsWith("\\")),
                "the marker must not become a diff line");
        assertEquals(Set.of(3), notes.commentableLines(),
                "the single added line is new line 3 despite the trailing marker");
    }

    @Test
    @DisplayName("A rename with a content change reports both paths and stays reviewable")
    void renameWithContentChange() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));
        FileDiff renamed = find(files, "src/main/java/com/example/NewName.java");

        assertEquals(ChangeKind.RENAMED, renamed.kind());
        assertEquals("src/main/java/com/example/OldName.java", renamed.oldPath());
        assertEquals("src/main/java/com/example/NewName.java", renamed.newPath());
        assertEquals("src/main/java/com/example/NewName.java", renamed.path(),
                "comments anchor to the new path");
        assertTrue(renamed.reviewable());
        assertEquals(Set.of(3), renamed.commentableLines());
    }

    @Test
    @DisplayName("A mode-only change produces no hunks and is not reviewable")
    void modeOnlyChangeIsNotReviewable() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));
        FileDiff script = find(files, "scripts/deploy.sh");

        assertEquals(ChangeKind.MODE_CHANGED, script.kind());
        assertTrue(script.hunks().isEmpty());
        assertFalse(script.reviewable(), "there is no new content to review");
    }

    @Test
    @DisplayName("Binary files and deletions are parsed but excluded from review")
    void binaryAndDeletedFilesAreNotReviewable() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));

        FileDiff binary = find(files, "src/main/resources/logo.png");
        assertEquals(ChangeKind.BINARY, binary.kind());
        assertFalse(binary.reviewable());

        FileDiff deleted = find(files, "src/main/java/com/example/Removed.java");
        assertEquals(ChangeKind.DELETED, deleted.kind());
        assertFalse(deleted.reviewable());
    }

    @Test
    @DisplayName("Every file in the fixture is accounted for")
    void allFilesParsed() {

        List<FileDiff> files = parser.parse(Fixtures.load("multi-hunk.diff"));

        assertEquals(6, files.size(), "the fixture has six file entries");
    }

    @Test
    @DisplayName("A simple single-hunk addition maps to the right lines")
    void singleHunkAddition() {

        List<FileDiff> files = parser.parse(Fixtures.load("simple-java.diff"));

        assertEquals(1, files.size());
        FileDiff orderService = files.get(0);
        assertEquals("src/main/java/com/example/OrderService.java", orderService.path());
        assertEquals(Set.of(21, 22, 23, 24, 25), orderService.commentableLines());
        assertEquals(5, orderService.addedLineCount());
    }

    @Test
    @DisplayName("Empty and null input yield no files rather than an exception")
    void emptyInputIsSafe() {

        assertTrue(parser.parse(null).isEmpty());
        assertTrue(parser.parse("").isEmpty());
        assertTrue(parser.parse("   \n  ").isEmpty());
    }

    @Test
    @DisplayName("A hunk round-trips back to unified-diff text")
    void hunkRendersBackToUnifiedText() {

        FileDiff file = parser.parse(Fixtures.load("simple-java.diff")).get(0);
        String rendered = file.hunks().get(0).toUnifiedText();

        assertTrue(rendered.startsWith("@@ -18,6 +18,11 @@"));
        assertTrue(rendered.contains("+    public BigDecimal totalFor(String customerId) {"));
        assertTrue(rendered.contains("     public void cancel(String id) {"));
    }

    private FileDiff find(List<FileDiff> files, String path) {

        Optional<FileDiff> match = files.stream().filter(file -> path.equals(file.path())).findFirst();
        return match.orElseThrow(() -> new AssertionError("no FileDiff for " + path + " in "
                + files.stream().map(FileDiff::path).toList()));
    }
}
