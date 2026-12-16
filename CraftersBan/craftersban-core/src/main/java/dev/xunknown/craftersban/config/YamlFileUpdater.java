package dev.xunknown.craftersban.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Non-destructive, comment-preserving YAML key merger.
 *
 * <p>Appends missing keys and sections from a bundled resource default into an existing
 * user YAML file on disk without rewriting existing entries, stripping comments, or altering
 * custom user formatting.</p>
 */
public final class YamlFileUpdater {

    private YamlFileUpdater() {
    }

    public static final class UpdateResult {
        private final List<String> addedKeys;
        private final boolean versionUpdated;

        private UpdateResult(List<String> addedKeys, boolean versionUpdated) {
            this.addedKeys = addedKeys;
            this.versionUpdated = versionUpdated;
        }

        public List<String> addedKeys() {
            return addedKeys;
        }

        public boolean versionUpdated() {
            return versionUpdated;
        }

        public boolean modified() {
            return !addedKeys.isEmpty() || versionUpdated;
        }
    }

    private static final class Entry {
        final String path;
        final String parentPath;
        final int indent;
        final int commentStart;
        final int keyLine;
        int endLine;

        Entry(String path, String parentPath, int indent, int commentStart, int keyLine) {
            this.path = path;
            this.parentPath = parentPath;
            this.indent = indent;
            this.commentStart = commentStart;
            this.keyLine = keyLine;
            this.endLine = keyLine;
        }
    }

    public static UpdateResult mergeMissingKeys(
            Path targetFile,
            InputStream defaultStream,
            Set<String> dynamicMapSections,
            Integer targetVersion) throws IOException {
        if (targetFile == null || !Files.exists(targetFile) || defaultStream == null) {
            return new UpdateResult(List.of(), false);
        }

        String rawDisk = Files.readString(targetFile, StandardCharsets.UTF_8);
        String lineSep = rawDisk.contains("\r\n") ? "\r\n" : "\n";
        List<String> diskLines = splitLines(rawDisk);
        List<String> defLines = readLines(defaultStream);

        List<Entry> defEntries = parseEntries(defLines);
        List<Entry> diskEntries = parseEntries(diskLines);
        Set<String> presentPaths = collectPaths(diskEntries);
        Set<String> insertedPrefixes = new HashSet<>();
        List<String> addedKeys = new ArrayList<>();
        Set<String> dynamic = dynamicMapSections != null ? dynamicMapSections : Set.of();

        for (Entry def : defEntries) {
            if (presentPaths.contains(def.path)) {
                continue;
            }
            if (hasPrefix(def.path, insertedPrefixes)) {
                continue;
            }
            if (isDynamicChild(def.path, presentPaths, dynamic)) {
                continue;
            }

            if (def.parentPath.isEmpty()) {
                if (!diskLines.isEmpty() && !diskLines.get(diskLines.size() - 1).trim().isEmpty()) {
                    diskLines.add("");
                }
                for (int i = def.commentStart; i <= def.endLine; i++) {
                    diskLines.add(defLines.get(i));
                }
                insertedPrefixes.add(def.path);
                addedKeys.add(def.path);
                diskEntries = parseEntries(diskLines);
                presentPaths = collectPaths(diskEntries);
                continue;
            }

            Entry parent = findEntry(diskEntries, def.parentPath);
            if (parent == null) {
                continue;
            }

            String parentLine = diskLines.get(parent.keyLine);
            if (parentLine.trim().endsWith(": {}")) {
                diskLines.set(parent.keyLine, parentLine.substring(0, parentLine.lastIndexOf("{}")).replaceAll("\\s+$", ""));
            }

            int childIndent = detectChildIndent(diskEntries, parent);
            int indentDelta = childIndent - def.indent;
            List<String> snippet = new ArrayList<>();
            for (int i = def.commentStart; i <= def.endLine; i++) {
                snippet.add(reindent(defLines.get(i), indentDelta));
            }

            int insertAt = Math.min(parent.endLine + 1, diskLines.size());
            diskLines.addAll(insertAt, snippet);

            insertedPrefixes.add(def.path);
            addedKeys.add(def.path);
            diskEntries = parseEntries(diskLines);
            presentPaths = collectPaths(diskEntries);
        }

        boolean versionUpdated = false;
        if (targetVersion != null) {
            Entry versionEntry = findEntry(diskEntries, "config-version");
            if (versionEntry != null) {
                int currentVer = parseIntScalar(diskLines.get(versionEntry.keyLine));
                if (currentVer < targetVersion) {
                    String prefix = " ".repeat(Math.max(0, versionEntry.indent));
                    diskLines.set(versionEntry.keyLine, prefix + "config-version: " + targetVersion);
                    versionUpdated = true;
                }
            }
        }

        if (!addedKeys.isEmpty() || versionUpdated) {
            String output = String.join(lineSep, diskLines);
            if (rawDisk.endsWith("\n") && !output.endsWith("\n")) {
                output += lineSep;
            }
            Files.writeString(targetFile, output, StandardCharsets.UTF_8);
        }

        return new UpdateResult(addedKeys, versionUpdated);
    }

