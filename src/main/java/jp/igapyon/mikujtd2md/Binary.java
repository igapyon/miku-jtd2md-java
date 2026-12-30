package jp.igapyon.mikujtd2md;

final class Binary {
    private Binary() {}

    static long u32(byte[] bytes, int offset) {
        if (offset < 0 || offset > bytes.length - 4) {
            throw new IllegalArgumentException("Truncated JTD stream");
        }
        return ((long) (bytes[offset] & 255) << 24)
                | ((long) (bytes[offset + 1] & 255) << 16)
                | ((long) (bytes[offset + 2] & 255) << 8)
                | (bytes[offset + 3] & 255);
    }
}
