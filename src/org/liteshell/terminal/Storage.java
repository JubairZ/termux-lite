package org.liteshell.terminal;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Environment;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.File;
import java.io.IOException;

/** Requests external-storage access and creates Termux-style ~/storage links. */
final class Storage {
    static final String[] PERMISSIONS = {
            android.Manifest.permission.READ_EXTERNAL_STORAGE,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
    };

    private Storage() {}

    static boolean hasAccess(Context context) {
        if (Build.VERSION.SDK_INT < 23) return true;
        for (String permission : PERMISSIONS) {
            if (context.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) return false;
        }
        return true;
    }

    static void request(Activity activity, int requestCode) {
        if (Build.VERSION.SDK_INT >= 23) activity.requestPermissions(PERMISSIONS, requestCode);
    }

    static void setup(File home) throws IOException {
        File external = Environment.getExternalStorageDirectory();
        if (external == null || !external.isDirectory()) throw new IOException("External storage unavailable");
        File storage = new File(home, "storage");
        if (!storage.isDirectory() && !storage.mkdirs()) throw new IOException("Cannot create " + storage);
        link(storage, "shared", external);
        link(storage, "downloads", new File(external, "Download"));
        link(storage, "dcim", new File(external, "DCIM"));
        link(storage, "pictures", new File(external, "Pictures"));
        link(storage, "music", new File(external, "Music"));
        link(storage, "movies", new File(external, "Movies"));
        link(storage, "documents", new File(external, "Documents"));
    }

    private static void link(File storage, String name, File target) throws IOException {
        File link = new File(storage, name);
        if (link.exists() || isSymlink(link)) {
            if (!link.delete()) throw new IOException("Cannot replace " + link);
        }
        try {
            Os.symlink(target.getAbsolutePath(), link.getAbsolutePath());
        } catch (Exception failure) {
            throw new IOException("Cannot link " + name, failure);
        }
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
