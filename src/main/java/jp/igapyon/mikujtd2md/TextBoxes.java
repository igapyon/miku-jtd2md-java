package jp.igapyon.mikujtd2md;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import jp.igapyon.mikujtd2md.cfb.JtdContainer;

import static jp.igapyon.mikujtd2md.Binary.u32;

final class TextBoxes {
    private TextBoxes() {}

    static final class Result {
        final String appended;
        final int offset;
        final String table;

        Result(String appended, int offset, String table) {
            this.appended = appended;
            this.offset = offset;
            this.table = table;
        }
    }

    private static final class Frame {
        final long index, x, y, width, height;

        Frame(byte[] record) {
            index = u32(record, 4);
            x = (int) u32(record, 26);
            y = (int) u32(record, 30);
            width = u32(record, 34);
            height = u32(record, 38);
        }
    }

    private static final class Grid {
        final String markdown;
        final boolean fillsFrame;

        Grid(String markdown, boolean fillsFrame) {
            this.markdown = markdown;
            this.fillsFrame = fillsFrame;
        }
    }

    static Result render(JtdContainer file, int[] words, List<String> warnings) {
        try {
            List<String> boxes = extractTexts(file);
            List<String> visible = new ArrayList<>();
            for (String box : boxes) {
                if (!box.isEmpty()) visible.add(MarkdownText.escape(box));
            }
            if (visible.isEmpty()) return new Result("", -1, null);

            List<Frame> frames = new ArrayList<>();
            for (byte[] record : Frames.frameRecords(JtdConverter.readOptionalStream(file, "Frame"))) {
                if (record.length >= 42 && record[8] == 0 && record[9] == 2) {
                    frames.add(new Frame(record));
                }
            }
            Grid grid = renderGrid(boxes, frames);
            if (grid == null) {
                warnings.add("Text boxes are appended in storage order; their original position and table structure are not preserved.");
                return new Result("\n" + String.join("\n\n", visible) + "\n", -1, null);
            }
            if (!grid.fillsFrame) warnings.add("The text box grid does not cover the frame; check the outer rows and columns.");
            for (int i = 0; i < frames.size(); i++) {
                if (frames.get(i).index != i) {
                    warnings.add("Text box frame order is uncertain; check the assignment of text to cells.");
                    break;
                }
            }
            int offset = EmbeddedReference.findOnly(words);
            if (offset < 0 || words[offset + 8] != 0 || words[offset + 9] != 0
                    || file.hasStream("EmbeddingInfo", "EmbedItems")) {
                warnings.add("A text box table was appended at the end because its body reference could not be identified.");
                return new Result("\n" + grid.markdown, -1, null);
            }
            return new Result("", offset, grid.markdown);
        } catch (IOException | IllegalArgumentException error) {
            warnings.add("Text boxes could not be extracted and may be missing.");
            return new Result("", -1, null);
        }
    }

    private static List<String> extractTexts(JtdContainer file) throws IOException {
        List<String> boxes = new ArrayList<>();
        if (!file.hasStream("LayoutBoxText")) return boxes;
        byte[][] parts = TextStream.unpack(JtdConverter.readStream(file, "LayoutBoxText"));
        for (byte[] part : parts) {
            if (part == null || !TextStream.signature(part, "TextV.01")) {
                boxes.add("");
            } else {
                String text = MarkdownRenderer.renderPlainText(TextStream.textUnits(new byte[][] {part}));
                boxes.add(text.replaceAll("^[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+|[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+$", ""));
            }
        }
        return boxes;
    }

    private static Grid renderGrid(List<String> texts, List<Frame> frames) {
        if (texts.size() < 3 || texts.size() != frames.size() || !texts.get(0).isEmpty()) return null;
        Frame parent = frames.get(0);
        TreeSet<Long> xEdges = new TreeSet<>();
        TreeSet<Long> yEdges = new TreeSet<>();
        for (int i = 1; i < frames.size(); i++) {
            Frame cell = frames.get(i);
            if (cell.width == 0 || cell.height == 0 || cell.x < 0 || cell.y < 0
                    || cell.x + cell.width > parent.width || cell.y + cell.height > parent.height) return null;
            xEdges.add(cell.x);
            xEdges.add(cell.x + cell.width);
            yEdges.add(cell.y);
            yEdges.add(cell.y + cell.height);
        }
        if (xEdges.size() < 3 || yEdges.size() < 3 || xEdges.size() > 65 || yEdges.size() > 65) return null;

        List<Long> xs = new ArrayList<>(xEdges);
        List<Long> ys = new ArrayList<>(yEdges);
        String[][] rows = new String[ys.size() - 1][xs.size() - 1];
        for (int i = 1; i < frames.size(); i++) {
            Frame cell = frames.get(i);
            int x = xs.indexOf(cell.x), y = ys.indexOf(cell.y);
            int right = xs.indexOf(cell.x + cell.width), bottom = ys.indexOf(cell.y + cell.height);
            for (int row = y; row < bottom; row++) {
                for (int column = x; column < right; column++) {
                    if (rows[row][column] != null) return null;
                    if (column > x) rows[row][column] = "←M←";
                    else if (row > y) rows[row][column] = "↑M↑";
                    else rows[row][column] = MarkdownTable.escapeCell(texts.get(i));
                }
            }
        }
        List<List<String>> grid = new ArrayList<>();
        for (String[] row : rows) {
            List<String> cells = Arrays.asList(row);
            if (cells.contains(null)) return null;
            grid.add(cells);
        }
        boolean fillsFrame = xEdges.first() == 0 && yEdges.first() == 0
                && xEdges.last() == parent.width && yEdges.last() == parent.height;
        return new Grid(MarkdownTable.render(grid, xs.size() - 1) + "\n", fillsFrame);
    }
}
