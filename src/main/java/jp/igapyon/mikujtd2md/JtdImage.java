package jp.igapyon.mikujtd2md;

public final class JtdImage {
    private final long index;
    private final String extension;
    private final byte[] data;

    JtdImage(long index, String extension, byte[] data) {
        this.index = index;
        this.extension = extension;
        this.data = data;
    }

    public long getIndex() { return index; }
    public String getExtension() { return extension; }
    public byte[] getData() { return data.clone(); }
}
