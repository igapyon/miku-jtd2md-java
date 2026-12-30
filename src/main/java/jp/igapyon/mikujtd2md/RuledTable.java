package jp.igapyon.mikujtd2md;

import java.util.ArrayList;
import java.util.List;
import java.util.SortedSet;
import java.util.TreeSet;

final class RuledTable {
    static final class Result {
        final int end;
        final String markdown;
        final boolean recovered;

        Result(int end, String markdown, boolean recovered) {
            this.end = end;
            this.markdown = markdown;
            this.recovered = recovered;
        }
    }

    private static final class Cell {
        final int left;
        final int right;
        final StringBuilder text;

        Cell(int left, int right, StringBuilder text) {
            this.left = left;
            this.right = right;
            this.text = text;
        }
    }

    static Result readGrid(int[] words, int start) {
        int tag = extendedGeometryOffset(words, start);
        int length = word(words, tag + 1);
        boolean prefixed = word(words, start + 4) == 2 && word(words, start + 5) == 3
                && word(words, start + 7) == 76;
        if (!prefixed && (matchesDivider(words, tag, 17)
                || hasRule(words, tag + 5, 35, 0) && (length == 13 || length == 15 || length == 17 || length == 21))) {
            Result form = readGrid(words, start, true);
            if (form != null) return form;
        }
        return readGrid(words, start, false);
    }

    private static Result readGrid(int[] words, int start, boolean extraFlags) {
        if (!extraFlags && word(words, start + 4) == 0x8f && word(words, start + 9) == 38) {
            Result inset = readInsetForm(words, start);
            if (inset != null) return inset;
        }
        List<List<Cell>> rows = new ArrayList<>();
        List<Integer> rowStarts = new ArrayList<>();
        List<Integer> boundaries = new ArrayList<>();
        int cursor = start;
        int firstRecovered = -1;
        boolean extended = isExtendedRuledParagraph(words, start, word(words, start + 2));
        boolean prefixed = word(words, start + 4) == 2 && word(words, start + 5) == 3
                && word(words, start + 7) == 76;

        boolean previousClosed = false;
        while (isRuledParagraph(words, cursor)
                && isExtendedRuledParagraph(words, cursor, words[cursor + 2]) == extended) {
            if (extended && word(words, extendedGeometryOffset(words, cursor) + 1) == 9
                    && standaloneLine(words, cursor, false) >= 0) break;
            int p = cursor + words[cursor + 2];
            if (extended && isEmptyRuledBoundary(words, p)) {
                if (words[p + 12] == 12) break;
                if (!rows.isEmpty() && (boundaries.isEmpty()
                        || boundaries.get(boundaries.size() - 1) != rows.size())) boundaries.add(rows.size());
                cursor = p + 13;
                continue;
            }
            List<Cell> cells = new ArrayList<>();
            boolean damaged = false;
            while (isRuledCell(words, p) || extended && isRecoverableRuledCell(words, p)
                    || (prefixed || extraFlags) && isFormCell(words, p, extraFlags)) {
                boolean replaced = words[p + 11] != 0x1f;
                damaged |= replaced;
                int left = words[p + 4];
                int right = words[p + 5];
                p += 12;
                StringBuilder text = new StringBuilder();
                while (true) {
                    while (word(words, p) >= 0x20 || word(words, p) == 10) text.append((char) words[p++]);
                    int end = visibleFieldEnd(words, p);
                    if (end < 0) break;
                    for (int i = p + 19; i < end; i++) text.append((char) words[i]);
                    p = end + 5;
                }
                if (replaced && word(words, p) == 0x1f
                        && (word(words, p + 1) == 14 || word(words, p + 1) == 0x1c)) p++;
                if (left == right && text.length() == 0 && cells.size() == 1
                        && cells.get(0).right == left && isRuledCell(words, p)
                        && word(words, p + 4) > left && word(words, p + 12) == 14) continue;
                if (left >= right) return null;
                if (!cells.isEmpty()) {
                    Cell previous = cells.get(cells.size() - 1);
                    if (previous.left == left && previous.right == right) {
                        previous.text.append(text);
                        continue;
                    }
                    if (extended ? left <= previous.right : left != previous.right + 2) return null;
                }
                cells.add(new Cell(left, right, text));
            }
            if (cells.isEmpty() || word(words, p) != 14) break;
            boolean closed = extended && hasBottomRule(words, cursor);
            if (previousClosed) {
                List<Cell> previous = rows.get(rows.size() - 1);
                if (previous.size() >= 2 && previous.size() <= 64 && previous.size() == cells.size()
                        && changedDividers(previous, cells, cells.size() - 1)) break;
                if (closed && cells.size() == 1 && !cellText(cells.get(0)).isEmpty()
                        && followsBlankGrid(rows, boundaries, cells.get(0))) break;
            }
            if (damaged) {
                int limit = firstRecovered < 0 ? rows.size() : firstRecovered;
                boolean confirmed = false;
                for (int i = 0; i < limit && !confirmed; i++) confirmed = sameSpans(rows.get(i), cells);
                if (cells.size() < 2 || !confirmed) break;
                if (firstRecovered < 0) firstRecovered = rows.size();
            }
            rowStarts.add(cursor);
            rows.add(cells);
            previousClosed = false;
            if (closed) {
                boundaries.add(rows.size());
                int length = word(words, extendedGeometryOffset(words, cursor) + 1);
                previousClosed = length >= 5 + 4 * cells.size() && (length - 5) % 4 == 0;
            }
            cursor = p + 1;
        }
        if (extraFlags) return extended ? readSpecialForm(words, cursor, rows, rowStarts, boundaries) : null;
        if (prefixed) {
            Result form = readPrefixedWithMargin(words, cursor, rows, rowStarts, boundaries);
            if (form != null) return form;
            form = readPrefixedWithoutMargin(words, cursor, rows, rowStarts, boundaries);
            return form != null ? form : readPrefixedGrid(words, cursor, rows, rowStarts);
        }
        if (extended) {
            Result finalField = readFinalFormField(words, start, cursor, rows, rowStarts);
            if (finalField != null) return finalField;
            Result form = readFormFields(words, start, rows, rowStarts);
            if (form != null) return form;
        }
        if (rows.size() < 2) return null;
        boolean mergedBands = false;
        if (extended) {
            restoreSplitBlankFields(rows, boundaries);
            List<List<Cell>> merged = mergeRuledBands(words, rows, rowStarts);
            if (merged != null) {
                rows = merged;
                mergedBands = true;
                boundaries.clear();
            }
        }
        joinVerticalLabels(rows, boundaries);
        String markdown = renderGrid(rows, extended, boundaries);
        if (markdown != null) return new Result(cursor, markdown, firstRecovered >= 0);
        if (!extended || mergedBands) return null;
        return readGridPrefix(rows, boundaries, rowStarts, words, firstRecovered);
    }

    private static String renderGrid(List<List<Cell>> rows, boolean extended, List<Integer> boundaries) {
        SortedSet<Integer> starts = new TreeSet<>();
        int right = 0;
        for (List<Cell> row : rows) {
            for (Cell cell : row) starts.add(cell.left);
            right = Math.max(right, row.get(row.size() - 1).right);
        }
        if (starts.size() < 2 || starts.size() > 64) return null;
        List<Integer> columns = new ArrayList<>(starts);
        int headerEnd = boundaries.isEmpty() ? 0 : boundaries.get(0);
        boolean aligned = extended && hasAlignedBody(rows, headerEnd, columns, right);
        boolean vertical = extended && isVerticalHeading(rows.subList(0, headerEnd));
        List<List<String>> grid = new ArrayList<>();
        for (List<Cell> row : rows) {
            if ((row.get(0).left != columns.get(0) && !(aligned && grid.size() < headerEnd))
                    || !extended && row.get(row.size() - 1).right != right) return null;
            List<String> output = new ArrayList<>();
            for (Cell cell : row) {
                if (extended) {
                    while (output.size() < columns.size() && columns.get(output.size()) < cell.left) output.add("");
                }
                int column = output.size();
                if (column >= columns.size() || columns.get(column) != cell.left) return null;
                String text = cell.text.toString().replaceAll("^\\n+|\\n+$", "").replaceAll("\\n+", " ");
                output.add(MarkdownTable.escapeCell(text));
                while (output.size() < columns.size() && columns.get(output.size()) < cell.right) {
                    output.add("←M←");
                }
                if (output.size() == columns.size()) {
                    if (cell.right != right) return null;
                } else {
                    int gap = columns.get(output.size()) - cell.right;
                    if (vertical && gap == 0) continue;
                    if (extended ? gap < 2 || gap > 4 : gap != 2) return null;
                }
            }
            while (output.size() < columns.size()) output.add("");
            grid.add(output);
        }
        if (vertical) mergeVerticalHeading(rows, boundaries, grid);
        return MarkdownTable.render(grid, columns.size());
    }

