package org.liteshell.terminal;

import android.graphics.Typeface;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;

final class BanglaFont {
    private static final int MAX_BYTES = 4 * 1024 * 1024;

    static void copy(InputStream source, File dest) throws IOException {
        if (source == null) throw new IOException();
        try (InputStream in = source; FileOutputStream out = new FileOutputStream(dest)) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int n; (n = in.read(buffer)) != -1; ) {
                total += n;
                if (total > MAX_BYTES) throw new IOException();
                out.write(buffer, 0, n);
            }
        }
    }

    static Typeface open(File file) throws IOException {
        try (RandomAccessFile in = new RandomAccessFile(file, "r")) {
            int header = in.readInt();
            if (header != 0x00010000 && header != 0x4f54544f) throw new IOException(); // TrueType or OTTO
            int count = in.readUnsignedShort();
            long size = in.length();
            if (size > MAX_BYTES || count > 256) throw new IOException();
            boolean bangla = false;
            for (int i = 0; i < count; i++) {
                in.seek(12 + 16L * i);
                int tag = in.readInt();
                in.skipBytes(4);
                long offset = in.readInt();
                int length = in.readInt();
                if (offset < 0 || length < 0 || offset + length > size) throw new IOException();
                // Require an OpenType substitution table with Bengali shaping rules.
                if (tag == 0x47535542) bangla = hasBanglaScript(in, offset, length); // GSUB
            }
            if (!bangla) throw new IOException();
        }
        Typeface font = Typeface.createFromFile(file);
        if (font == Typeface.DEFAULT) throw new IOException();
        return font;
    }

    private static boolean hasBanglaScript(RandomAccessFile in, long offset, int length) throws IOException {
        in.seek(offset + 4);
        int list = in.readUnsignedShort();
        in.seek(offset + list);
        int scripts = in.readUnsignedShort();
        if (list + 2 + scripts * 6 > length) return false;
        for (int i = 0; i < scripts; i++) {
            int script = in.readInt();
            if (script == 0x62656e67 || script == 0x626e6732) return true; // beng or bng2
            in.skipBytes(2);
        }
        return false;
    }
}
