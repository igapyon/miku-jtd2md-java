package jp.igapyon.mikujtd2md;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import jp.igapyon.mikujtd2md.cfb.JtdContainer;

final class Images {
    private static final int[] JPEG_START = {0xff, 0xd8, 0xff};
    private static final int[] JPEG_END = {0xff, 0xd9};
    private static final int[] PNG_START = {0x89, 0x50, 0x4e, 0x47, 13, 10, 26, 10};
    private static final int[] PNG_END = {0, 0, 0, 0, 0x49, 0x45, 0x4e, 0x44, 0xae, 0x42, 0x60, 0x82};

    private Images() {}

    static List<JtdImage> extract(JtdContainer container, Function<JtdImage, String> path,
            Map<Long, String> paths, List<String> warnings) throws IOException {
        Map<Long, String[]> candidates = new TreeMap<>();
        for (String[] stream : container.findEmbeddingContents()) {
            long number;
            try {
                number = Long.parseLong(stream[1].substring("Embedding ".length()));
            } catch (NumberFormatException e) {
                continue;
            }
            if (number <= 9007199254740991L) candidates.put(number - 1, stream);
        }
        List<JtdImage> images = new ArrayList<>();
        for (Map.Entry<Long, String[]> candidate : candidates.entrySet()) {
            long index = candidate.getKey();
            String[] stream = candidate.getValue();
            byte[] bytes = JtdConverter.readStream(container, stream[2], stream[0], stream[1]);
            JtdImage image = read(index, bytes, "jpg", JPEG_START, JPEG_END);
            if (image == null) image = read(index, bytes, "png", PNG_START, PNG_END);
            if (image == null) {
                warnings.add("Embedding " + (index + 1) + " has an unsupported or incomplete image payload.");
                continue;
            }
            images.add(image);
            paths.put(index, path.apply(image));
        }
        return images;
    }

    private static JtdImage read(long index, byte[] bytes, String extension, int[] start, int[] end) {
        int offset = 4;
        while (offset <= bytes.length - start.length && !matches(bytes, offset, start)) offset++;
        if (offset > bytes.length - start.length) return null;
        long length = 0;
        for (int i = 0; i < 4; i++) length |= (long) (bytes[offset - 4 + i] & 255) << (i * 8);
        if (length < start.length + end.length || length > bytes.length - offset) return null;
        int limit = offset + (int) length;
        if (!matches(bytes, limit - end.length, end)) return null;
        return new JtdImage(index, extension, Arrays.copyOfRange(bytes, offset, limit));
    }

    private static boolean matches(byte[] bytes, int offset, int[] signature) {
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[offset + i] & 255) != signature[i]) return false;
        }
        return true;
    }
}