    private static boolean changedDividers(List<Cell> before, List<Cell> after, int minimum) {
        if (before.get(0).left != after.get(0).left
                || before.get(before.size() - 1).right != after.get(after.size() - 1).right) return false;
        int old = 0;
        for (int i = 1; i < after.size(); i++) {
            int left = after.get(i).left;
            while (old < before.size() && before.get(old).left < left) old++;
            if (old == before.size() || before.get(old).left != left) {
                if (--minimum == 0) return true;
            }
        }
        return false;
    }

    private static boolean followsBlankGrid(List<List<Cell>> rows, List<Integer> boundaries, Cell prompt) {
        if (rows.size() < 3 || boundaries.size() != rows.size() || rows.get(0).size() != 1) return false;
        Cell heading = rows.get(0).get(0);
        List<Cell> fields = rows.get(1);
        if (!sameSpan(heading, prompt) || cellText(heading).isEmpty() || fields.size() != 2
                || fields.get(0).left != prompt.left || fields.get(1).right != prompt.right) return false;
        for (int i = 1; i < rows.size(); i++) {
            if (!sameSpans(rows.get(i), fields) || !isBlankPair(rows.get(i))) return false;
        }
        return true;
    }

    // Retry only at confirmed borders, leaving the next field for the outer renderer.
    private static Result readGridPrefix(List<List<Cell>> rows, List<Integer> boundaries, List<Integer> offsets,
            int[] words, int firstRecovered) {
        List<Cell> first = rows.get(0);
        if (!boundaries.isEmpty() && first.size() >= 4) {
            int split = boundaries.get(0);
            if (split >= 3 && split < rows.size() && rows.get(split).size() >= 4
                    && changedDividers(first, rows.get(split), 3)) {
                String table = renderGrid(rows.subList(0, split), true, java.util.Collections.emptyList());
                if (table != null) return new Result(offsets.get(split), table,
                        firstRecovered >= 0 && firstRecovered < split);
            }
        }
        for (int split : boundaries) {
            if (split < 3 || split + 3 > rows.size() || rows.get(split).size() != 1
                    || !boundaries.contains(split + 3)) continue;
            Cell prompt = rows.get(split).get(0);
            if (cellText(prompt).isEmpty() || !isMarginRow(rows.get(split + 1), prompt)
                    || !isMarginRow(rows.get(split + 2), prompt)) continue;
            List<List<Cell>> before = rows.subList(0, split);
            if (!before.stream().allMatch(row -> row.size() >= 2 && row.get(0).left == prompt.left
                    && row.get(row.size() - 1).right == prompt.right)) continue;
            String table = renderGrid(before, true, java.util.Collections.emptyList());
            if (table != null) return new Result(offsets.get(split), table,
                        firstRecovered >= 0 && firstRecovered < split);
        }
        return readWritingArea(words, rows, offsets, firstRecovered);
    }

    private static Result readWritingArea(int[] words, List<List<Cell>> rows, List<Integer> offsets, int firstRecovered) {
        List<Cell> top = rows.get(0), divider = rows.get(1);
        if (rows.size() < 5 || top.size() != 4 || !cellText(top.get(0)).isEmpty() || !cellText(top.get(3)).isEmpty()
                || width(top.get(0)) > 4 || width(top.get(3)) > 4
                || cellText(top.get(1)).isEmpty() || cellText(top.get(2)).isEmpty()
                || divider.size() != 2 || !emptySpan(divider.get(0), top.get(0))
                || !emptySpan(divider.get(1), top.get(3))) return null;
        int tag = extendedGeometryOffset(words, offsets.get(1));
        if (word(words, tag + 1) < 17 || !hasRule(words, tag + 9, 23, 20)
                || !hasRule(words, tag + 13, 23, 20)) return null;
        List<List<Cell>> inner = new ArrayList<>();
        inner.add(top.subList(1, 3));
        int split = 2;
        while (split < rows.size()) {
            List<Cell> row = rows.get(split);
            if (!sameSpans(row, top) || row.stream().anyMatch(cell -> !cellText(cell).isEmpty())) break;
            inner.add(row.subList(1, 3));
            split++;
        }
        if (split < 4 || split == rows.size() || !isMarginRow(rows.get(split), top.get(3))) return null;
        String table = renderGrid(inner, true, java.util.Collections.emptyList());
        return table == null ? null : new Result(offsets.get(split), table, firstRecovered >= 0 && firstRecovered < split);
    }

    private static boolean isMarginRow(List<Cell> row, Cell margin) {
        return row.size() == 1 && emptySpan(row.get(0), margin);
    }

    private static boolean matchesDivider(int[] words, int tag, int length) {
        if (word(words, tag + 1) != length || word(words, tag + 7) != 36) return false;
        for (int offset = 9; offset < length; offset += 4) {
            if (word(words, tag + offset) != 20) return false;
        }
        return true;
    }

    private static boolean matchesWidths(int[] words, int offset, List<Cell> labels, int first) {
        for (int i = first; i < labels.size(); i++, offset += 4) {
            int adjustment = i == labels.size() - 1 ? 2 : 0;
            if (word(words, offset) != width(labels.get(i)) - adjustment) return false;
        }
        return true;
    }

    private static List<String> withoutMargin(List<Cell> row) {
        List<String> result = new ArrayList<>();
        for (int i = 1; i < row.size(); i++) result.add(MarkdownTable.escapeCell(cellText(row.get(i))));
        return result;
    }

    // Two group headings span the five fields. Check each divider before consuming its row.
    private static Result readSegmentedHeader(int[] words, List<List<Cell>> rows, List<Integer> rowStarts) {
        if (rows.size() < 9) return null;
        Cell margin = rows.get(0).get(0);
        List<Cell> group = rows.get(1);
        List<Cell> labels = rows.get(3);
        if (!isMarginRow(rows.get(0), margin) || !isMarginRow(rows.get(2), margin)
                || group.size() != 3 || labels.size() != 6 || !emptySpan(group.get(0), margin)
                || group.get(1).left != labels.get(1).left || group.get(1).right != labels.get(2).right
                || group.get(2).left != labels.get(3).left || group.get(2).right != labels.get(5).right
                || cellText(group.get(1)).isEmpty() || cellText(group.get(2)).isEmpty()) return null;
        for (int i = 1; i < labels.size(); i++) {
            if (cellText(labels.get(i)).isEmpty()) return null;
        }
        int top = extendedGeometryOffset(words, rowStarts.get(0));
        int middle = extendedGeometryOffset(words, rowStarts.get(2));
        if (!matchesDivider(words, top, 17) || !matchesWidths(words, top + 10, group, 1)
                || !matchesDivider(words, middle, 29) || !matchesWidths(words, middle + 10, labels, 1)) return null;

        List<List<String>> grid = new ArrayList<>();
        List<String> header = withoutMargin(group);
        header.add(1, "←M←");
        header.add("←M←");
        header.add("←M←");
        grid.add(header);
        grid.add(withoutMargin(labels));
        int index = 4;
        while (index + 1 < rows.size() && isMarginRow(rows.get(index), margin)) {
            List<Cell> line = rows.get(index + 1);
            if (!sameSpans(line, labels) || !cellText(line.get(0)).isEmpty()) break;
            int rule = extendedGeometryOffset(words, rowStarts.get(index));
            if (!matchesDivider(words, rule, 29)
                    || words[rule + 8] + words[rule + 10] != width(labels.get(1))
                    || !matchesWidths(words, rule + 14, labels, 2)) return null;
            grid.add(withoutMargin(line));
            index += 2;
        }
        if (grid.size() < 4 || index + 1 >= rows.size() || !isMarginRow(rows.get(index), margin)) return null;
        int bottom = extendedGeometryOffset(words, rowStarts.get(index));
        if (!matchesDivider(words, bottom, 33)
                || words[bottom + 8] + words[bottom + 10] != width(labels.get(1))
                || words[bottom + 14] + words[bottom + 18] + 2 != width(labels.get(2))
                || !matchesWidths(words, bottom + 22, labels, 3)) return null;
        return new Result(rowStarts.get(index + 1), MarkdownTable.render(grid, 5), false);
    }