    private static boolean hasPrefix(String path, Set<String> prefixes) {
        for (String p : prefixes) {
            if (path.equals(p) || path.startsWith(p + ".")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isDynamicChild(String path, Set<String> presentPaths, Set<String> dynamic) {
        for (String section : dynamic) {
            if (path.startsWith(section + ".") && presentPaths.contains(section)) {
                return true;
            }
        }
        return false;
    }

    private static Set<String> collectPaths(List<Entry> entries) {
        Set<String> out = new HashSet<>(entries.size() * 2);
        for (Entry e : entries) {
            out.add(e.path);
        }
        return out;
    }

    private static Entry findEntry(List<Entry> entries, String path) {
        for (Entry e : entries) {
            if (e.path.equals(path)) {
                return e;
            }
        }
        return null;
    }

    private static int detectChildIndent(List<Entry> entries, Entry parent) {
        String prefix = parent.path + ".";
        for (Entry e : entries) {
            if (e.path.startsWith(prefix) && e.indent > parent.indent) {
                return e.indent;
            }
        }
        return parent.indent + 2;
    }

    private static String reindent(String line, int delta) {
        if (line.trim().isEmpty() || delta == 0) {
            return line;
        }
        if (delta > 0) {
            return " ".repeat(delta) + line;
        }
        int remove = Math.min(-delta, leadingSpaces(line));
        return line.substring(remove);
    }

    private static int parseIntScalar(String line) {
        int colon = line.indexOf(':');
        if (colon < 0) {
            return 0;
        }
        String rhs = line.substring(colon + 1).trim();
        int hash = rhs.indexOf('#');
        if (hash >= 0) {
            rhs = rhs.substring(0, hash).trim();
        }
        try {
            return Integer.parseInt(rhs);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static List<Entry> parseEntries(List<String> lines) {
        List<Entry> entries = new ArrayList<>();
        Deque<Entry> stack = new ArrayDeque<>();
        int pendingCommentStart = -1;
        boolean inBlockScalar = false;
        int blockScalarIndent = -1;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();

            if (inBlockScalar) {
                if (trimmed.isEmpty()) {
                    continue;
                }
                int indent = leadingSpaces(line);
                if (indent > blockScalarIndent) {
                    extendParents(stack, i);
                    continue;
                }
                inBlockScalar = false;
                blockScalarIndent = -1;
            }

            if (trimmed.isEmpty()) {
                pendingCommentStart = -1;
                continue;
            }

            if (trimmed.startsWith("#")) {
                if (pendingCommentStart < 0) {
                    pendingCommentStart = i;
                }
                continue;
            }

            int indent = leadingSpaces(line);
            if (trimmed.startsWith("-") && (trimmed.length() == 1 || Character.isWhitespace(trimmed.charAt(1)))) {
                while (!stack.isEmpty() && stack.peek().indent > indent) {
                    stack.pop();
                }
                extendParents(stack, i);
                pendingCommentStart = -1;
                continue;
            }

            String key = extractKey(trimmed);
            if (key == null) {
                pendingCommentStart = -1;
                continue;
            }

            while (!stack.isEmpty() && stack.peek().indent >= indent) {
                stack.pop();
            }

            String parentPath = stack.isEmpty() ? "" : stack.peek().path;
            String fullPath = parentPath.isEmpty() ? key : parentPath + "." + key;
            int commentStart = pendingCommentStart >= 0 ? pendingCommentStart : i;
            Entry entry = new Entry(fullPath, parentPath, indent, commentStart, i);
            entries.add(entry);
            stack.push(entry);
            extendParents(stack, i);
            pendingCommentStart = -1;

            if (startsBlockScalar(trimmed)) {
                inBlockScalar = true;
                blockScalarIndent = indent;
            }
        }
        return entries;
    }

    private static void extendParents(Deque<Entry> stack, int lineIndex) {
        for (Entry e : stack) {
            if (lineIndex > e.endLine) {
                e.endLine = lineIndex;
            }
        }
    }

    private static boolean startsBlockScalar(String trimmed) {
        int colonIdx = findKeySeparator(trimmed);
        if (colonIdx < 0) {
            return false;
        }
        String rhs = trimmed.substring(colonIdx + 1).trim();
        return rhs.equals("|") || rhs.equals("|-") || rhs.equals("|+")
                || rhs.equals(">") || rhs.equals(">-") || rhs.equals(">+");
    }

    private static String extractKey(String trimmed) {
        int colonIdx = findKeySeparator(trimmed);
        if (colonIdx <= 0) {
            return null;
        }
        String raw = trimmed.substring(0, colonIdx).trim();
        if (raw.isEmpty()) {
            return null;
        }
        if ((raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2)
                || (raw.startsWith("'") && raw.endsWith("'") && raw.length() >= 2)) {
            return raw.substring(1, raw.length() - 1);
        }
        return raw;
    }

    private static int findKeySeparator(String trimmed) {
        char quote = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (quote != 0) {
                if (c == quote && (i == 0 || trimmed.charAt(i - 1) != '\\')) {
                    quote = 0;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                quote = c;
                continue;
            }
            if (c == ':' && (i + 1 == trimmed.length() || Character.isWhitespace(trimmed.charAt(i + 1)))) {
                return i;
            }
        }
        return -1;
    }

    private static int leadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static List<String> splitLines(String text) {
        String normalized = text.replace("\r\n", "\n");
        String[] arr = normalized.split("\n", -1);
        List<String> list = new ArrayList<>(arr.length);
        int limit = (arr.length > 0 && arr[arr.length - 1].isEmpty()) ? arr.length - 1 : arr.length;
        for (int i = 0; i < limit; i++) {
            list.add(arr[i]);
        }
        return list;
    }

    private static List<String> readLines(InputStream in) throws IOException {
        List<String> list = new ArrayList<>();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                list.add(line);
            }
        }
        return list;
    }
}
