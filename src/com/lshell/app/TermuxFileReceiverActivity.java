package com.lshell.app;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.Patterns;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.Toast;

import org.liteshell.terminal.MainActivity;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

/** Receives shared URLs/text/files and hands them to termux-url-opener or termux-file-editor. */
public final class TermuxFileReceiverActivity extends Activity {
    private static final long MAX_SAVE_BYTES = 200L * 1024 * 1024;
    private static final String EXTRA_EXECUTE_SCRIPT = "execute_script";
    private static final String EXTRA_EXECUTE_ARGS = "execute_args";
    private static final String EXTRA_EXECUTE_CWD = "execute_cwd";

    private boolean finished;
    private boolean handled;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (state == null) handleIntent(getIntent());
    }

    private void handleIntent(Intent intent) {
        if (handled || intent == null) return;
        handled = true;
        String action = intent.getAction();
        Uri data = intent.getData();

        if (Intent.ACTION_SEND.equals(action)) {
            String text = intent.getStringExtra(Intent.EXTRA_TEXT);
            ArrayList<Uri> streams = collectStreams(intent);
            if (text != null && !text.trim().isEmpty()) {
                String shared = text.trim();
                if (looksLikeUrl(shared)) {
                    handleUrl(shared);
                } else {
                    String subject = intent.getStringExtra(Intent.EXTRA_SUBJECT);
                    if (subject == null) subject = intent.getStringExtra(Intent.EXTRA_TITLE);
                    saveText(shared, textFileName(subject));
                }
            } else if (!streams.isEmpty()) {
                Uri stream = streams.get(0);
                handleUri(stream, intent.getStringExtra(Intent.EXTRA_TITLE));
            } else {
                showError("Send action without content - nothing to save.");
            }
        } else if (Intent.ACTION_VIEW.equals(action) && data != null) {
            String scheme = data.getScheme();
            if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                handleUrl(data.toString());
            } else {
                handleUri(data, intent.getStringExtra(Intent.EXTRA_TITLE));
            }
        } else if (data != null) {
            handleUri(data, intent.getStringExtra(Intent.EXTRA_TITLE));
        } else {
            showError("Unable to receive any file or URL.");
        }
    }

    private static ArrayList<Uri> collectStreams(Intent intent) {
        ArrayList<Uri> result = new ArrayList<>();
        Uri single = intent.getParcelableExtra(Intent.EXTRA_STREAM);
        if (single != null) result.add(single);
        ArrayList<Uri> multiple = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
        if (multiple != null) {
            for (Uri uri : multiple) {
                if (uri != null && !result.contains(uri)) result.add(uri);
            }
        }
        return result;
    }

    private static boolean looksLikeUrl(String text) {
        return !text.contains("\n") && Patterns.WEB_URL.matcher(text).matches();
    }

    private File homeDir() {
        File files = getFilesDir();
        boolean full = false;
        try {
            for (String name : getAssets().list("")) {
                if ("bootstrap-arm.zip".equals(name)) {
                    full = true;
                    break;
                }
            }
        } catch (IOException ignored) {
        }
        return full ? new File(files, "home") : files;
    }

    private void handleUrl(final String url) {
        File home = homeDir();
        File script = new File(new File(home, "bin"), "termux-url-opener");
        if (script.isFile()) {
            script.setExecutable(true, false);
            launchScript(script, new String[]{url}, home);
            finishOnce();
            return;
        }
        String scheme = Uri.parse(url).getScheme();
        final String browserUrl = scheme == null ? "http://" + url : url;
        boolean web = browserUrl.regionMatches(true, 0, "http://", 0, 7)
                || browserUrl.regionMatches(true, 0, "https://", 0, 8);
        if (web) {
            new AlertDialog.Builder(this)
                    .setTitle("URL opener script missing")
                    .setMessage("The following file does not exist:\n$HOME/bin/termux-url-opener\n\n"
                            + "Create this script to handle shared URLs in the terminal. "
                            + "Open this URL in a browser instead?")
                    .setNegativeButton("Close", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            finishOnce();
                        }
                    })
                    .setPositiveButton("Open browser", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            try {
                                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(browserUrl)));
                            } catch (RuntimeException unavailable) {
                                Toast.makeText(TermuxFileReceiverActivity.this,
                                        "No browser available", Toast.LENGTH_SHORT).show();
                            }
                            finishOnce();
                        }
                    })
                    .setOnCancelListener(new DialogInterface.OnCancelListener() {
                        @Override public void onCancel(DialogInterface dialog) { finishOnce(); }
                    })
                    .show();
        } else {
            showError("The following file does not exist:\n$HOME/bin/termux-url-opener\n\n"
                    + "Create this file as a script - it will be called with the shared URL as its argument.");
        }
    }

    private void handleUri(final Uri uri, String title) {
        String name = queryDisplayName(uri);
        if (name == null || name.trim().isEmpty()) name = title;
        if (name == null || name.trim().isEmpty()) name = "shared-file";
        saveUri(uri, sanitizeName(name));
    }

    private String queryDisplayName(Uri uri) {
        try (Cursor cursor = getContentResolver().query(
                uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0) return cursor.getString(index);
            }
        } catch (RuntimeException ignored) {
        }
        String segment = uri.getLastPathSegment();
        if (segment != null) {
            int slash = segment.lastIndexOf('/');
            return slash >= 0 ? segment.substring(slash + 1) : segment;
        }
        return null;
    }

    private void saveText(final String text, final String suggestedName) {
        promptFileName(suggestedName, new NameAction() {
            @Override public void run(final String name) {
                new Thread(new Runnable() {
                    @Override public void run() {
                        File temp = null;
                        try {
                            File dir = ensureDownloadDir();
                            temp = File.createTempFile("receive", ".tmp", dir);
                            try (OutputStream out = new FileOutputStream(temp)) {
                                out.write(text.getBytes("UTF-8"));
                            }
                            final File target = new File(dir, name);
                            replaceFile(temp, target);
                            temp = null;
                            runOnUiThread(new Runnable() {
                                @Override public void run() { onSaved(target); }
                            });
                        } catch (final Exception failure) {
                            if (temp != null) temp.delete();
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    showError("Error saving file:\n\n" + messageOf(failure));
                                }
                            });
                        }
                    }
                }, "save-shared-text").start();
            }
        });
    }

    private void saveUri(final Uri uri, final String suggestedName) {
        promptFileName(suggestedName, new NameAction() {
            @Override public void run(final String name) {
                Toast.makeText(TermuxFileReceiverActivity.this, "Saving file…", Toast.LENGTH_SHORT).show();
                new Thread(new Runnable() {
                    @Override public void run() {
                        File temp = null;
                        try {
                            File dir = ensureDownloadDir();
                            temp = File.createTempFile("receive", ".tmp", dir);
                            InputStream opened;
                            if ("file".equalsIgnoreCase(uri.getScheme())) {
                                opened = new FileInputStream(new File(uri.getPath()));
                            } else {
                                opened = getContentResolver().openInputStream(uri);
                            }
                            if (opened == null) throw new IOException("Cannot open shared file");
                            long total = 0;
                            try (InputStream in = opened; OutputStream out = new FileOutputStream(temp)) {
                                byte[] buffer = new byte[16384];
                                for (int n; (n = in.read(buffer)) != -1; ) {
                                    total += n;
                                    if (total > MAX_SAVE_BYTES) throw new IOException("File too large");
                                    out.write(buffer, 0, n);
                                }
                            }
                            final File target = new File(dir, name);
                            replaceFile(temp, target);
                            temp = null;
                            runOnUiThread(new Runnable() {
                                @Override public void run() { onSaved(target); }
                            });
                        } catch (final Exception failure) {
                            if (temp != null) temp.delete();
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    showError("Unable to handle shared content:\n\n" + messageOf(failure));
                                }
                            });
                        }
                    }
                }, "save-shared-file").start();
            }
        });
    }

    private interface NameAction {
        void run(String name);
    }

    private void promptFileName(String suggestedName, final NameAction action) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(suggestedName);
        input.setSelectAllOnFocus(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        FrameLayout container = new FrameLayout(this);
        int padding = Math.round(20 * getResources().getDisplayMetrics().density);
        container.setPadding(padding, padding / 2, padding, 0);
        container.addView(input, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(this)
                .setTitle("Save received file")
                .setMessage("Saved under ~/downloads")
                .setView(container)
                .setNegativeButton(android.R.string.cancel, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { finishOnce(); }
                })
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        String name = sanitizeName(input.getText().toString());
                        action.run(name);
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) { finishOnce(); }
                })
                .show();
    }

    private void onSaved(final File saved) {
        if (isFinishing() || isDestroyed()) return;
        File home = homeDir();
        File editor = new File(new File(home, "bin"), "termux-file-editor");
        if (editor.isFile()) {
            editor.setExecutable(true, false);
            launchScript(editor, new String[]{saved.getAbsolutePath()}, home);
            finishOnce();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("File saved")
                .setMessage("Saved to ~/downloads/" + saved.getName()
                        + "\n\nCreate $HOME/bin/termux-file-editor to open received files automatically.")
                .setNegativeButton("Close", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { finishOnce(); }
                })
                .setPositiveButton("Open terminal", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        startActivity(new Intent(TermuxFileReceiverActivity.this, MainActivity.class)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                        | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                        finishOnce();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) { finishOnce(); }
                })
                .show();
    }

    private void launchScript(File script, String[] args, File cwd) {
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_EXECUTE_SCRIPT, script.getAbsolutePath())
                .putExtra(EXTRA_EXECUTE_ARGS, args)
                .putExtra(EXTRA_EXECUTE_CWD, cwd.getAbsolutePath());
        try {
            startActivity(intent);
        } catch (RuntimeException failure) {
            Toast.makeText(this, "Could not open terminal: " + messageOf(failure), Toast.LENGTH_LONG).show();
        }
    }

    private File ensureDownloadDir() throws IOException {
        File dir = new File(homeDir(), "downloads");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create " + dir.getAbsolutePath());
        return dir;
    }

    private static void replaceFile(File temp, File target) throws IOException {
        if (target.exists() && !target.delete()) throw new IOException("Cannot replace " + target);
        if (!temp.renameTo(target)) throw new IOException("Cannot save " + target);
    }

    private static String textFileName(String subject) {
        if (subject == null || subject.trim().isEmpty()) {
            return "shared-" + (System.currentTimeMillis() / 1000L) + ".txt";
        }
        String name = sanitizeName(subject);
        if (!name.toLowerCase(Locale.US).endsWith(".txt")) name += ".txt";
        return name;
    }

    private static String sanitizeName(String raw) {
        if (raw == null) return "shared-file";
        String name = raw.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || c == 127 || c == '/' || c == '\\') clean.append('_');
            else clean.append(c);
        }
        name = clean.toString().trim();
        while (name.startsWith(".")) name = name.substring(1);
        if (name.isEmpty()) name = "shared-file";
        if (name.length() > 120) {
            int dot = name.lastIndexOf('.');
            String extension = dot > 0 && name.length() - dot <= 12 ? name.substring(dot) : "";
            name = name.substring(0, 120 - extension.length()) + extension;
        }
        return name;
    }

    private static String messageOf(Throwable failure) {
        String message = failure == null ? null : failure.getMessage();
        return message == null || message.isEmpty() ? "Unknown error" : message;
    }

    private void showError(String message) {
        new AlertDialog.Builder(this)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) { finishOnce(); }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) { finishOnce(); }
                })
                .show();
    }

    private void finishOnce() {
        if (finished) return;
        finished = true;
        finish();
    }
}