    private static boolean stableColumn(List<List<Cell>> band, int column) {
        Cell first = band.get(0).get(column);
        for (List<Cell> row : band) {
            Cell cell = row.get(column);
            if (cell.left != first.left || cell.right != first.right) return false;
        }
        return true;
    }

    // A blank spacer and two populated neighbors distinguish a label from short data codes.
    private static void joinVerticalLabels(List<List<Cell>> rows, List<Integer> boundaries) {
        for (int i = 1; i < boundaries.size(); i++) {
            int start = boundaries.get(i - 1);
            int end = boundaries.get(i);
            List<Cell> first = rows.get(start);
            List<Cell> last = rows.get(end - 1);
            if (last.size() == 2 && first.size() > 2 && cellText(last.get(0)).isEmpty()
                    && cellText(last.get(1)).isEmpty() && last.get(0).right == first.get(0).right
                    && last.get(1).left == first.get(first.size() - 1).left) end--;
            if (end - start < 3 || first.size() > 64) continue;
            List<List<Cell>> band = rows.subList(start, end);
            if (band.stream().anyMatch(row -> row.size() != first.size())) continue;
            for (int col = 0; col + 1 < first.size(); col++) {
                Cell label = first.get(col);
                if (width(label) != 4 || !cellText(label).isEmpty() || !stableColumn(band, col)) continue;
                String labelText = narrowLabel(band, col);
                if (labelText == null) continue;
                label.text.setLength(0);
                label.text.append(labelText);
                for (int j = 1; j < band.size(); j++) {
                    StringBuilder text = band.get(j).get(col).text;
                    text.setLength(0);
                    text.append("↑M↑");
                }
            }
        }
    }

    private static String narrowLabel(List<List<Cell>> band, int col) {
        boolean spacer = false;
        int populated = 0;
        StringBuilder letters = new StringBuilder();
        for (List<Cell> row : band) {
            String letter = cellText(row.get(col));
            if (!letter.isEmpty() && !letter.matches("\\p{IsHan}")) return null;
            String neighbor = cellText(row.get(col + 1));
            if (neighbor.length() >= 2) populated++;
            if (letter.isEmpty() && neighbor.isEmpty()) spacer = true;
            letters.append(letter);
        }
        return spacer && populated >= 2 && letters.codePointCount(0, letters.length()) >= 3
                ? letters.toString() : null;
    }

    private static boolean isVerticalHeading(List<List<Cell>> heading) {
        if (heading.size() < 5 || heading.size() > 9 || heading.get(0).size() < 5) return false;
        int[] counts = new int[heading.get(0).size()];
        for (int i = 0; i < heading.size(); i++) {
            List<Cell> row = heading.get(i);
            if (!sameSpans(row, heading.get(0))) return false;
            int length = cellText(row.get(0)).length();
            if (i == heading.size() - 1 ? length < 2 : length != 0) return false;
            for (int col = 1; col < row.size(); col++) {
                String text = cellText(row.get(col));
                if (text.isEmpty()) continue;
                if (!text.matches("\\p{IsHan}")) return false;
                counts[col]++;
            }
        }
        for (int col = 1; col < counts.length; col++) if (counts[col] < 3) return false;
        return true;
    }

    private static String verticalLabel(List<List<Cell>> band) {
        Cell first = band.get(0).get(0);
        if (!cellText(first).isEmpty() || !stableColumn(band, 0)) return null;
        StringBuilder left = new StringBuilder();
        StringBuilder right = new StringBuilder();
        for (List<Cell> row : band) {
            Cell cell = row.get(0);
            if (width(first) == 4) {
                String letter = cellText(cell);
                if (!letter.matches("[\\p{IsHan}の]?")) return null;
                left.append(letter);
            } else if (width(first) == 8) {
                String line = cell.text.toString().replaceFirst("\\n\\z", "");
                if (!line.matches("[\\p{IsHan}　]{2}")) return null;
                int a = line.codePointAt(0);
                int b = line.codePointAt(Character.charCount(a));
                if (a != 0x3000) left.appendCodePoint(a);
                if (b != 0x3000) right.appendCodePoint(b);
            } else return null;
        }
        if (width(first) == 4) return left.codePointCount(0, left.length()) >= 4 ? left.toString() : null;
        if (left.codePointCount(0, left.length()) < 3 || right.codePointCount(0, right.length()) < 3) return null;
        return left.append(right).toString();
    }

    private static void mergeVerticalHeading(List<List<Cell>> rows, List<Integer> boundaries, List<List<String>> grid) {
        int headerEnd = boundaries.get(0);
        List<String> header = grid.get(0);
        for (int col = 0; col < header.size(); col++) {
            if ("←M←".equals(header.get(col))) continue;
            StringBuilder title = new StringBuilder();
            for (int i = 0; i < headerEnd; i++) title.append(trimText(grid.get(i).get(col)));
            header.set(col, title.toString());
        }
        for (int i = 1; i < boundaries.size(); i++) {
            int start = boundaries.get(i - 1);
            int end = boundaries.get(i);
            String label = verticalLabel(rows.subList(start, end));
            if (label == null) continue;
            grid.get(start).set(0, label);
            for (int j = start + 1; j < end; j++) grid.get(j).set(0, "↑M↑");
        }
        grid.subList(1, headerEnd).clear();
    }

    private static boolean hasAlignedBody(List<List<Cell>> rows, int headerEnd, List<Integer> columns, int right) {
        List<Cell> top = rows.get(0);
        if (headerEnd < 3 || rows.size() - headerEnd < 3 || top.get(0).left != columns.get(0)
                || top.get(top.size() - 1).right != right) return false;
        List<Cell> body = rows.get(headerEnd);
        if (body.size() != columns.size()) return false;
        for (int i = 0; i < columns.size(); i++) if (body.get(i).left != columns.get(i)) return false;
        for (int i = headerEnd + 1; i < rows.size(); i++) if (!sameSpans(body, rows.get(i))) return false;
        return true;
    }

    private static boolean isFormCell(int[] words, int offset, boolean extraFlags) {
        int flag = word(words, offset + 6);
        return word(words, offset) == 0x1c && word(words, offset + 1) == 0x30
                && word(words, offset + 2) == 12 && (flag == 0 || flag == 2 || extraFlags && flag == 3)
                && word(words, offset + 11) == 0x1f;
    }

    private static boolean hasBottomRule(int[] words, int offset) {
        int tag = extendedGeometryOffset(words, offset);
        int end = tag + word(words, tag + 1);
        int p = tag + 5;
        while (p + 4 <= end) {
            int rule = word(words, p + 2);
            if (rule != 8 && rule != 36) return false;
            p += 4;
            if (p + 2 <= end && word(words, p) == 8 && word(words, p + 1) == 3) p += 2;
        }
        return p > tag + 5 && (p == end || p + 2 == end);
    }

