package org.liteshell.terminal;

import android.content.Context;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Extracts the ARMv7 Termux bootstrap into the app's private files directory. */
final class Bootstrap {
    static final String ASSET = "bootstrap-arm.zip";
    private static final String MARKER = ".liteshell-bootstrap-arm";

    interface Progress {
        void onProgress(int files);
    }

    private Bootstrap() {}

    static boolean isFull(Context context) {
        try {
            for (String name : context.getAssets().list("")) {
                if (ASSET.equals(name)) return true;
            }
        } catch (IOException ignored) {
        }
        return false;
    }

    static boolean isInstalled(Context context) {
        File prefix = new File(context.getFilesDir(), "usr");
        return new File(prefix, MARKER).isFile() && new File(prefix, "bin/login").isFile();
    }

    static void install(Context context, Progress progress) throws IOException {
        File files = context.getFilesDir();
        File prefix = new File(files, "usr");
        File temp = new File(files, "usr.setup");
        File old = new File(files, "usr.old");
        delete(temp);
        delete(old);
        if (!temp.mkdirs()) throw new IOException("Cannot create " + temp);

        int count = 0;
        try (ZipInputStream zip = new ZipInputStream(new BufferedInputStream(
                context.getAssets().open(ASSET), 32768))) {
            byte[] buffer = new byte[32768];
            for (ZipEntry entry; (entry = zip.getNextEntry()) != null; ) {
                String name = entry.getName();
                if (name.isEmpty() || name.startsWith("/") || name.contains("..")) continue;
                File out = new File(temp, name);
                if (entry.isDirectory()) {
                    out.mkdirs();
                    continue;
                }
                File parent = out.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                    throw new IOException("Cannot create " + parent);
                }
                try (OutputStream dest = new FileOutputStream(out)) {
                    for (int n; (n = zip.read(buffer)) != -1; ) dest.write(buffer, 0, n);
                }
                if ((++count & 63) == 0 && progress != null) progress.onProgress(count);
            }
        }

        createSymlinks(new File(temp, "SYMLINKS.txt"), temp);
        makePrivateAndExecutable(temp);

        File home = new File(files, "home");
        if (!home.isDirectory() && !home.mkdirs()) throw new IOException("Cannot create " + home);
        File tmp = new File(temp, "tmp");
        if (!tmp.isDirectory() && !tmp.mkdirs()) throw new IOException("Cannot create " + tmp);

        if (!new File(temp, "bin/sh").exists()) throw new IOException("Bootstrap shell missing");
        removeExpiredRepositories(temp);
        TermuxProperties.writeDefault(home);
        if (!new File(temp, MARKER).createNewFile()) throw new IOException("Cannot write marker");

        // Swap the new tree in only after every step succeeded, so a failed setup
        // never damages an existing installation.
        if (prefix.isDirectory() && !prefix.renameTo(old)) throw new IOException("Cannot replace " + prefix);
        if (!temp.renameTo(prefix)) {
            if (old.isDirectory()) old.renameTo(prefix);
            throw new IOException("Cannot install " + prefix);
        }
        delete(old);
        if (progress != null) progress.onProgress(count);
    }

    /** The game and science repositories in old bootstraps have expired signing keys. */
    static void removeExpiredRepositories(File prefix) {
        File sources = new File(prefix, "etc/apt/sources.list.d");
        new File(sources, "game.list").delete();
        new File(sources, "science.list").delete();
    }

    private static void createSymlinks(File list, File prefix) throws IOException {
        if (!list.isFile()) throw new IOException("Bootstrap symlinks missing");
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new java.io.FileInputStream(list), "UTF-8"))) {
            for (String line; (line = reader.readLine()) != null; ) {
                int arrow = line.indexOf('\u2190');
                if (arrow <= 0 || arrow == line.length() - 1) continue;
                String target = line.substring(0, arrow);
                String path = line.substring(arrow + 1);
                if (path.startsWith("./")) path = path.substring(2);
                if (path.isEmpty() || path.startsWith("/") || path.contains("..")) continue;
                File link = new File(prefix, path);
                File parent = link.getParentFile();
                if (parent != null && !parent.isDirectory() && !parent.mkdirs()) continue;
                if (link.exists() || isSymlink(link)) link.delete();
                try {
                    Os.symlink(target, link.getAbsolutePath());
                } catch (Exception ignored) {
                    // A missing optional symlink is tolerable; bin/sh is checked below.
                }
            }
        }
        list.delete();
    }

    private static void makePrivateAndExecutable(File file) {
        if (isSymlink(file)) return;
        if (file.isDirectory()) {
            file.setReadable(true, true);
            file.setExecutable(true, true);
            File[] children = file.listFiles();
            if (children != null) for (File child : children) makePrivateAndExecutable(child);
        } else {
            file.setReadable(true, true);
            file.setWritable(true, true);
            file.setExecutable(true, true);
        }
    }

    private static void delete(File file) {
        if (!file.exists() && !isSymlink(file)) return;
        if (file.isDirectory() && !isSymlink(file)) {
            File[] children = file.listFiles();
            if (children != null) for (File child : children) delete(child);
        }
        file.delete();
    }

    private static boolean isSymlink(File file) {
        try {
            StructStat stat = Os.lstat(file.getAbsolutePath());
            return OsConstants.S_ISLNK(stat.st_mode);
        } catch (Exception ignored) {
            return false;
        }
    }
}
