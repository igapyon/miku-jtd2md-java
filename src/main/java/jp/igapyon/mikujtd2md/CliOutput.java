package jp.igapyon.mikujtd2md;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

final class CliOutput {
    private CliOutput() {}

    private static String imageFilename(JtdImage image) {
        return "image" + (image.getIndex() + 1) + "." + image.getExtension();
    }

    static String imagePath(JtdImage image, Path assets, Path output) {
        Path target = assets.toAbsolutePath().normalize().resolve(imageFilename(image));
        Path parent = output == null ? Paths.get("").toAbsolutePath()
                : output.toAbsolutePath().normalize().getParent();
        List<String> segments = new ArrayList<>();
        for (Path component : parent.relativize(target)) {
            segments.add(encodeSegment(component.toString()));
        }
        return String.join("/", segments);
    }

    private static String encodeSegment(String text) {
        StringBuilder result = new StringBuilder();
        String safe = "-_.!~*'";
        String hex = "0123456789ABCDEF";
        for (byte raw : text.getBytes(StandardCharsets.UTF_8)) {
            int c = raw & 255;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9'
                    || safe.indexOf(c) >= 0) result.append((char) c);
            else result.append('%').append(hex.charAt(c >>> 4)).append(hex.charAt(c & 15));
        }
        return result.toString();
    }

    private static String quote(String text) {
        StringBuilder result = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '\\': result.append("\\\\"); break;
                case '"': result.append("\\\""); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                case '\b': result.append("\\b"); break;
                case '\f': result.append("\\f"); break;
                default:
                    if (c < 32) result.append(String.format("\\u%04x", (int) c));
                    else result.append(c);
            }
        }
        return result.append('"').toString();
    }

    static String addFrontMatter(String markdown, Path input, String version) {
        return "---\ntitle: " + quote(input.getFileName().toString())
                + "\ntype: converted\nconversion:\n  tool: miku-jtd2md\n  version: "
                + quote(version) + "\n---\n\n" + markdown;
    }

    static String summary(String markdown, List<String> warnings, List<String> notices) {
        StringBuilder report = new StringBuilder("markdownBytes: ").append(utf8(markdown).length)
                .append("\nwarnings: ").append(warnings.size()).append('\n');
        for (String notice : notices) report.append("Notice: ").append(notice).append('\n');
        for (String warning : warnings) report.append("Warning: ").append(warning).append('\n');
        return report.toString();
    }

    static void writeFiles(CliArgs args, String markdown, String report, List<JtdImage> images)
            throws IOException {
        List<Path> created = new ArrayList<>();
        Path createdAssets = null;
        try {
            if (args.assets != null) {
                Path folder = args.assets.toAbsolutePath().normalize();
                Files.createDirectories(folder.getParent());
                Files.createDirectory(folder);
                createdAssets = folder;
                List<String> entries = new ArrayList<>();
                for (JtdImage image : images) {
                    String name = imageFilename(image);
                    byte[] data = image.getData();
                    writeNew(folder.resolve(name), data, created);
                    entries.add("    {\n      \"kind\": \"image\",\n      \"sourcePath\": "
                            + quote("EmbedItems/Embedding " + (image.getIndex() + 1) + "/Contents")
                            + ",\n      \"path\": " + quote(name) + ",\n      \"mediaType\": "
                            + quote(image.getExtension().equals("jpg") ? "image/jpeg" : "image/png")
                            + ",\n      \"size\": " + data.length + "\n    }");
                }
                String manifest = "{\n  \"version\": 1,\n  \"assets\": "
                        + (entries.isEmpty() ? "[]" : "[\n" + String.join(",\n", entries) + "\n  ]") + "\n}\n";
                writeNew(folder.resolve("manifest.json"), utf8(manifest), created);
            }
            if (args.output != null) writeNew(args.output, utf8(markdown), created);
            if (args.summaryPath != null) writeNew(args.summaryPath, utf8(report), created);
        } catch (IOException | RuntimeException error) {
            for (int i = created.size() - 1; i >= 0; i--) cleanup(created.get(i), error);
            if (createdAssets != null) cleanup(createdAssets, error);
            throw error;
        }
    }

    private static void cleanup(Path path, Exception original) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException | RuntimeException error) {
            original.addSuppressed(error);
        }
    }

    private static void writeNew(Path path, byte[] bytes, List<Path> created) throws IOException {
        Files.createDirectories(path.toAbsolutePath().getParent());
        try (OutputStream file = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            created.add(path);
            file.write(bytes);
        }
    }

    static byte[] utf8(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }
}