    private static Result readPrefixedWithMargin(int[] words, int end, List<List<Cell>> rows,
            List<Integer> rowStarts, List<Integer> boundaries) {
        if (rows.size() < 7 || boundaries.isEmpty()) return null;
        List<Cell> outer = rows.get(0), first = rows.get(1);
        if (outer.size() != 1 || !cellText(outer.get(0)).isEmpty() || first.size() != 3
                || !cellText(first.get(0)).isEmpty() || outer.get(0).left != 0
                || first.get(0).left != 0 || width(first.get(0)) > 2
                || first.get(1).left - first.get(0).right != 2 || first.get(2).left - first.get(1).right != 2
                || outer.get(0).right - first.get(2).right != 2) return null;
        int top = extendedGeometryOffset(words, rowStarts.get(0));
        boolean startsWithRule = word(words, top + 1) == 9 && word(words, top + 5) == 8
                && word(words, top + 6) == outer.get(0).right - 7 && word(words, top + 7) == 8
                && word(words, top + 8) == 1 && boundaries.get(0) == 1;
        boolean continued = word(words, top + 1) == 7 && word(words, top + 5) == 8
                && word(words, top + 6) == outer.get(0).right - 5 && boundaries.get(0) > 1;
        if (!startsWithRule && !continued) return null;
        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList("", ""));
        int begin = 1;
        for (int i = startsWithRule ? 1 : 0; i < boundaries.size(); i++) {
            int boundary = boundaries.get(i);
            if (boundary <= begin) break;
            boolean valid = true;
            for (int row = begin; row < boundary; row++) {
                int tag = extendedGeometryOffset(words, rowStarts.get(row));
                if (!matchesPrefixedBandRow(words, tag, rows.get(row), first, row == boundary - 1)) {
                    valid = false;
                    break;
                }
            }
            if (!valid) break;
            List<String> cells = new ArrayList<>(2);
            for (int column = 1; column <= 2; column++) {
                List<String> parts = new ArrayList<>();
                for (int row = begin; row < boundary; row++) {
                    if (rows.get(row).size() != 3) continue;
                    String value = cellText(rows.get(row).get(column));
                    if (!value.isEmpty()) parts.add(value);
                }
                cells.add(MarkdownTable.escapeCell(String.join(" ", parts)));
            }
            if (cells.get(0).isEmpty()) return null;
            grid.add(cells);
            begin = boundary;
        }
        if (grid.size() < 4) return null;
        if (begin == rows.size() && continued) {
            int lineEnd = end + word(words, end + 2);
            int next = lineEnd + 1;
            int cell = next + word(words, next + 2);
            if (word(words, end) != 0x1c || word(words, end + 1) != 0x10 || word(words, lineEnd) != 10
                    || word(words, next) != 0x1c || word(words, next + 1) != 0x10) return null;
            boolean nextGrid = isRuledParagraph(words, next) && isRuledCell(words, cell)
                    && word(words, cell + 4) == outer.get(0).left
                    && word(words, cell + 5) == outer.get(0).right;
            return nextGrid || word(words, cell) >= 0x20
                    ? new Result(end, MarkdownTable.render(grid, 2), false) : null;
        }
        if (begin == rows.size() || rows.get(begin).size() != 1
                || !emptySpan(rows.get(begin).get(0), outer.get(0))) return null;
        return new Result(rowStarts.get(begin), MarkdownTable.render(grid, 2), false);
    }

    private static boolean matchesPrefixedBandRow(int[] words, int tag, List<Cell> row,
            List<Cell> first, boolean closed) {
        int style = closed ? 27 : 19;
        int rule = closed ? 8 : 0;
        int leftWidth = width(first.get(1)), rightWidth = width(first.get(2));
        int length = word(words, tag + 1);
        boolean endStyle = closed && length == 15 && word(words, tag + 13) == 8 && word(words, tag + 14) == 1;
        if (!closed && row.size() == 2 && cellText(row.get(0)).isEmpty() && cellText(row.get(1)).isEmpty()
                && row.get(0).left == first.get(1).left + 2 && row.get(0).right == first.get(1).right
                && emptySpan(row.get(1), first.get(2)) && length == 15
                && word(words, tag + 5) == 36 && word(words, tag + 7) == 39
                && word(words, tag + 8) == 0 && word(words, tag + 9) == 0
                && word(words, tag + 10) == leftWidth && word(words, tag + 11) == 19
                && word(words, tag + 12) == 0 && word(words, tag + 13) == 0
                && word(words, tag + 14) == rightWidth) return true;

        if (!sameSpans(row, first) || !cellText(row.get(0)).isEmpty()) return false;
        boolean splitRule = closed && length == 17 && word(words, tag + 5) == 27
                && word(words, tag + 7) == 8 && word(words, tag + 9) == 8
                && word(words, tag + 10) == 0 && word(words, tag + 11) == 8
                && word(words, tag + 8) + word(words, tag + 12) + 2 == leftWidth
                && word(words, tag + 13) == 27 && word(words, tag + 15) == 8
                && word(words, tag + 16) == rightWidth;
        return splitRule || (length == 13 || endStyle) && word(words, tag + 5) == style
                && word(words, tag + 7) == rule && word(words, tag + 8) == leftWidth
                && word(words, tag + 9) == style && word(words, tag + 11) == rule
                && word(words, tag + 12) == rightWidth - (endStyle ? 2 : 0);
    }

    private static Result readPrefixedGrid(int[] words, int end, List<List<Cell>> rows,
            List<Integer> rowStarts) {
        if (rows.size() < 7 || rows.size() % 2 != 1 || rows.get(0).size() != 1
                || !cellText(rows.get(0).get(0)).isEmpty()) return null;
        Cell outer = rows.get(0).get(0);
        int top = extendedGeometryOffset(words, rowStarts.get(0));
        if (outer.left != 0 || outer.right != word(words, top + 2) || word(words, top + 1) != 11
                || word(words, top + 5) != 8 || word(words, top + 6) != outer.right - 6
                || word(words, top + 7) != 8 || word(words, top + 8) != 1 || word(words, top + 9) != 8) {
            return null;
        }
        List<Cell> spans = rows.get(1);
        if (spans.size() != 3) return null;
        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList("", "", ""));
        boolean parentStarted = false;
        for (int i = 1; i < rows.size(); i += 2) {
            List<Cell> first = rows.get(i), second = rows.get(i + 1);
            if (!sameSpans(first, spans) || !sameSpans(second, spans)) return null;
            int a = extendedGeometryOffset(words, rowStarts.get(i));
            int b = extendedGeometryOffset(words, rowStarts.get(i + 1));
            if (word(words, a + 1) != 17 || word(words, b + 1) != 21) return null;
            for (int column = 0; column < spans.size(); column++) {
                int shift = column * 4;
                if (word(words, a + 5 + shift) != 19 || word(words, a + 7 + shift) != 0
                        || word(words, a + 8 + shift) != width(spans.get(column))) return null;
            }
            if (word(words, b + 9) != 27 || word(words, b + 11) != 8
                    || word(words, b + 12) != width(spans.get(1)) || word(words, b + 13) != 27
                    || word(words, b + 15) != 8 || word(words, b + 16) != width(spans.get(2)) - 3
                    || word(words, b + 17) != 8 || word(words, b + 18) != 1 || word(words, b + 19) != 8
                    || cellText(first.get(1)).isEmpty() || !cellText(second.get(1)).isEmpty()) return null;
            String label = trimText((first.get(0).text.toString() + second.get(0).text).replace("\n", ""));
            if (!label.isEmpty() && parentStarted || label.isEmpty() && !parentStarted) return null;
            parentStarted = true;
            String upper = cellText(first.get(2)), lower = cellText(second.get(2));
            String text = upper.isEmpty() ? lower : lower.isEmpty() ? upper : upper + " " + lower;
            grid.add(java.util.Arrays.asList(MarkdownTable.escapeCell(label.isEmpty() ? "↑M↑" : label),
                    MarkdownTable.escapeCell(cellText(first.get(1))), MarkdownTable.escapeCell(text)));
            if (word(words, b + 5) == 27 && word(words, b + 7) == 8
                    && word(words, b + 8) == width(spans.get(0))) {
                parentStarted = false;
            } else if (word(words, b + 5) != 19 || word(words, b + 7) != 0
                    || word(words, b + 8) != width(spans.get(0))) return null;
        }
        return parentStarted ? null : new Result(end, MarkdownTable.render(grid, 3), false);
    }

    private static Result readPrefixedWithoutMargin(int[] words, int end, List<List<Cell>> rows,
            List<Integer> rowStarts, List<Integer> boundaries) {
        if (rows.size() < 7 || boundaries.isEmpty() || boundaries.get(0) != 1
                || boundaries.get(boundaries.size() - 1) != rows.size()) return null;
        List<Cell> outer = rows.get(0), first = rows.get(1);
        if (outer.size() != 1 || !cellText(outer.get(0)).isEmpty() || outer.get(0).left != 0
                || first.size() != 2 || first.get(0).left != 2 || first.get(1).left - first.get(0).right != 2
                || outer.get(0).right - first.get(1).right != 2) return null;
        int top = extendedGeometryOffset(words, rowStarts.get(0));
        if (word(words, top + 1) != 11 || word(words, top + 5) != 8
                || word(words, top + 6) != outer.get(0).right - 8 || word(words, top + 7) != 8
                || word(words, top + 8) != 1 || word(words, top + 9) != 8
                || word(words, top + 10) != 2) return null;

        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList("", ""));
        int begin = 1;
        for (int i = 1; i < boundaries.size(); i++) {
            int boundary = boundaries.get(i);
            if (boundary <= begin) return null;
            for (int row = begin; row < boundary; row++) {
                int tag = extendedGeometryOffset(words, rowStarts.get(row));
                boolean closed = row == boundary - 1;
                int style = closed ? 27 : 19;
                int rule = closed ? 8 : 0;
                if (!sameSpans(rows.get(row), first) || word(words, tag + 1) != (closed ? 17 : 13)
                        || word(words, tag + 5) != style || word(words, tag + 7) != rule
                        || word(words, tag + 8) != width(first.get(0)) || word(words, tag + 9) != style
                        || word(words, tag + 11) != rule
                        || word(words, tag + 12) != width(first.get(1)) - (closed ? 5 : 0)
                        || closed && (word(words, tag + 13) != 8 || word(words, tag + 14) != 1
                            || word(words, tag + 15) != 8 || word(words, tag + 16) != 2)) return null;
            }
            List<String> cells = joinColumns(rows.subList(begin, boundary), 0, 2);
            if (cells.get(0).isEmpty()) return null;
            grid.add(cells);
            begin = boundary;
        }
        return grid.size() >= 4 && begin == rows.size()
                ? new Result(end, MarkdownTable.render(grid, 2), false) : null;
    }

    private static Result readSpecialForm(int[] words, int end, List<List<Cell>> rows,
            List<Integer> offsets, List<Integer> boundaries) {
        if (rows.isEmpty()) return null;
        int top = extendedGeometryOffset(words, offsets.get(0));
        int length = word(words, top + 1);
        if (length == 17 && matchesDivider(words, top, 17)) return readSegmentedHeader(words, rows, offsets);
        if (!hasRule(words, top + 5, 35, 0)) return null;
        switch (length) {
            case 13:
                return hasRule(words, top + 9, 19, 0) ? readMergedList(words, rows, offsets, boundaries) : null;
            case 15:
                if (!hasRule(words, top + 9, 27, 8) || word(words, top + 13) != 8 || word(words, top + 14) != 1) return null;
                return readOpeningFields(words, rows, offsets, boundaries);
            case 17:
                if (!hasRule(words, top + 9, 27, 8) || word(words, top + 13) != 8
                        || word(words, top + 14) != 0 || word(words, top + 15) != 8) return null;
                return readMergedEntries(words, rows, offsets, boundaries);
            case 21:
                return hasFooterRules(words, top, false) ? readFormFooter(words, end, rows, offsets) : null;
            default:
                return null;
        }
    }

    private static String joinColumn(List<List<Cell>> rows, int column) {
        List<String> pieces = new ArrayList<>();
        for (List<Cell> row : rows) {
            String text = cellText(row.get(column));
            if (!text.isEmpty()) pieces.add(text);
        }
        return MarkdownTable.escapeCell(String.join(" ", pieces));
    }

    private static List<String> joinColumns(List<List<Cell>> rows, int begin, int end) {
        List<String> cells = new ArrayList<>();
        for (int col = begin; col < end; col++) cells.add(joinColumn(rows, col));
        return cells;
    }

    private static boolean hasRule(int[] words, int offset, int style, int line) {
        return word(words, offset) == style && word(words, offset + 2) == line;
    }

    private static boolean matchesFieldLine(int[] words, int tag, List<Cell> row, List<Cell> first,
            boolean closed, boolean underlined) {
        int length = word(words, tag + 1);
        if (length != 13 && !(length == 15 && word(words, tag + 13) == 8 && word(words, tag + 14) == 1)) {
            return false;
        }
        return sameSpans(row, first) && cellText(row.get(0)).isEmpty()
                && hasRule(words, tag + 5, closed ? 43 : 35, closed ? 8 : 0)
                && word(words, tag + 8) == width(first.get(1)) + 1
                && hasRule(words, tag + 9, underlined || closed ? 27 : 19, underlined || closed ? 8 : 0)
                && word(words, tag + 12) == width(first.get(2)) - (length == 15 ? 2 : 0);
    }

    private static Result readOpeningFields(int[] words, List<List<Cell>> rows, List<Integer> offsets,
            List<Integer> boundaries) {
        if (rows.size() < 8 || boundaries.size() < 3 || boundaries.get(0) != 3
                || boundaries.get(1) != 6 || boundaries.get(2) != 7) return null;
        List<Cell> first = rows.get(0), next = rows.get(7);
        if (first.size() != 3 || next.size() != 3 || !emptySpan(next.get(0), first.get(0))
                || next.get(1).left != first.get(1).left || next.get(1).right >= first.get(1).right
                || next.get(2).left >= first.get(2).left || next.get(2).right != first.get(2).right) return null;
        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList("", ""));
        int begin = 0;
        for (int end : boundaries.subList(0, 3)) {
            for (int i = begin; i < end; i++) {
                int tag = extendedGeometryOffset(words, offsets.get(i));
                if (!matchesFieldLine(words, tag, rows.get(i), first, i == end - 1, i == begin)) return null;
            }
            List<String> pair = joinColumns(rows.subList(begin, end), 1, 3);
            if (pair.get(0).isEmpty()) return null;
            grid.add(pair);
            begin = end;
        }
        return new Result(offsets.get(begin), MarkdownTable.render(grid, 2), false);
    }

    private static Result readMergedEntries(int[] words, List<List<Cell>> rows, List<Integer> offsets,
            List<Integer> boundaries) {
        if (rows.size() < 7 || boundaries.isEmpty() || boundaries.get(0) != 6) return null;
        List<Cell> header = rows.get(0), first = rows.get(1), next = rows.get(6);
        if (header.size() != 3 || first.size() != 4 || next.size() != 3
                || !emptySpan(header.get(0), first.get(0)) || !emptySpan(header.get(1), first.get(1))
                || cellText(header.get(2)).isEmpty() || first.get(2).left != header.get(2).left
                || first.get(3).right != header.get(2).right || first.get(3).left - first.get(2).right != 2
                || !sameSpan(next.get(0), first.get(0)) || next.get(1).left != first.get(1).left
                || next.get(1).right != first.get(2).right || !sameSpan(next.get(2), first.get(3))) return null;
        int top = extendedGeometryOffset(words, offsets.get(0));
        if (word(words, top + 8) != width(first.get(1)) + 1
                || word(words, top + 12) + word(words, top + 16) + 2 != width(header.get(2))) return null;
        List<List<Cell>> lines = rows.subList(1, 6);
        for (int i = 1; i <= 5; i++) {
            List<Cell> row = rows.get(i);
            int tag = extendedGeometryOffset(words, offsets.get(i));
            boolean ruled = i == 1 || i == 5;
            if (!sameSpans(row, first) || !cellText(row.get(0)).isEmpty() || word(words, tag + 1) != 23
                    || !hasRule(words, tag + 5, i == 5 ? 43 : 35, i == 5 ? 8 : 0)
                    || word(words, tag + 8) != width(first.get(1)) + 1
                    || !hasRule(words, tag + 9, ruled ? 27 : 19, ruled ? 8 : 0)
                    || word(words, tag + 12) != width(first.get(2)) || !hasRule(words, tag + 13, 27, 8)
                    || word(words, tag + 16) + word(words, tag + 20) + 6 != width(first.get(3))
                    || word(words, tag + 17) != 8 || word(words, tag + 18) != 0 || word(words, tag + 19) != 8) return null;
        }
        List<String> labels = joinColumns(lines, 1, 3);
        if (labels.contains("")) return null;
        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList(labels.get(0), MarkdownTable.escapeCell(cellText(header.get(2))), "←M←"));
        for (List<Cell> line : lines) {
            grid.add(java.util.Arrays.asList("↑M↑", line == first ? labels.get(1) : "↑M↑",
                    MarkdownTable.escapeCell(cellText(line.get(3)))));
        }
        return new Result(offsets.get(6), MarkdownTable.render(grid, 3), false);
    }

    private static Result readMergedList(int[] words, List<List<Cell>> rows, List<Integer> offsets,
            List<Integer> boundaries) {
        if (rows.size() < 7 || boundaries.isEmpty() || boundaries.get(0) != 5) return null;
        List<Cell> first = rows.get(0), next = rows.get(5);
        if (first.size() != 3 || next.size() != 5 || !sameSpan(next.get(0), first.get(0))
                || !sameSpan(next.get(1), first.get(1)) || next.get(2).left != first.get(2).left
                || next.get(4).right != first.get(2).right) return null;
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            int tag = extendedGeometryOffset(words, offsets.get(i));
            List<Cell> row = rows.get(i);
            if (word(words, tag + 1) != (i == 4 ? 15 : 13)
                    || !matchesFieldLine(words, tag, row, first, i == 4, false)
                    || cellText(row.get(2)).isEmpty()) return null;
            lines.add(cellText(row.get(2)));
        }
        String label = joinColumn(rows.subList(0, 5), 1);
        if (label.isEmpty()) return null;
        List<String> entry = java.util.Arrays.asList(label, MarkdownTable.escapeCell(String.join("\n", lines)));
        return new Result(offsets.get(5), MarkdownTable.render(java.util.Arrays.asList(
                java.util.Arrays.asList("", ""), entry), 2), false);
    }

    private static boolean hasFooterRules(int[] words, int tag, boolean bottom) {
        if (word(words, tag + 1) != (bottom ? 23 : 21)
                || !hasRule(words, tag + 5, bottom ? 37 : 35, bottom ? 20 : 0)) return false;
        for (int offset = 9; offset <= 17; offset += 4) {
            if (!hasRule(words, tag + offset, bottom ? 21 : 19, bottom ? 20 : 0)) return false;
        }
        return !bottom || word(words, tag + 21) == 20 && word(words, tag + 22) == 1;
    }

    private static Result readFormFooter(int[] words, int end, List<List<Cell>> rows, List<Integer> offsets) {
        if (rows.size() != 3) return null;
        List<Cell> first = rows.get(0), second = rows.get(1);
        if (first.size() != 5 || !sameSpans(first, second) || !isMarginRow(rows.get(2), first.get(0))
                || !cellText(first.get(0)).isEmpty() || !cellText(second.get(0)).isEmpty()) return null;
        int middle = extendedGeometryOffset(words, offsets.get(1));
        int bottom = extendedGeometryOffset(words, offsets.get(2));
        if (!hasFooterRules(words, middle, false) || !hasFooterRules(words, bottom, true)) return null;
        int top = extendedGeometryOffset(words, offsets.get(0));
        int populated = 0;
        for (int col = 1; col <= 4; col++) {
            int offset = 8 + 4 * (col - 1);
            int expected = width(first.get(col)) + (col == 1 ? 1 : 0);
            if (word(words, top + offset) != expected || word(words, middle + offset) != expected
                    || word(words, bottom + offset) != expected - (col == 4 ? 2 : 0)) return null;
            if (!cellText(first.get(col)).isEmpty()) populated++;
            if (!cellText(second.get(col)).isEmpty()) populated++;
        }
        if (populated < 2) return null;
        return new Result(end, MarkdownTable.render(java.util.Collections.singletonList(
                joinColumns(rows.subList(0, 2), 1, 5)), 4), false);
    }

    private static Result readFinalFormField(int[] words, int start, int end, List<List<Cell>> rows,
            List<Integer> rowStarts) {
        int top = extendedGeometryOffset(words, start);
        if (word(words, top + 1) != 23 || word(words, top + 5) != 23 || word(words, top + 7) != 20
                || word(words, top + 9) != 21 || word(words, top + 11) != 20
                || word(words, top + 13) != 22 || word(words, top + 15) != 20
                || word(words, top + 17) != 21 || word(words, top + 19) != 20
                || end != words.length || rows.size() < 5) return null;
        List<Cell> outer = rows.get(0), first = rows.get(1), last = rows.get(rows.size() - 1);
        if (outer.size() != 1 || !cellText(outer.get(0)).isEmpty() || first.size() != 3
                || !emptySpan(first.get(2), outer.get(0)) || last.size() != 1
                || !emptySpan(last.get(0), outer.get(0))
                || word(words, top + 8) + word(words, top + 12) + 2 != width(first.get(0))
                || word(words, top + 16) + word(words, top + 20) + 2 != width(first.get(1))) return null;
        int bottom = extendedGeometryOffset(words, rowStarts.get(rowStarts.size() - 1));
        if (word(words, bottom + 1) != 15 || word(words, bottom + 5) != 21
                || word(words, bottom + 7) != 20 || word(words, bottom + 8) != width(first.get(0))
                || word(words, bottom + 9) != 21 || word(words, bottom + 11) != 20
                || word(words, bottom + 12) != width(first.get(1))) return null;
        for (int row = 1; row < rows.size() - 1; row++) {
            List<Cell> cells = rows.get(row);
            if (!sameSpans(cells, first) || !cellText(cells.get(2)).isEmpty()) return null;
        }
        List<String> cells = joinColumns(rows.subList(1, rows.size() - 1), 0, 2);
        if (cells.get(0).isEmpty()) return null;
        return new Result(end, MarkdownTable.render(java.util.Arrays.asList(
                java.util.Arrays.asList("", ""), cells), 2), false);
    }

    private static Result readFormFields(int[] words, int start, List<List<Cell>> rows,
            List<Integer> rowStarts) {
        int tag = extendedGeometryOffset(words, start);
        if (word(words, tag + 1) != 17 || word(words, tag + 5) != 22 || word(words, tag + 7) != 20
                || word(words, tag + 9) != 22 || word(words, tag + 11) != 20
                || rows.size() < 6 || rows.get(0).size() != 1) return null;
        Cell margin = rows.get(0).get(0);
        List<Cell> first = rows.get(1);
        if (!cellText(margin).isEmpty() || first.size() != 3 || !emptySpan(first.get(2), margin)
                || word(words, tag + 8) != width(first.get(0))
                || word(words, tag + 12) != width(first.get(1)) - 4) return null;

        List<List<String>> grid = new ArrayList<>();
        grid.add(java.util.Arrays.asList("", ""));
        for (int index = 1; index + 1 < rows.size(); index += 2) {
            List<Cell> row = rows.get(index);
            List<Cell> border = rows.get(index + 1);
            if (row.size() != 3 || cellText(row.get(0)).isEmpty() || !cellText(row.get(2)).isEmpty()
                    || !sameSpans(row, first) || border.size() != 1 || !emptySpan(border.get(0), margin)) {
                return null;
            }
            tag = extendedGeometryOffset(words, rowStarts.get(index + 1));
            boolean leftEdge = word(words, tag + 5) == 23 && word(words, tag + 7) == 20
                    && word(words, tag + 8) == width(first.get(0)) && word(words, tag + 11) == 20;
            boolean closed = leftEdge && word(words, tag + 1) == 15 && word(words, tag + 9) == 21
                    && word(words, tag + 12) == width(first.get(1));
            boolean middle = leftEdge && word(words, tag + 1) == 17 && word(words, tag + 9) == 23
                    && word(words, tag + 12) == width(first.get(1)) - 4;
            if (!closed && !middle) return null;
            grid.add(java.util.Arrays.asList(MarkdownTable.escapeCell(cellText(row.get(0))),
                    MarkdownTable.escapeCell(cellText(row.get(1)))));
            if (closed) {
                if (grid.size() < 3 || index + 2 >= rows.size()) return null;
                List<Cell> following = rows.get(index + 2);
                if (following.size() != 2 || cellText(following.get(0)).isEmpty()
                        || !emptySpan(following.get(1), margin)
                        || following.get(0).left != first.get(0).left
                        || following.get(0).right != first.get(1).right) return null;
                return new Result(rowStarts.get(index + 2), MarkdownTable.render(grid, 2), false);
            }
        }
        return null;
    }

    private static int width(Cell cell) {
        return cell.right - cell.left;
    }

    private static boolean emptySpan(Cell cell, Cell expected) {
        return sameSpan(cell, expected) && cellText(cell).isEmpty();
    }

    private static String cellText(Cell cell) {
        return trimText(cell.text.toString());
    }

    private static String trimText(String text) {
        return text.replaceAll(
                "^[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+|[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+$", "");
    }

    private static int emptyMarginEnd(int[] words, int offset, int width, int margin) {
        if (isRuledCell(words, offset) && Math.abs(words[offset + 4] - margin) <= 1
                && words[offset + 5] == width && word(words, offset + 12) == 14) return offset + 13;
        return -1;
    }

    private static int formRuleEnd(int[] words, int start, int rule, int width, int margin) {
        int length = word(words, start + 2);
        if (!isRuledParagraph(words, start) || !isExtendedRuledParagraph(words, start, length)
                || word(words, start + 4) != 0x8f || word(words, start + 6) != width
                || word(words, start + 8) != 1 || word(words, start + 9) != rule
                || word(words, start + 11) != 36 || word(words, start + length - 7) != width - margin) {
            return -1;
        }
        int p = start + length;
        if (words[p - 10] != rule - 4 || words[p - 9] != 0 || words[p - 8] != 0) return -1;
        if (isRuledCell(words, p) && words[p + 4] == 0 && words[p + 5] == 0) p += 12;
        return emptyMarginEnd(words, p, width, margin);
    }

    private static final class FormText {
        final String text;
        final int end;

        FormText(String text, int end) {
            this.text = text;
            this.end = end;
        }
    }

    private static FormText readFormText(int[] words, int p) {
        StringBuilder plain = new StringBuilder();
        StringBuilder text = new StringBuilder();
        while (word(words, p) >= 0x20 || word(words, p) == 10 || word(words, p) == 0x1c) {
            if (words[p] != 0x1c) {
                plain.append((char) words[p++]);
                continue;
            }
            if (isRuledCell(words, p)) break;
            TextRecords.Ruby ruby = TextRecords.readRuby(words, p);
            if (ruby != null) {
                text.append(MarkdownTable.escapeCell(plain.toString()))
                        .append("<ruby>").append(MarkdownTable.escapeCell(ruby.base))
                        .append("<rt>").append(MarkdownTable.escapeCell(ruby.reading)).append("</rt></ruby>");
                plain.setLength(0);
                p = ruby.end;
            } else {
                int end = visibleFieldEnd(words, p);
                if (end < 0) return null;
                for (int j = p + 19; j < end; j++) plain.append((char) words[j]);
                p = end + 5;
            }
        }
        String tail = plain.toString().replaceAll(
                "^[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+|[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+$", "");
        return new FormText(text.append(MarkdownTable.escapeCell(tail)).toString(), p);
    }

    private static Result readInsetForm(int[] words, int start) {
        int width = word(words, start + 6);
        int margin = width - word(words, start + word(words, start + 2) - 7);
        if (margin <= 0 || margin >= width) return null;
        int p = formRuleEnd(words, start, 38, width, margin);
        if (p < 0) return null;
        List<Cell> spans = new ArrayList<>();
        List<List<String>> grid = new ArrayList<>();
        for (int rule : new int[] {39, 37}) {
            List<String> row = new ArrayList<>();
            boolean firstBand = grid.isEmpty();
            int lines = 0;
            while (isRuledParagraph(words, p) && word(words, p + 4) == 0x8f
                    && word(words, p + 6) == width && word(words, p + 8) == 1 && word(words, p + 9) == 35) {
                int geometry = word(words, p + 5) - 7;
                int count = geometry / 4;
                int length = words[p + 2];
                if (geometry % 4 != 0 || count < 2 || count > 64
                        || !spans.isEmpty() && spans.size() != count
                        || !isExtendedRuledParagraph(words, p, length)
                        || words[p + length - 7] != width - margin) return null;
                int tag = p + 9;
                p += length;
                if (words[p - 10] != 35 || words[p - 9] != 0 || words[p - 8] != 0) return null;
                for (int i = 0; i < count; i++) {
                    int segment = tag + 4 * i;
                    int left = word(words, p + 4), right = word(words, p + 5);
                    int gap = word(words, segment + 3) - (right - left);
                    if (!isRuledCell(words, p)
                            || (words[segment] != 35 && words[segment] != 19)
                            || words[segment + 1] != 0 || words[segment + 2] != 0
                            || right <= left || right >= margin - 1 || gap < 0 || gap > 2
                            || i > 0 && left <= spans.get(i - 1).right) return null;
                    if (firstBand && lines == 0) spans.add(new Cell(left, right, new StringBuilder()));
                    else if (spans.get(i).left != left || spans.get(i).right != right) return null;

                    FormText part = readFormText(words, p + 12);
                    if (part == null) return null;
                    if (lines == 0) row.add(part.text);
                    else if (!part.text.isEmpty()) {
                        String old = row.get(i);
                        row.set(i, old.isEmpty() ? part.text : old + "<br>" + part.text);
                    }
                    p = part.end;
                }
                p = emptyMarginEnd(words, p, width, margin);
                if (p < 0) return null;
                lines++;
            }
            if (lines == 0) return null;
            p = formRuleEnd(words, p, rule, width, margin);
            if (p < 0) return null;
            grid.add(row);
        }
        if (grid.get(0).contains("")) return null;
        return new Result(p, MarkdownTable.render(grid, spans.size()), false);
    }

    private static boolean sameSpan(Cell a, Cell b) {
        return a.left == b.left && a.right == b.right;
    }

    private static boolean hasLabel(List<List<Cell>> heading, int column) {
        for (List<Cell> row : heading) if (!cellText(row.get(column)).isEmpty()) return true;
        return false;
    }

    // Only an interior blank can be split by an underline. Confirm the surrounding columns first.
    private static void restoreSplitBlankFields(List<List<Cell>> rows, List<Integer> boundaries) {
        int start = -1;
        int dataCount = 0;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).size() == 1) continue;
            if (start < 0) start = i;
            if (++dataCount > 5) return;
        }
        if (dataCount != 3 && dataCount != 5) return;
        List<Cell> header = rows.get(start);
        if (header.size() < 3) return;
        boolean multiline = dataCount == 5;
        List<List<Cell>> heading = rows.subList(start, start + (multiline ? 3 : 1));
        if (multiline) {
            if (!boundaries.contains(start) || !boundaries.contains(start + 4)
                    || rows.get(start + 3).size() != 1) return;
            for (List<Cell> line : heading) if (!sameSpans(line, header)) return;
            for (int col = 1; col < header.size(); col++) if (!hasLabel(heading, col)) return;
        } else if (header.stream().filter(cell -> !cellText(cell).isEmpty()).count() < 3) {
            return;
        }
        boolean confirmed = false;
        for (List<Cell> row : rows) {
            if (row.size() == 1 && (!cellText(row.get(0)).isEmpty()
                    || row.get(0).right != header.get(0).right)) return;
            if (row != header && sameSpans(row, header)) confirmed = true;
        }
        if (!confirmed) return;
        for (List<Cell> row : rows) {
            if (row.size() != header.size() + 1) continue;
            int split = 0;
            while (split < header.size() && sameSpan(row.get(split), header.get(split))) split++;
            if (split == 0 || split >= header.size() - 1 || !hasLabel(heading, split)) continue;
            Cell left = row.get(split), right = row.get(split + 1), field = header.get(split);
            if (left.left != field.left || right.right != field.right || right.left - left.right <= 4
                    || !cellText(left).isEmpty() || !cellText(right).isEmpty()
                    || !sameSpans(row.subList(split + 2, row.size()), header.subList(split + 1, header.size()))) continue;
            row.set(split, new Cell(field.left, field.right, new StringBuilder()));
            row.remove(split + 1);
        }
    }

    private static boolean isBlankPair(List<Cell> row) {
        return row.size() == 2 && cellText(row.get(0)).isEmpty() && cellText(row.get(1)).isEmpty();
    }

    // The third rule includes a two-unit break. Both the style and the four widths identify a divider.
    private static boolean isBandDivider(int[] words, int tag, int style, List<Cell> layout) {
        if (word(words, tag + 1) != 25 || word(words, tag + 2) != layout.get(5).right
                || word(words, tag + 17) != 20 || word(words, tag + 18) != 1) return false;
        for (int col = 1; col <= 4; col++) {
            int offset = tag + 5 + 4 * (col - 1) + (col == 4 ? 2 : 0);
            if (word(words, offset) != style || word(words, offset + 1) != 0
                    || word(words, offset + 2) != 20
                    || word(words, offset + 3) != width(layout.get(col)) - (col == 3 ? 2 : 0)) return false;
        }
        return true;
    }

    private static List<Cell> mergeBand(List<List<Cell>> band, List<Cell> layout) {
        if (band.size() < 2) return null;
        List<Cell> merged = new ArrayList<>(4);
        for (int i = 1; i <= 4; i++) {
            Cell span = layout.get(i);
            merged.add(new Cell(span.left, span.right, new StringBuilder()));
        }
        for (List<Cell> row : band) {
            if (row.size() < 3 || !emptySpan(row.get(0), layout.get(0))
                    || !emptySpan(row.get(row.size() - 1), layout.get(5))) return null;
            int column = 0;
            for (int i = 1; i < row.size() - 1; i++) {
                Cell cell = row.get(i);
                while (column < merged.size() && merged.get(column).left < cell.left) column++;
                if (column == merged.size() || !sameSpan(cell, merged.get(column))) return null;
                String text = cellText(cell);
                StringBuilder value = merged.get(column).text;
                if (text.isEmpty()) continue;
                if (value.length() > 0) value.append(' ');
                value.append(text);
            }
        }
        return merged.stream().filter(cell -> cell.text.length() > 0).count() >= 2 ? merged : null;
    }

    private static List<List<Cell>> mergeRuledBands(int[] words, List<List<Cell>> rows, List<Integer> rowStarts) {
        int last = rows.size() - 1;
        if (rows.size() < 8 || !isBlankPair(rows.get(0)) || !isBlankPair(rows.get(last))) return null;
        List<Cell> layout = null;
        for (List<Cell> row : rows) {
            if (row.size() == 6) {
                layout = row;
                break;
            }
        }
        if (layout == null) return null;
        List<List<Cell>> result = new ArrayList<>();
        List<Cell> header = new ArrayList<>();
        for (Cell span : layout.subList(1, 5)) header.add(new Cell(span.left, span.right, new StringBuilder()));
        result.add(header);
        int begin = 0;
        for (int i = 0; i <= last; i++) {
            List<Cell> row = rows.get(i);
            if (row.size() != 2) continue;
            int tag = extendedGeometryOffset(words, rowStarts.get(i));
            int style = i == 0 ? 22 : i == last ? 21 : 23;
            if (!emptySpan(row.get(0), layout.get(0)) || !emptySpan(row.get(1), layout.get(5))
                    || !isBandDivider(words, tag, style, layout)) return null;
            if (i > 0) {
                List<Cell> merged = mergeBand(rows.subList(begin, i), layout);
                if (merged == null) return null;
                result.add(merged);
            }
            begin = i + 1;
        }
        return result.size() >= 3 ? result : null;
    }

    private static boolean sameSpans(List<Cell> a, List<Cell> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!sameSpan(a.get(i), b.get(i))) return false;
        }
        return true;
    }

    private static int visibleFieldEnd(int[] words, int start) {
        int[] control = {0x1c, 0, 12, 0, 7};
        int[] field = {0x1c, 1, 7, 0, 0, 3, 0x1d};
        for (int i = 0; i < control.length; i++) if (word(words, start + i) != control[i]) return -1;
        if (word(words, start + 6) != 0x20d || word(words, start + 8) != 12
                || word(words, start + 9) != 0 || word(words, start + 10) != 0
                || word(words, start + 11) != 0x1f) return -1;
        for (int i = 0; i < field.length; i++) if (word(words, start + 12 + i) != field[i]) return -1;
        int end = start + 19;
        while (word(words, end) >= 0x20) end++;
        return TextRecords.isTextFieldEnd(words, end) && word(words, end + 2) == 0
                && word(words, end + 3) == 1 ? end : -1;
    }

    static int standaloneLine(int[] words, int offset, boolean paragraph) {
        int length = word(words, offset + 2);
        if (!isExtendedRuledParagraph(words, offset, length)) return legacySpacer(words, offset);
        int cell = offset + length;
        int tag = extendedGeometryOffset(words, offset);
        int width = word(words, tag + 2);
        if (!isRuledCell(words, cell) || width <= 0) return -1;
        int left = words[cell + 4], right = words[cell + 5];
        boolean aligned = tag >= offset + 7 && word(words, tag - 3) == 0x24 && word(words, tag - 2) == 1;
        boolean plain = paragraph && tag == offset + 4
                && (word(words, tag + 5) == 19 && word(words, tag + 7) == 0
                    || word(words, tag + 5) == 27 && word(words, tag + 7) == 8)
                && word(words, tag + 6) == 0 && word(words, tag + 8) == width - 4
                && word(words, tag + 9) == 19 && word(words, tag + 10) == 0;
        boolean padded = (aligned || plain) && word(words, tag + 1) == 9
                && left == 2 && right == width - 2 && right > left;
        if (!padded && (left != 0 || right != width)) return -1;
        int end = cell + 12;
        while (word(words, end) >= 0x20 || padded && word(words, end) == 10) end++;
        return word(words, end) == 14 ? cell : -1;
    }

    private static int legacySpacer(int[] words, int offset) {
        int tag = offset + 12;
        int cell = offset + 27;
        int width = word(words, tag + 2);
        if (!isRuledParagraph(words, offset) || word(words, offset + 2) != 27
                || word(words, tag) != 0x8f || word(words, tag + 1) != 7 || width <= 0
                || word(words, tag + 5) != 8 || word(words, tag + 6) != width - 3
                || word(words, tag + 9) != 0xffff || word(words, tag + 11) != 27
                || word(words, tag + 13) != 0x10) return -1;
        return isRuledCell(words, cell) && words[cell + 4] == 0 && words[cell + 5] == width
                && word(words, cell + 12) == 10 && word(words, cell + 13) == 14 ? cell : -1;
    }

    private RuledTable() {}

    private static int word(int[] words, int offset) {
        return offset >= 0 && offset < words.length ? words[offset] : -1;
    }

    static boolean isRuledParagraph(int[] words, int offset) {
        int length = word(words, offset + 2);
        if (word(words, offset) != 0x1c || word(words, offset + 1) != 0x10
                || length < 17 || word(words, offset + length - 1) != 0x1f) return false;
        if (words[offset + 5] == 1 && words[offset + 7] == 2 && words[offset + 8] == 3
                && words[offset + 12] == 0x8f) return true;
        return isExtendedRuledParagraph(words, offset, length);
    }

    private static boolean isExtendedRuledParagraph(int[] words, int offset, int length) {
        if (word(words, offset + length - 4) != length
                || word(words, offset + length - 2) != 0x10) return false;
        int tag = extendedGeometryOffset(words, offset);
        int geometryLength = word(words, tag + 1);
        int terminator = offset + length - 6;
        return word(words, tag) == 0x8f && geometryLength >= 5
                && tag + 2 + geometryLength == terminator
                && word(words, terminator) == 0xffff && word(words, terminator + 1) == 0;
    }

    private static int extendedGeometryOffset(int[] words, int offset) {
        int tag = offset + 4;
        if (word(words, tag) == 2 && word(words, tag + 1) == 3 && word(words, tag + 2) == 0
                && word(words, tag + 3) == 76 && word(words, tag + 4) == 0) tag += 5;
        if (word(words, tag) == 0x20 && word(words, tag + 1) == 4) {
            tag += 6;
            if (word(words, tag) != 0x24) return tag;
        }
        int count = word(words, tag + 1);
        int alignment = word(words, tag + 2);
        if (word(words, tag) == 0x24 && count == 1 && alignment >= 0 && alignment <= 2) tag += 3;
        else if (word(words, tag) == 0x2a && (count == 4 || count == 6)) tag += 2 + count;
        return tag;
    }

    static boolean isRuledCell(int[] words, int offset) {
        int flags = word(words, offset + 6);
        return word(words, offset) == 0x1c && word(words, offset + 1) == 0x30
                && word(words, offset + 2) == 12 && (flags == 0xff || flags == 1)
                && word(words, offset + 11) == 0x1f;
    }

    static boolean isRecoverableRuledCell(int[] words, int offset) {
        if (word(words, offset) != 0x1c || word(words, offset + 1) != 0x30
                || word(words, offset + 2) != 12 || offset + 12 >= words.length) return false;
        int closing = words[offset + 11], next = words[offset + 12];
        return words[offset + 3] == 0 && words[offset + 4] < words[offset + 5]
                && words[offset + 6] == 0xff && words[offset + 7] == 0 && words[offset + 8] == 12
                && words[offset + 9] == 0 && words[offset + 10] == 0x30
                && ((closing >= 0x20 && closing == next)
                    || (closing == 0x25cb && next == 0x3000)
                    || (closing == 10 && next >= 0x3000));
    }

    static boolean isEmptyRuledBoundary(int[] words, int offset) {
        int next = word(words, offset + 12);
        return isRuledCell(words, offset) && words[offset + 4] == 0 && words[offset + 5] == 0
                && (next == 14 || next == 12);
    }
}
