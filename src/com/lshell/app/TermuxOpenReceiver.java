package com.lshell.app;

import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.Toast;

import java.io.File;

/** Receives intents sent by the base termux-open command. */
public final class TermuxOpenReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        Uri data = intent.getData();
        if (data == null) return;

        String action = intent.getAction();
        if (Intent.ACTION_SEND.equals(action)) {
            handleSend(context, intent, data);
            return;
        }
        handleView(context, intent, data);
    }

    private static void handleSend(Context context, Intent intent, Uri data) {
        boolean external = data.getScheme() != null && !"file".equals(data.getScheme());
        Intent send = new Intent(Intent.ACTION_SEND);
        String type = intent.getStringExtra("content-type");
        if (external) {
            if (type == null || type.isEmpty()) type = "text/plain";
            send.setType(type);
            send.putExtra(Intent.EXTRA_TEXT, data.toString());
        } else {
            File file = readableFile(data);
            if (file == null) {
                Toast.makeText(context.getApplicationContext(),
                        "File not found: " + data.getPath(), Toast.LENGTH_SHORT).show();
                return;
            }
            Uri uri = TermuxFileProvider.uriForFile(context, file);
            if (type == null || type.isEmpty()) type = context.getContentResolver().getType(uri);
            if (type == null || type.isEmpty()) type = "*/*";
            send.setType(type);
            send.setClipData(ClipData.newRawUri("", uri));
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        boolean chooser = intent.getBooleanExtra("chooser", false);
        try {
            Intent start = chooser ? Intent.createChooser(send, null) : send;
            start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(start);
        } catch (RuntimeException unavailable) {
            Toast.makeText(context.getApplicationContext(),
                    "No app available to share this", Toast.LENGTH_SHORT).show();
        }
    }

    private static void handleView(Context context, Intent intent, Uri data) {
        String scheme = data.getScheme();
        if (scheme != null && !"file".equals(scheme)) {
            Intent view = new Intent(Intent.ACTION_VIEW, data);
            String type = intent.getStringExtra("content-type");
            if (type != null && !type.isEmpty()) view.setDataAndType(data, type);
            view.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                context.startActivity(view);
            } catch (RuntimeException unavailable) {
                try {
                    context.startActivity(Intent.createChooser(view, null)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (RuntimeException alsoUnavailable) {
                    Toast.makeText(context.getApplicationContext(),
                            "No app available to open this", Toast.LENGTH_SHORT).show();
                }
            }
            return;
        }

        File file = readableFile(data);
        if (file == null) {
            Toast.makeText(context.getApplicationContext(),
                    "File not found: " + data.getPath(), Toast.LENGTH_SHORT).show();
            return;
        }
        Uri uri = TermuxFileProvider.uriForFile(context, file);
        String type = intent.getStringExtra("content-type");
        if (type == null || type.isEmpty()) type = context.getContentResolver().getType(uri);
        if (type == null || type.isEmpty()) type = "*/*";
        Intent open = new Intent(Intent.ACTION_VIEW);
        open.setDataAndType(uri, type);
        open.setClipData(ClipData.newRawUri("", uri));
        open.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        boolean chooser = intent.getBooleanExtra("chooser", false);
        try {
            Intent start = chooser ? Intent.createChooser(open, null) : open;
            start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            context.startActivity(start);
        } catch (RuntimeException unavailable) {
            Toast.makeText(context.getApplicationContext(),
                    "No app available to open this", Toast.LENGTH_SHORT).show();
        }
    }

    private static File readableFile(Uri data) {
        String path = data.getPath();
        if (path == null || path.isEmpty()) return null;
        File file = new File(path);
        return file.isFile() && file.canRead() ? file : null;
    }
}
