package jp.igapyon.mikujtd2md;

final class TextRecords {
    private static final int[] COMMENT_MARKER = {
        0x1c, 1, 7, 0, 0, 1, 0x1d, 0x203b, 0x1e, 5, 0, 1, 0x1f
    };

    private TextRecords() {}

    private static int word(int[] words, int index) {
        return index >= 0 && index < words.length ? words[index] : -1;
    }

    static final class Ruby {
        final String base;
        final String reading;
        final int end;

        Ruby(String base, String reading, int end) {
            this.base = base;
            this.reading = reading;
            this.end = end;
        }
    }

    static Ruby readRuby(int[] words, int offset) {
        if (word(words, offset + 1) != 0 || word(words, offset + 2) != 12
                || word(words, offset + 4) != 5 || word(words, offset + 6) != 0x205
                || word(words, offset + 11) != 0x1f) return null;
        int cursor = offset + 12;
        String[] fields = new String[2];
        for (int kind = 0; kind < fields.length; kind++) {
            int selector = kind == 0 ? 3 : 0x82;
            if (word(words, cursor) != 0x1c || word(words, cursor + 1) != 1
                    || word(words, cursor + 2) != 7 || word(words, cursor + 4) != kind
                    || word(words, cursor + 5) != selector || word(words, cursor + 6) != 0x1d) {
                return null;
            }
            int end = cursor + 7;
            StringBuilder text = new StringBuilder();
            while (word(words, end) >= 0x20) text.append((char) words[end++]);
            if (text.length() == 0 || !isTextFieldEnd(words, end)) return null;
            fields[kind] = text.toString();
            cursor = end + 5;
        }
        return new Ruby(fields[0], fields[1], cursor);
    }

    static final class ParagraphAttributes {
        final int style;
        final int listType;
        final int level;

        ParagraphAttributes(int style, int listType, int level) {
            this.style = style;
            this.listType = listType;
            this.level = level;
        }
    }

    static ParagraphAttributes readParagraphAttributes(int[] words, int offset, int end) {
        int style = -1;
        int listType = -1;
        int level = 0;
        for (int p = offset + 4; p + 1 < end;) {
            int tag = words[p];
            int count = words[p + 1];
            if (tag == 0xffff || p + 2 + count > end) break;
            if (tag == 0 && count == 1) style = words[p + 2];
            if (tag == 0x50 && count == 2) level = words[p + 2];
            if (tag == 0xa3 && count == 2) listType = words[p + 2];
            p += 2 + count;
        }
        return new ParagraphAttributes(style, listType, level);
    }

    static final class CommentReference {
        final int id;
        final int end;

        CommentReference(int id, int end) {
            this.id = id;
            this.end = end;
        }
    }

    static CommentReference readCommentReference(int[] words, int offset) {
        if (word(words, offset + 1) != 0 || word(words, offset + 2) != 13
                || word(words, offset + 4) != 0x19 || word(words, offset + 6) != 0x107
                || word(words, offset + 7) != 0x51 || word(words, offset + 12) != 0x1f) {
            return null;
        }
        int marker = offset + 13;
        for (int i = 0; i < COMMENT_MARKER.length; i++) {
            if (word(words, marker + i) != COMMENT_MARKER[i]) return null;
        }
        return new CommentReference(words[offset + 8], marker + COMMENT_MARKER.length);
    }

    static Boolean readVisibilityChange(int[] words, int offset) {
        if (word(words, offset + 1) != 1 || word(words, offset + 2) != 7
                || word(words, offset + 6) != 0x1d) return null;
        return word(words, offset + 4) == 1;
    }

    static boolean isTextFieldEnd(int[] words, int offset) {
        return word(words, offset) == 0x1e && word(words, offset + 1) == 5
                && word(words, offset + 4) == 0x1f;
    }
}
