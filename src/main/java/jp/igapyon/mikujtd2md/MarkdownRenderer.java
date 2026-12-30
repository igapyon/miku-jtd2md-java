package jp.igapyon.mikujtd2md;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class MarkdownRenderer {
    // Match ECMAScript whitespace, including ideographic space and the byte order mark.
    private static final String SPACE = "[\\s\\p{Z}\\uFEFF]";
    private static final Pattern BLANK = Pattern.compile(SPACE + "*");
    private static final Pattern BLOCK_START = Pattern.compile(
            "^(" + SPACE + "*)(#{1,6}|>|[-+*]|\\d+[.)])(" + SPACE + ")");
    private static final Pattern INLINE = Pattern.compile("(\u0003</?(?:strong|em|ins|del)>\u0004|\u0005[^\u0006]*\u0006)");

    private MarkdownRenderer() {}

    static String renderMarkdown(int[] words, int[] styles) {
        return renderMarkdown(words, styles, Collections.emptyMap());
    }

    static String renderMarkdown(int[] words, int[] styles, Map<Integer, String> notes) {
        return renderMarkdown(words, styles, notes, Collections.emptyMap(), Collections.emptySet());
    }

    static String renderMarkdown(int[] words, int[] styles, Map<Integer, String> notes,
            Map<Long, String> imagePaths, Set<Integer> figureLines) {
        return render(words, styles, notes, imagePaths, figureLines, null, null, true);
    }

    static String renderMarkdown(int[] words, int[] styles, Map<Integer, String> notes,
            Map<Long, String> imagePaths, Set<Integer> figureLines, TextBoxes.Result boxes, List<String> warnings) {
        return render(words, styles, notes, imagePaths, figureLines, boxes, warnings, true);
    }

    static String renderPlainText(int[] words) {
        return render(words, null, Collections.emptyMap(), Collections.emptyMap(),
                Collections.emptySet(), null, null, false);
    }

    private static String render(int[] words, int[] styles, Map<Integer, String> notes,
            Map<Long, String> imagePaths, Set<Integer> figureLines, TextBoxes.Result boxes,
            List<String> warnings, boolean markdown) {
        Map<Integer, String> usedNotes = new LinkedHashMap<>();
        StringBuilder out = new StringBuilder();
        String prefix = "";
        boolean hidden = false;
        boolean linkPending = false;
        boolean recovered = false;
        boolean unrendered = false;
        int standalone = -1;
        List<String> tags = Collections.emptyList();
        for (int i = 0; i < words.length; i++) {
            int c = words[i];
            if (c == 0x1c) {
                int length = i + 2 < words.length ? words[i + 2] : 0;
                TextRecords.CommentReference comment = notes.isEmpty() ? null
                        : TextRecords.readCommentReference(words, i);
                String note = comment == null ? null : notes.get(comment.id);
                if (note != null) {
                    tags = closeStyles(out, tags);
                    usedNotes.put(comment.id, note);
                    out.append("\u0005[^comment-").append(comment.id + 1).append("]\u0006");
                    i = comment.end - 1;
                    continue;
                }
                if (boxes != null && boxes.offset == i) {
                    tags = closeStyles(out, tags);
                    String table = boxes.table;
                    int end = table.length();
                    while (end > 0 && table.charAt(end - 1) == '\n') end--;
                    out.append("\n\u0005").append(table.substring(0, end).replace('\n', '\u0007'))
                            .append("\u0006\n");
                } else if (figureLines.contains(i)) {
                    tags = closeStyles(out, tags);
                    if (out.length() >= 3 && out.substring(out.length() - 3).equals("───")) out.append('　');
                    out.append("───");
                } else if (EmbeddedReference.matches(words, i)) {
                    String path = imagePaths.get((long) words[i + 8]);
                    if (path != null && !path.isEmpty()) {
                        tags = closeStyles(out, tags);
                        out.append("\u0005![](").append(path).append(")\u0006");
                    }
                }
                if (markdown && !hidden) {
                    TextRecords.Ruby ruby = TextRecords.readRuby(words, i);
                    if (ruby != null) {
                        appendPrefix(out, prefix);
                        prefix = "";
                        tags = closeStyles(out, tags);
                        out.append('\u0005').append("<ruby>").append(escapeRuby(ruby.base))
                                .append("<rt>").append(escapeRuby(ruby.reading)).append("</rt></ruby>").append('\u0006');
                        i = ruby.end - 1;
                        continue;
                    }
                }
                if (markdown && Hyperlink.isStart(words, i)) linkPending = true;
                if (linkPending) {
                    Hyperlink link = Hyperlink.read(words, i);
                    if (link != null) {
                        appendPrefix(out, prefix);
                        prefix = "";
                        tags = closeStyles(out, tags);
                        out.append('\u0005').append(link.markdown()).append('\u0006');
                        i = link.end - 1;
                        linkPending = false;
                        continue;
                    }
                }
                Boolean visibility = TextRecords.readVisibilityChange(words, i);
                if (visibility != null) {
                    hidden = visibility;
                } else {
                    if (length == 0 || length > words.length - i || words[i + length - 1] != 0x1f) {
                        if (!RuledTable.isRecoverableRuledCell(words, i)) {
                            throw new IllegalArgumentException("Unsupported or malformed text record");
                        }
                        recovered = true;
                        unrendered = true;
                        i += length - 1;
                        continue;
                    }
                    if (markdown && RuledTable.isRuledParagraph(words, i)) {
                        RuledTable.Result table = RuledTable.readGrid(words, i);
                        if (table != null) {
                            recovered |= table.recovered;
                            tags = closeStyles(out, tags);
                            out.append("\n\u0005").append(table.markdown.replace('\n', '\u0007'))
                                    .append("\u0006\n");
                            i = table.end - 1;
                            continue;
                        }
                    }
                    if (markdown && RuledTable.isRuledCell(words, i) && i != standalone
                            && !RuledTable.isEmptyRuledBoundary(words, i)) unrendered = true;
                    if (markdown && words[i + 1] == 0x10) {
                        standalone = RuledTable.standaloneLine(words, i, true);
                        linkPending = false;
                        prefix = paragraphPrefix(TextRecords.readParagraphAttributes(words, i, i + length - 4));
                    }
                }
                i += length - 1;
                continue;
            }
            if (TextRecords.isTextFieldEnd(words, i)) {
                hidden = false;
                i += 4;
                continue;
            }
            if (hidden) continue;
            if (c == 10 || c == 14 || c == 12) {
                tags = closeStyles(out, tags);
                out.append(markdown ? (char) c : '\n');
                prefix = "";
            } else if (c == 9) {
                out.append('\t');
            } else if (c >= 32) {
                appendPrefix(out, prefix);
                prefix = "";
                List<String> next = styleTags(styles == null || i >= styles.length ? 0 : styles[i]);
                if (!next.equals(tags)) {
                    closeStyles(out, tags);
                    for (String tag : next) out.append('\u0003').append('<').append(tag).append(">\u0004");
                    tags = next;
                }
                out.append((char) c);
            }
        }
        closeStyles(out, tags);
        if (!markdown) return out.toString().replace("\r", "").replaceFirst("\n+\\z", "") + "\n";
        if (warnings != null && recovered) {
            warnings.add("Recovered text after a ruled cell with a damaged closing marker; check against the source.");
        }
        if (warnings != null && unrendered) {
            warnings.add("Some ruled table cells were emitted as text; check table structure and reading order.");
        }
        return renderBlocks(out.toString(), usedNotes);
    }

    private static String paragraphPrefix(TextRecords.ParagraphAttributes record) {
        if (record.listType >= 0 && record.listType <= 2 && record.level > 0 && record.level <= 10) {
            return String.join("", Collections.nCopies(record.level - 1, "    "))
                    + (record.listType == 1 ? "1. " : "- ");
        }
        return record.style >= 1 && record.style <= 6
                ? String.join("", Collections.nCopies(record.style, "#")) + " " : "";
    }

    private static void appendPrefix(StringBuilder out, String prefix) {
        if (!prefix.isEmpty()) out.append('\u0001').append(prefix).append('\u0002');
    }

    private static List<String> styleTags(int flags) {
        if ((flags & 0x80000000) == 0) return Collections.emptyList();
        List<String> tags = new ArrayList<>(4);
        int bold = (flags >>> 26) & 3;
        int italic = (flags >>> 28) & 3;
        if (bold == 1 || bold == 2) tags.add("strong");
        if (italic == 1 || italic == 2) tags.add("em");
        if ((flags & 0x10) != 0) tags.add("ins");
        if ((flags & 0x40) != 0) tags.add("del");
        return tags;
    }

    private static List<String> closeStyles(StringBuilder out, List<String> tags) {
        for (int i = tags.size() - 1; i >= 0; i--) {
            out.append("\u0003</").append(tags.get(i)).append(">\u0004");
        }
        return Collections.emptyList();
    }

    private static String escapeRuby(String text) {
        StringBuilder escaped = new StringBuilder();
        for (char c : text.toCharArray()) {
            if ("&<>`*_~".indexOf(c) >= 0) escaped.append("&#").append((int) c).append(';');
            else escaped.append(c);
        }
        return escaped.toString();
    }

    private static String renderBlocks(String value, Map<Integer, String> usedNotes) {
        List<String> lines = new ArrayList<>();
        boolean previousList = false;
        for (String line : value.replace("\r", "").split("\n", -1)) {
            int end = line.startsWith("\u0001") ? line.indexOf('\u0002') : -1;
            String prefix = end < 0 ? "" : line.substring(1, end);
            String body = renderBlockBody(line.substring(end + 1));
            boolean list = prefix.endsWith("- ") || prefix.endsWith("1. ");
            if (!BLANK.matcher(body).matches()) {
                if (!lines.isEmpty() && !(previousList && list)) lines.add("");
                lines.add(prefix + body.replace("<strong>", "**").replace("</strong>", "**")
                        .replace("<em>", "*").replace("</em>", "*")
                        .replace("<del>", "~~").replace("</del>", "~~"));
                previousList = list;
            }
        }
        if (!usedNotes.isEmpty()) {
            lines.add("");
            for (Map.Entry<Integer, String> note : usedNotes.entrySet()) {
                String text = MarkdownText.escape(note.getValue()).replace("\n", "\n    ");
                lines.add("[^comment-" + (note.getKey() + 1) + "]: " + text);
            }
        }
        return String.join("\n", lines).replace('\u0007', '\n') + "\n";
    }

    private static String renderBlockBody(String value) {
        List<String> segments = new ArrayList<>();
        for (String segment : value.split("[\f\u000e]", -1)) {
            StringBuilder body = new StringBuilder();
            java.util.regex.Matcher matcher = INLINE.matcher(segment);
            int cursor = 0;
            while (matcher.find()) {
                body.append(MarkdownText.escape(segment.substring(cursor, matcher.start())));
                body.append(segment, matcher.start() + 1, matcher.end() - 1);
                cursor = matcher.end();
            }
            body.append(MarkdownText.escape(segment.substring(cursor)));
            segments.add(BLOCK_START.matcher(body).replaceFirst("$1\\\\$2$3"));
        }
        return String.join("\n", segments);
    }
}
