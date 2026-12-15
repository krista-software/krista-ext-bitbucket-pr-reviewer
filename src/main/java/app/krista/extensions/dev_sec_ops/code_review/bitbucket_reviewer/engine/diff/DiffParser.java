package app.krista.extensions.dev_sec_ops.code_review.bitbucket_reviewer.engine.diff;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses a git unified diff into per-file hunks with exact new-side line numbers.
 *
 * The line numbers this produces are the only thing standing between a useful inline comment and a
 * comment attached to the wrong line, so the arithmetic is deliberately explicit rather than clever.
 * Handles multi-hunk files, renames, mode-only changes, binary files, deletions, and the
 * {@code \ No newline at end of file} marker.
 */
public final class DiffParser {

    private static final Pattern DIFF_HEADER = Pattern.compile("^diff --git a/(.+?) b/(.+)$");
    private static final Pattern HUNK_HEADER =
            Pattern.compile("^@@ -(\\d+)(?:,(\\d+))? \\+(\\d+)(?:,(\\d+))? @@ ?(.*)$");

    public List<FileDiff> parse(String unifiedDiff) {

        if (unifiedDiff == null || unifiedDiff.isBlank()) {

            return List.of();
        }
        List<FileDiff> files = new ArrayList<>();
        String[] lines = unifiedDiff.split("\n", -1);
        int index = 0;
        while (index < lines.length) {

            Matcher header = DIFF_HEADER.matcher(lines[index]);
            if (!header.matches()) {

                index++;
                continue;
            }
            FileBlock block = readFileBlock(lines, index, header.group(1), header.group(2));
            files.add(block.fileDiff());
            index = block.nextIndex();
        }
        return files;
    }

    private FileBlock readFileBlock(String[] lines, int startIndex, String aPath, String bPath) {

        String oldPath = aPath;
        String newPath = bPath;
        boolean binary = false;
        boolean deleted = false;
        boolean added = false;
        boolean renamed = false;
        boolean modeChanged = false;
        List<Hunk> hunks = new ArrayList<>();

        int index = startIndex + 1;
        while (index < lines.length && !DIFF_HEADER.matcher(lines[index]).matches()) {

            String line = lines[index];
            if (line.startsWith("GIT binary patch") || line.startsWith("Binary files ")) {

                binary = true;
            }
            else if (line.startsWith("deleted file mode")) {

                deleted = true;
            }
            else if (line.startsWith("new file mode")) {

                added = true;
            }
            else if (line.startsWith("rename from ")) {

                renamed = true;
                oldPath = line.substring("rename from ".length()).trim();
            }
            else if (line.startsWith("rename to ")) {

                renamed = true;
                newPath = line.substring("rename to ".length()).trim();
            }
            else if (line.startsWith("old mode ") || line.startsWith("new mode ")) {

                modeChanged = true;
            }
            else if (line.startsWith("--- ")) {

                oldPath = stripDiffPathPrefix(line.substring(4).trim(), oldPath);
            }
            else if (line.startsWith("+++ ")) {

                newPath = stripDiffPathPrefix(line.substring(4).trim(), newPath);
            }
            else if (HUNK_HEADER.matcher(line).matches()) {

                HunkBlock hunkBlock = readHunk(lines, index);
                hunks.add(hunkBlock.hunk());
                index = hunkBlock.nextIndex();
                continue;
            }
            index++;
        }

        ChangeKind kind = classify(binary, deleted, added, renamed, modeChanged, hunks);
        return new FileBlock(new FileDiff(oldPath, newPath, kind, hunks), index);
    }

    private ChangeKind classify(boolean binary, boolean deleted, boolean added, boolean renamed,
                                boolean modeChanged, List<Hunk> hunks) {

        if (binary) {

            return ChangeKind.BINARY;
        }
        if (deleted) {

            return ChangeKind.DELETED;
        }
        if (added) {

            return ChangeKind.ADDED;
        }
        if (renamed) {

            return ChangeKind.RENAMED;
        }
        if (modeChanged && hunks.isEmpty()) {

            return ChangeKind.MODE_CHANGED;
        }
        return ChangeKind.MODIFIED;
    }

    /** {@code --- a/src/Foo.java} -> {@code src/Foo.java}; {@code /dev/null} keeps the git-header path. */
    private String stripDiffPathPrefix(String raw, String fallback) {

        if ("/dev/null".equals(raw)) {

            return fallback;
        }
        String path = raw;
        int tab = path.indexOf('\t');
        if (tab >= 0) {

            path = path.substring(0, tab);
        }
        if (path.startsWith("a/") || path.startsWith("b/")) {

            return path.substring(2);
        }
        return path;
    }

    private HunkBlock readHunk(String[] lines, int headerIndex) {

        Matcher matcher = HUNK_HEADER.matcher(lines[headerIndex]);
        if (!matcher.matches()) {

            throw new IllegalStateException("readHunk called on a non-hunk line: " + lines[headerIndex]);
        }
        int oldStart = Integer.parseInt(matcher.group(1));
        int oldCount = matcher.group(2) == null ? 1 : Integer.parseInt(matcher.group(2));
        int newStart = Integer.parseInt(matcher.group(3));
        int newCount = matcher.group(4) == null ? 1 : Integer.parseInt(matcher.group(4));
        String heading = matcher.group(5);

        List<DiffLine> diffLines = new ArrayList<>();
        int oldCursor = oldStart;
        int newCursor = newStart;
        int index = headerIndex + 1;

        while (index < lines.length) {

            String line = lines[index];
            if (line.startsWith("@@ ") || DIFF_HEADER.matcher(line).matches()) {

                break;
            }
            if (line.startsWith("\\")) {

                // "\ No newline at end of file" annotates the previous line; it consumes no line number.
                index++;
                continue;
            }
            if (line.isEmpty()) {

                // A trailing empty element from the split, or a zero-width context line at EOF.
                if (index == lines.length - 1) {

                    break;
                }
                diffLines.add(new DiffLine(newCursor++, oldCursor++, false, false, ""));
                index++;
                continue;
            }
            char marker = line.charAt(0);
            String content = line.substring(1);
            switch (marker) {

                case '+' -> {

                    diffLines.add(new DiffLine(newCursor++, -1, true, false, content));
                }
                case '-' -> {

                    diffLines.add(new DiffLine(-1, oldCursor++, false, true, content));
                }
                case ' ' -> {

                    diffLines.add(new DiffLine(newCursor++, oldCursor++, false, false, content));
                }
                default -> {

                    // Anything else ends the hunk body (e.g. a trailing "-- " signature block).
                    return new HunkBlock(new Hunk(oldStart, oldCount, newStart, newCount, heading, diffLines), index);
                }
            }
            index++;
        }
        return new HunkBlock(new Hunk(oldStart, oldCount, newStart, newCount, heading, diffLines), index);
    }

    private record FileBlock(FileDiff fileDiff, int nextIndex) { }

    private record HunkBlock(Hunk hunk, int nextIndex) { }
}
