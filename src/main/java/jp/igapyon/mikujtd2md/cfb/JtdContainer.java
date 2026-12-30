package jp.igapyon.mikujtd2md.cfb;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Pattern;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

/** Read-only access to the named streams of a JTD compound file. */
public final class JtdContainer implements AutoCloseable {
    private final POIFSFileSystem fileSystem;

    public JtdContainer(Path file) throws IOException {
        fileSystem = new POIFSFileSystem(file.toFile(), true);
    }

    public boolean hasStream(String name, String... storagePath) throws IOException {
        DirectoryEntry directory = fileSystem.getRoot();
        for (String storage : storagePath) {
            if (!directory.hasEntry(storage)) return false;
            Entry entry = directory.getEntry(storage);
            if (!entry.isDirectoryEntry()) return false;
            directory = (DirectoryEntry) entry;
        }
        return directory.hasEntry(name) && directory.getEntry(name).isDocumentEntry();
    }

    private static final Pattern SHEET = Pattern.compile("DOCS_[0-9]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern LAYOUT_RESOURCE = Pattern.compile(
            "Frame|Note|LayoutBoxText|FigureData|EmbedItems", Pattern.CASE_INSENSITIVE);

    public List<String[]> findDocumentSheets() {
        List<String[]> paths = new ArrayList<>();
        for (Entry objects : fileSystem.getRoot()) {
            if (!objects.getName().equalsIgnoreCase("ObjectSheets") || !objects.isDirectoryEntry()) continue;
            for (Entry sheets : (DirectoryEntry) objects) {
                if (!sheets.getName().equalsIgnoreCase("DocSheet") || !sheets.isDirectoryEntry()) continue;
                for (Entry sheet : (DirectoryEntry) sheets) {
                    if (!sheet.isDirectoryEntry() || !SHEET.matcher(sheet.getName()).matches()) continue;
                    for (Entry entry : (DirectoryEntry) sheet) {
                        if (entry.isDocumentEntry() && entry.getName().equalsIgnoreCase("DocumentText")) {
                            paths.add(new String[] {
                                objects.getName(), sheets.getName(), sheet.getName(), entry.getName()
                            });
                        }
                    }
                }
            }
        }
        return paths;
    }

    private static final Pattern EMBEDDING = Pattern.compile("Embedding [1-9][0-9]*", Pattern.CASE_INSENSITIVE);

    public List<String[]> findEmbeddingContents() {
        List<String[]> paths = new ArrayList<>();
        for (Entry items : fileSystem.getRoot()) {
            if (!items.isDirectoryEntry() || !items.getName().equalsIgnoreCase("EmbedItems")) continue;
            for (Entry embedding : (DirectoryEntry) items) {
                if (!embedding.isDirectoryEntry() || !EMBEDDING.matcher(embedding.getName()).matches()) continue;
                for (Entry entry : (DirectoryEntry) embedding) {
                    if (entry.isDocumentEntry() && entry.getName().equalsIgnoreCase("Contents")) {
                        paths.add(new String[] {items.getName(), embedding.getName(), entry.getName()});
                    }
                }
            }
        }
        return paths;
    }

    public boolean hasSeparateLayoutResources() {
        Deque<DirectoryEntry> directories = new ArrayDeque<>();
        directories.push(fileSystem.getRoot());
        while (!directories.isEmpty()) {
            for (Entry entry : directories.pop()) {
                if (LAYOUT_RESOURCE.matcher(entry.getName()).matches()) return true;
                if (entry.isDirectoryEntry()) directories.push((DirectoryEntry) entry);
            }
        }
        return false;
    }

    /** Opens a stream below the given storage path, relative to the root. */
    public DocumentInputStream openStream(String name, String... storagePath) throws IOException {
        DirectoryEntry directory = fileSystem.getRoot();
        for (String storage : storagePath) {
            Entry entry = directory.getEntry(storage);
            if (!(entry instanceof DirectoryEntry)) {
                throw new IOException("Not a CFB storage: " + storage);
            }
            directory = (DirectoryEntry) entry;
        }
        return ((org.apache.poi.poifs.filesystem.DirectoryNode) directory).createDocumentInputStream(name);
    }

    @Override
    public void close() throws IOException {
        fileSystem.close();
    }
}
