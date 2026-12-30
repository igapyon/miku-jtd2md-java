package jp.igapyon.mikujtd2md;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class MarkdownTable {
    private MarkdownTable() {}

    static String escapeCell(String text) {
        String encoded = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        StringBuilder result = new StringBuilder();
        for (char c : encoded.toCharArray()) {
            if (c == '\n') {
                result.append("<br>");
            } else {
                if ("\\|`*_[]~".indexOf(c) >= 0) result.append('\\');
                result.append(c);
            }
        }
        return result.toString();
    }

    static String render(List<? extends List<String>> rows, int columns) {
        List<String> lines = new ArrayList<>();
        for (List<String> row : rows) {
            List<String> cells = new ArrayList<>(row.size());
            for (String cell : row) cells.add(cell == null ? "" : cell);
            lines.add("| " + String.join(" | ", cells) + " |");
        }
        lines.add(Math.min(1, lines.size()), "| "
                + String.join(" | ", Collections.nCopies(columns, "---")) + " |");
        return String.join("\n", lines);
    }
}
