package org.liteshell.terminal;

import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;

/** Validates and stores the optional ~/.termux/font.ttf terminal font. */
final class TerminalFont {
    static final int MAX_BYTES = 8 * 1024 * 1024;

    private TerminalFont() {}

    static void copy(InputStream source, File dest) throws IOException {
        if (source == null) throw new IOException("Cannot open font");
        try (InputStream in = source; FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int n; (n = in.read(buffer)) != -1; ) {
                total += n;
                if (total > MAX_BYTES) throw new IOException("Font too large");
                out.write(buffer, 0, n);
            }
            if (total == 0) throw new IOException("Empty font");
        }
    }

    static Typeface open(File file) throws IOException {
        if (!file.isFile() || file.length() < 12 || file.length() > MAX_BYTES) {
            throw new IOException("Invalid font file");
        }
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            int header = in.readInt();
            boolean collection = header == 0x74746366; // ttcf
            if (header != 0x00010000 && header != 0x4f54544f && !collection) {
                throw new IOException("Not a TrueType or OpenType font");
            }
            long size = in.length();
            if (!collection) {
                int count = in.readUnsignedShort();
                if (count == 0 || count > 512) throw new IOException("Invalid font tables");
                for (int i = 0; i < count; i++) {
                    long recordOffset = 12L + 16L * i;
                    if (recordOffset + 16L > size) throw new IOException("Truncated font");
                    in.seek(recordOffset);
                    in.readInt(); // tag
                    in.skipBytes(4);
                    long offset = in.readInt() & 0xffffffffL;
                    long length = in.readInt() & 0xffffffffL;
                    if (offset > size || length > size || offset + length > size) {
                        throw new IOException("Invalid font table");
                    }
                }
            }
        }
        Typeface font = Typeface.createFromFile(file);
        if (font == null || font == Typeface.DEFAULT) throw new IOException("Unusable font");
        return font;
    }
}
