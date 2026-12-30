package jp.igapyon.mikujtd2md;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static jp.igapyon.mikujtd2md.Binary.u32;

final class Notes {
    private Notes() {}

    static Map<Integer, String> read(byte[] bytes) {
        Map<Integer, String> notes = new LinkedHashMap<>();
        if (bytes.length < 10 || u32(bytes, 0) != 0x00020002) return notes;
        int count = u16(bytes, 8);
        int offset = 10;
        for (int index = 0; index < count && offset <= bytes.length - 154; index++) {
            int id = u16(bytes, offset);
            long end = offset + 6L + u32(bytes, offset + 2);
            int textStart = offset + 154;
            if (end < textStart || end > bytes.length) break;
            long units = u32(bytes, offset + 149);
            if (u32(bytes, offset + 141) == 0xe3 && u32(bytes, offset + 145) == 45
                    && units <= (end - textStart) / 2) {
                String text = new String(bytes, textStart, (int) units * 2, StandardCharsets.UTF_16LE)
                        .replaceAll("\\r\\n?", "\n")
                        .replaceAll("^[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+|[\\s\\p{Zs}\\u2028\\u2029\\uFEFF]+$", "")
                        .replaceAll("[\\x00-\\x09\\x0B-\\x1F]", "");
                if (!text.isEmpty()) notes.put(id, text);
            }
            offset = (int) end;
        }
        return notes;
    }

    private static int u16(byte[] bytes, int offset) {
        return ((bytes[offset] & 255) << 8) | (bytes[offset + 1] & 255);
    }
}
