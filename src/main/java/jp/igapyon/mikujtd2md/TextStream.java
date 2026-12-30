package jp.igapyon.mikujtd2md;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static jp.igapyon.mikujtd2md.Binary.u32;

final class TextStream {
    private TextStream() {}

    static boolean signature(byte[] bytes, String expected) {
        if (bytes.length < 8 || expected.length() != 8) return false;
        for (int i = 0; i < 8; i++) {
            if ((bytes[i] & 127) != expected.charAt(i)) return false;
        }
        return true;
    }

    static byte[][] unpack(byte[] source) {
        if (!signature(source, "SsmgV.01")) {
            throw new IllegalArgumentException("Unsupported DocumentText format");
        }
        int headerSize = 20;
        long partCount = u32(source, 8);
        long blockSize = u32(source, 12);
        long blockCount = u32(source, 16);
        if (blockSize != 256 || partCount > 65536
                || blockCount > (source.length - headerSize) / blockSize) {
            throw new IllegalArgumentException("Invalid block store");
        }

        int offset = (int) (headerSize + blockCount * blockSize);
        byte[][] parts = new byte[(int) partCount][];
        for (int i = 0; i < parts.length; i++) {
            long id = u32(source, offset);
            long byteLength = u32(source, offset + 8);
            long references = u32(source, offset + 12);
            long repeated = u32(source, offset + 16);
            offset += 20;
            if (id >= partCount || parts[(int) id] != null || references != repeated
                    || references > blockCount || byteLength > references * blockSize
                    || offset + references * 4 > source.length) {
                throw new IllegalArgumentException("Invalid block directory");
            }
            byte[] part = new byte[(int) byteLength];
            int written = 0;
            for (int reference = 0; reference < references; reference++, offset += 4) {
                long block = u32(source, offset);
                if (block >= blockCount) {
                    throw new IllegalArgumentException("Invalid block reference");
                }
                int length = Math.min(part.length - written, (int) blockSize);
                System.arraycopy(source, (int) (headerSize + block * blockSize), part, written, length);
                written += length;
            }
            parts[(int) id] = part;
        }
        if (parts.length == 0 || parts[0] == null) {
            throw new IllegalArgumentException("Missing text stream");
        }
        return parts;
    }

    private static final class Piece {
        final byte[] bytes;
        final int start;
        final long wordCount;

        Piece(byte[] bytes, int start, long wordCount) {
            this.bytes = bytes;
            this.start = start;
            this.wordCount = wordCount;
        }
    }

    private static List<Piece> readPieces(byte[][] parts) {
        byte[] directory = parts[0];
        long count = u32(directory, 8);
        if (count > (directory.length - 12) / 8) {
            throw new IllegalArgumentException("Invalid piece list");
        }
        List<Piece> pieces = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            int offset = 12 + index * 8;
            long wordCount = u32(directory, offset);
            long id = u32(directory, offset + 4);
            if (id >= parts.length || parts[(int) id] == null) {
                throw new IllegalArgumentException("Missing text piece");
            }
            pieces.add(new Piece(parts[(int) id], 0, wordCount));
        }
        return pieces;
    }

    static int[] textUnits(byte[][] parts) {
        byte[] first = parts[0];
        List<Piece> pieces;
        if (signature(first, "TextV.01")) {
            pieces = java.util.Collections.singletonList(new Piece(first, 12, u32(first, 8)));
        } else if (signature(first, "QLSTV.01")) {
            pieces = readPieces(parts);
        } else {
            throw new IllegalArgumentException("Unsupported text format");
        }
        int total = 0;
        for (Piece piece : pieces) {
            if (piece.wordCount > (piece.bytes.length - piece.start) / 2) {
                throw new IllegalArgumentException("Truncated text");
            }
            total = Math.addExact(total, (int) piece.wordCount);
        }
        int[] words = new int[total];
        int index = 0;
        for (Piece piece : pieces) {
            for (int word = 0; word < piece.wordCount; word++) {
                int p = piece.start + word * 2;
                words[index++] = ((piece.bytes[p] & 255) << 8) | (piece.bytes[p + 1] & 255);
            }
        }
        return words;
    }

    static int[] readCharacterStyles(byte[][] parts, int wordCount) {
        byte[] source = parts[0];
        if (signature(source, "TextV.01")) return readPieceStyles(source, 12, wordCount);
        if (!signature(source, "QLSTV.01")) return null;
        int[] styles = new int[wordCount];
        int offset = 0;
        for (Piece piece : readPieces(parts)) {
            if (piece.wordCount > wordCount - offset) return null;
            int[] flags = readPieceStyles(piece.bytes, 0, (int) piece.wordCount);
            if (flags == null) return null;
            System.arraycopy(flags, 0, styles, offset, flags.length);
            offset += flags.length;
        }
        return offset == wordCount ? styles : null;
    }

    private static int[] readPieceStyles(byte[] source, int textOffset, int wordCount) {
        if (wordCount > (source.length - textOffset) / 2) return null;
        int offset = textOffset + wordCount * 2;
        int[] styles = new int[wordCount];
        int written = 0;
        int flags = 0;
        while (offset < source.length && written < wordCount) {
            int event = source[offset++] & 255;
            if (event == 0) {
                if (offset > source.length - 4) return null;
                long count = u32(source, offset);
                offset += 4;
                if (count > wordCount - written) return null;
                Arrays.fill(styles, written, written + (int) count, flags);
                written += (int) count;
            } else if (event == 0xfe) {
                while (offset < source.length && (source[offset] & 255) != 0xff) {
                    if (offset > source.length - 2) return null;
                    int id = source[offset++] & 255;
                    int length = source[offset++] & 255;
                    if (length > source.length - offset) return null;
                    if (id == 20 && length == 4) flags = (int) u32(source, offset);
                    offset += length;
                }
                if (offset > source.length - 2 || (source[offset] & 255) != 0xff
                        || source[offset + 1] != 0) return null;
                offset += 2;
                styles[written++] = flags;
            } else {
                return null;
            }
        }
        return written == wordCount ? styles : null;
    }
}
