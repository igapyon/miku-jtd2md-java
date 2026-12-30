package jp.igapyon.mikujtd2md;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jp.igapyon.mikujtd2md.cfb.JtdContainer;

import static jp.igapyon.mikujtd2md.Binary.u32;

final class Frames {
    static final String HORIZONTAL_NOTICE = "Horizontal vector lines are represented by short text strokes "
            + "at their body references; size and position are approximate.";

    private Frames() {}

    static List<byte[]> frameRecords(byte[] buffer) {
        List<byte[]> records = new ArrayList<>();
        for (int offset = 8; offset <= buffer.length - 4;) {
            int type = u16(buffer, offset);
            int length = u16(buffer, offset + 2);
            if (length == 0) break;
            if (length > buffer.length - offset - 4) throw new IllegalArgumentException("Truncated frame");
            int end = offset + 4 + length;
            if (type == 0x102 && length >= 6) records.add(Arrays.copyOfRange(buffer, offset, end));
            offset = end;
        }
        return records;
    }

    static Set<Integer> readFigureLines(JtdContainer file, int[] words, List<String> notices,
            List<String> warnings) throws IOException {
        byte[] vectors = JtdConverter.readOptionalStream(file, "FDMVector", "FigureData", "main_data");
        if (vectors.length == 0) return Collections.emptySet();
        Map<Long, byte[]> figures = new LinkedHashMap<>();
        try {
            for (byte[] record : frameRecords(JtdConverter.readOptionalStream(file, "Frame"))) {
                if (record.length >= 42 && u16(record, 8) == 4) figures.put(u32(record, 4), record);
            }
        } catch (IllegalArgumentException error) {
            warnings.add("Vector data is present but the frame stream is truncated; check drawings in the source.");
            return Collections.emptySet();
        }
        if (figures.isEmpty()) return Collections.emptySet();

        byte[] index = JtdConverter.readOptionalStream(file, "FDMIndex", "FigureData", "main_data");
        Set<Long> strokes = horizontalStrokes(figures, vectors, index);
        Set<Integer> lines = new HashSet<>();
        Set<String> omitted = new LinkedHashSet<>();
        for (int i = 0; i < words.length; i++) {
            if (!EmbeddedReference.matches(words, i)) continue;
            long id = words[i + 8] + words[i + 9] * 65536L;
            if (!figures.containsKey(id)) continue;
            if (strokes.contains(id)) lines.add(i);
            else omitted.add(Long.toString(id));
        }
        if (!omitted.isEmpty()) {
            String ids = String.join(", ", omitted);
            if (vectors.length >= 6 && u32(vectors, 0) == 0x01000160 && u16(vectors, 4) > vectors.length) {
                warnings.add("Vector record is truncated (frame IDs: " + ids + "); check the source document.");
            } else {
                notices.add("Unsupported vector drawings skipped (frame IDs: " + ids + ").");
            }
        }
        return lines;
    }

    private static Set<Long> horizontalStrokes(Map<Long, byte[]> frames, byte[] vectors, byte[] index) {
        int count = frames.size();
        if (index.length != 26L + count * 22L || vectors.length != count * 32L
                || u16(index, 0) != 0x030b || u32(index, 22) != count) return Collections.emptySet();
        Set<Long> seen = new HashSet<>();
        Set<Long> strokes = new HashSet<>();
        for (Map.Entry<Long, byte[]> entry : frames.entrySet()) {
            byte[] frame = entry.getValue();
            long ordinal = u32(frame, 10);
            if (ordinal == 0 || ordinal > count || !seen.add(ordinal)) return Collections.emptySet();
            int position = 26 + ((int) ordinal - 1) * 22;
            int offset = ((int) ordinal - 1) * 32;
            if (u32(index, position) != offset || u16(index, position + 4) != 0x100) continue;
            if (u32(vectors, offset) != 0x01000160 || u16(vectors, offset + 4) != 32
                    || u16(vectors, offset + 6) != 0 || u16(vectors, offset + 8) != 8
                    || u32(vectors, offset + 20) != u32(vectors, offset + 28)) continue;
            long left = (int) u32(vectors, offset + 16);
            long right = (int) u32(vectors, offset + 24);
            long y = (int) u32(vectors, offset + 20);
            long width = u32(frame, 34);
            long height = u32(frame, 38);
            if (right > left && width == Math.round((right - left + 8) * 2.5)
                    && height == 20 && width >= height * 10
                    && (int) u32(index, position + 6) == left - 4
                    && (int) u32(index, position + 10) == right + 4
                    && (int) u32(index, position + 14) == y - 4
                    && (int) u32(index, position + 18) == y + 4) {
                strokes.add(entry.getKey());
            }
        }
        return strokes;
    }

    private static int u16(byte[] bytes, int offset) {
        return ((bytes[offset] & 255) << 8) | (bytes[offset + 1] & 255);
    }
}
