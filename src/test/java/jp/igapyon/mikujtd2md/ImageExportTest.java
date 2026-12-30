package jp.igapyon.mikujtd2md;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import javax.imageio.ImageIO;

import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ImageExportTest {
    @TempDir Path dir;

    private static byte[] image(String format) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), format, bytes));
        return bytes.toByteArray();
    }

    // A single 256-byte block, containing two inline references separated by visible text.
    private static byte[] documentText() {
        ByteBuffer store = ByteBuffer.allocate(20 + 256 + 24);
        store.put("SsmgV.01".getBytes(StandardCharsets.US_ASCII)).putInt(1).putInt(256).putInt(1);
        store.put("TextV.01".getBytes(StandardCharsets.US_ASCII));
        int countOffset = store.position();
        store.putInt(0);
        int start = store.position();
        store.putChar('A');
        for (int index = 0; index < 2; index++) {
            int[] ref = {28, 0, 14, 0, 48, 65535, 0x507, 18, index, 0, 14, 0, 0, 31};
            for (int word : ref) store.putShort((short) word);
            store.putChar(index == 0 ? 'B' : 'C');
        }
        store.putInt(countOffset, (store.position() - start) / 2);
        int size = store.position() - 20;
        store.position(20 + 256);
        store.putLong(0).putInt(size).putInt(1).putInt(1).putInt(0);
        return store.array();
    }

    private Path document(byte[] jpeg, byte[] png) throws IOException {
        Path file = dir.resolve("sample.jtd");
        try (POIFSFileSystem fs = new POIFSFileSystem(); OutputStream out = Files.newOutputStream(file)) {
            fs.getRoot().createDocument("DocumentText", new ByteArrayInputStream(documentText()));
            DirectoryEntry items = fs.getRoot().createDirectory("EmbedItems");
            int number = 0;
            for (byte[] data : Arrays.asList(jpeg, png)) {
                byte[] payload = ByteBuffer.allocate(4 + data.length).order(ByteOrder.LITTLE_ENDIAN)
                        .putInt(data.length).put(data).array();
                DirectoryEntry entry = items.createDirectory("Embedding " + (++number));
                entry.createDocument("Contents", new ByteArrayInputStream(payload));
            }
            fs.writeFilesystem(out);
        }
        return file;
    }

    private JtdConverter.Result export(Path input) throws IOException {
        Path assets = dir.resolve("images (export)");
        Path output = dir.resolve("doc/result.md");
        CliArgs args = CliArgs.parse(new String[] {input.toString(), "--out", output.toString(),
                "--assets-dir", assets.toString(), "--summary-out", dir.resolve("report.txt").toString()});
        JtdConverter.Result result = JtdConverter.convert(input, img -> CliOutput.imagePath(img, assets, output));
        String report = CliOutput.summary(result.getMarkdown(), result.getWarnings(), result.getNotices());
        CliOutput.writeFiles(args, result.getMarkdown(), report, result.getImages());
        return result;
    }

    private String read(String path) throws IOException {
        return new String(Files.readAllBytes(dir.resolve(path)), StandardCharsets.UTF_8);
    }

    @Test void exportsBothFormatsInReadingOrder() throws IOException {
        byte[] jpg = image("jpg"), png = image("png");
        JtdConverter.Result result = export(document(jpg, png));
        assertTrue(result.getWarnings().isEmpty());
        assertEquals("A![](../images%20%28export%29/image1.jpg)B![](../images%20%28export%29/image2.png)C\n",
                read("doc/result.md"));
        assertArrayEquals(jpg, Files.readAllBytes(dir.resolve("images (export)/image1.jpg")));
        assertArrayEquals(png, Files.readAllBytes(dir.resolve("images (export)/image2.png")));
        String manifest = read("images (export)/manifest.json");
        assertTrue(manifest.contains("\"mediaType\": \"image/jpeg\""));
        assertTrue(manifest.contains("\"mediaType\": \"image/png\""));
        assertTrue(manifest.contains("\"size\": " + jpg.length + "\n"));
        assertTrue(manifest.contains("\"size\": " + png.length + "\n"));
    }

    @Test void preservesSecondImageNumberWhenFirstIsIncomplete() throws IOException {
        byte[] jpg = image("jpg"), png = image("png");
        jpg[jpg.length - 1] ^= 0xff;
        JtdConverter.Result result = export(document(jpg, png));
        assertEquals(Collections.singletonList("Embedding 1 has an unsupported or incomplete image payload."),
                result.getWarnings());
        assertEquals("AB![](../images%20%28export%29/image2.png)C\n", read("doc/result.md"));
        assertFalse(Files.exists(dir.resolve("images (export)/image1.jpg")));
        assertArrayEquals(png, Files.readAllBytes(dir.resolve("images (export)/image2.png")));
        String manifest = read("images (export)/manifest.json");
        assertTrue(manifest.contains("\"sourcePath\": \"EmbedItems/Embedding 2/Contents\""));
        assertTrue(manifest.contains("\"path\": \"image2.png\""));
        assertFalse(manifest.contains("image1.jpg"));
        assertTrue(read("report.txt").contains("Warning: " + result.getWarnings().get(0)));
    }

    @Test void skipsDamagedPngAndLeavesPlainTextIntact() throws IOException {
        byte[] png = image("png");
        png[png.length - 1] ^= 0xff;
        Path input = document(image("jpg"), png);
        assertEquals("ABC\n", JtdConverter.convertBody(input));
        JtdConverter.Result result = export(input);
        assertEquals(Collections.singletonList("Embedding 2 has an unsupported or incomplete image payload."),
                result.getWarnings());
        assertEquals("A![](../images%20%28export%29/image1.jpg)BC\n", read("doc/result.md"));
        assertFalse(Files.exists(dir.resolve("images (export)/image2.png")));
        assertFalse(read("images (export)/manifest.json").contains("image2.png"));
    }

    @Test void keepsExistingMarkdownWhenImagesWereAlreadyWritten() throws IOException {
        Path input = document(image("jpg"), image("png"));
        Path output = dir.resolve("doc/result.md");
        Files.createDirectories(output.getParent());
        Files.write(output, "original".getBytes(StandardCharsets.UTF_8));
        assertThrows(FileAlreadyExistsException.class, () -> export(input));
        assertEquals("original", read("doc/result.md"));
        assertFalse(Files.exists(dir.resolve("images (export)")));
        assertFalse(Files.exists(dir.resolve("report.txt")));
    }

    @Test void leavesExistingAssetsAndTheirContentsAlone() throws IOException {
        Path input = document(image("jpg"), image("png"));
        Path assets = Files.createDirectory(dir.resolve("images (export)"));
        Files.write(assets.resolve("manifest.json"), "original".getBytes(StandardCharsets.UTF_8));
        assertThrows(FileAlreadyExistsException.class, () -> export(input));
        assertEquals("original", read("images (export)/manifest.json"));
        assertFalse(Files.exists(assets.resolve("image1.jpg")));
        assertFalse(Files.exists(dir.resolve("doc/result.md")));
        assertFalse(Files.exists(dir.resolve("report.txt")));
    }

    @Test void rollsBackOnlyNewOutputsWhenReportExists() throws IOException {
        Path input = document(image("jpg"), image("png"));
        Files.write(dir.resolve("report.txt"), "original".getBytes(StandardCharsets.UTF_8));
        assertThrows(FileAlreadyExistsException.class, () -> export(input));
        assertEquals("original", read("report.txt"));
        assertFalse(Files.exists(dir.resolve("doc/result.md")));
        assertFalse(Files.exists(dir.resolve("images (export)")));
    }
}
