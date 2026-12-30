package jp.igapyon.mikujtd2md;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.function.Function;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import jp.igapyon.mikujtd2md.cfb.JtdContainer;

/** Converts a JTD body to Markdown. */
public final class JtdConverter {
    private static final long MAX_INPUT = 64L * 1024 * 1024;

    private JtdConverter() {}

    public static String convertBody(Path file) throws IOException {
        return convert(file, null).getMarkdown();
    }

    public static final class Result {
        private final String markdown;
        private final List<JtdImage> images;
        private final List<String> warnings;
        private final List<String> notices;

        private Result(String markdown, List<JtdImage> images, List<String> warnings, List<String> notices) {
            this.markdown = markdown;
            this.images = Collections.unmodifiableList(images);
            this.warnings = Collections.unmodifiableList(warnings);
            this.notices = Collections.unmodifiableList(notices);
        }

        public String getMarkdown() { return markdown; }
        public List<JtdImage> getImages() { return images; }
        public List<String> getWarnings() { return warnings; }
        public List<String> getNotices() { return notices; }
    }

    public static Result convert(Path file, Function<JtdImage, String> imagePath) throws IOException {
        if (Files.size(file) > MAX_INPUT) throw new IOException("Input exceeds 64 MiB limit");
        try (JtdContainer container = openContainer(file)) {
            byte[][] parts = TextStream.unpack(readDocumentText(container));
            int[] words = TextStream.textUnits(parts);
            Map<Integer, String> notes = container.hasStream("Note")
                    ? Notes.read(readStream(container, "Note")) : Collections.emptyMap();
            Map<Long, String> imagePaths = new LinkedHashMap<>();
            List<String> warnings = new ArrayList<>();
            List<JtdImage> images = imagePath == null ? Collections.emptyList()
                    : Images.extract(container, imagePath, imagePaths, warnings);
            List<String> notices = new ArrayList<>();
            Set<Integer> figureLines = Frames.readFigureLines(container, words, notices, warnings);
            TextBoxes.Result boxes = TextBoxes.render(container, words, warnings);
            String markdown = MarkdownRenderer.renderMarkdown(words,
                    TextStream.readCharacterStyles(parts, words.length), notes, imagePaths, figureLines, boxes, warnings) + boxes.appended;
            if (!figureLines.isEmpty()) notices.add(Frames.HORIZONTAL_NOTICE);
            return new Result(markdown, images, warnings, notices);
        }
    }

    private static JtdContainer openContainer(Path file) throws IOException {
        try {
            return new JtdContainer(file);
        } catch (IOException | IllegalArgumentException e) {
            throw new IOException("Invalid or unsupported compound file", e);
        }
    }

    private static byte[] readDocumentText(JtdContainer container) throws IOException {
        if (container.hasStream("DocumentText")) return readStream(container, "DocumentText");
        List<String[]> sheets = container.findDocumentSheets();
        if (sheets.size() > 1) throw new IOException("Multiple document sheets are unsupported");
        if (sheets.isEmpty()) {
            throw new IOException("DocumentText stream not found; compressed or unsupported JTD");
        }
        if (container.hasSeparateLayoutResources()) {
            throw new IOException("Document sheets with separate layout resources are unsupported");
        }
        String[] path = sheets.get(0);
        return readStream(container, path[3], path[0], path[1], path[2]);
    }

    static byte[] readOptionalStream(JtdContainer container, String name, String... storagePath)
            throws IOException {
        return container.hasStream(name, storagePath) ? readStream(container, name, storagePath) : new byte[0];
    }

    static byte[] readStream(JtdContainer container, String name, String... storagePath)
            throws IOException {
        try (InputStream input = container.openStream(name, storagePath)) {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = input.read(buffer)) != -1) bytes.write(buffer, 0, read);
            return bytes.toByteArray();
        }
    }
}
