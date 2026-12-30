package jp.igapyon.mikujtd2md;

import java.nio.charset.StandardCharsets;

final class Hyperlink {
    private static final String URI_SAFE = "-_.!~*';/?:@&=+$,#";
    private static final String HEX = "0123456789ABCDEF";

    final String label;
    final String target;
    final int end;

    private Hyperlink(String label, String target, int end) {
        this.label = label;
        this.target = target;
        this.end = end;
    }

    static boolean isStart(int[] words, int offset) {
        return offset + 6 < words.length && words[offset + 1] == 0
                && words[offset + 2] == 12 && words[offset + 4] == 0x48 && words[offset + 6] == 0x325;
    }

    static Hyperlink read(int[] words, int start) {
        if (start + 5 >= words.length || words[start + 1] != 1 || words[start + 2] != 7
                || words[start + 4] != 0 || words[start + 5] != 1) return null;
        String[] fields = new String[3];
        int cursor = start;
        for (int type = 0; type < fields.length; type++) {
            if (cursor + 6 >= words.length || words[cursor] != 0x1c || words[cursor + 1] != 1
                    || words[cursor + 2] != 7 || words[cursor + 4] != type) return null;
            StringBuilder text = new StringBuilder();
            int end = cursor + 7;
            while (end < words.length && words[end] >= 0x20) text.append((char) words[end++]);
            if (!TextRecords.isTextFieldEnd(words, end)) return null;
            fields[type] = text.toString();
            cursor = end + 5;
        }
        return new Hyperlink(fields[0], fields[1], cursor);
    }

    String markdown() {
        String escaped = MarkdownText.escape(label);
        if (!target.regionMatches(true, 0, "https://", 0, 8)
                && !target.regionMatches(true, 0, "http://", 0, 7)) return escaped;
        StringBuilder uri = new StringBuilder();
        for (byte raw : target.getBytes(StandardCharsets.UTF_8)) {
            int b = raw & 255;
            if ((b >= 'a' && b <= 'z') || (b >= 'A' && b <= 'Z')
                    || (b >= '0' && b <= '9') || URI_SAFE.indexOf(b) >= 0) {
                uri.append((char) b);
            } else {
                uri.append('%').append(HEX.charAt(b >>> 4)).append(HEX.charAt(b & 15));
            }
        }
        return "[" + escaped + "](" + uri + ")";
    }
}
