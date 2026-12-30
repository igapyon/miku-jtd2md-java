package jp.igapyon.mikujtd2md;

final class EmbeddedReference {
    private EmbeddedReference() {}

    static boolean matches(int[] words, int i) {
        return i <= words.length - 14 && words[i] == 0x1c && words[i + 1] == 0
                && words[i + 2] == 14 && words[i + 4] == 0x30 && words[i + 5] == 0xffff
                && words[i + 6] == 0x507 && words[i + 7] == 0x12 && words[i + 13] == 0x1f;
    }

    static int findOnly(int[] words) {
        int offset = -1;
        for (int i = 0; i < words.length; i++) {
            if (!matches(words, i)) continue;
            if (offset >= 0) return -1;
            offset = i;
        }
        return offset;
    }
}
