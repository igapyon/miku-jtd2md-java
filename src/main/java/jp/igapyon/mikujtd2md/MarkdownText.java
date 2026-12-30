package jp.igapyon.mikujtd2md;

final class MarkdownText {
    private MarkdownText() {}

    static String escape(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if ("\\`*_[]<>".indexOf(c) >= 0) result.append('\\');
            result.append(c);
        }
        return result.toString();
    }
}
