package org.liteshell.terminal;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.ContextMenu;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import com.termux.terminal.KeyHandler;
import com.termux.terminal.TerminalColors;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TextStyle;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MainActivity extends Activity implements TerminalViewClient,
        TerminalSessions.Listener, SessionDrawer.Listener, ExtraKeysBar.Listener,
        EdgeSwipeLayout.Listener {
    static final int PICK_TERMINAL_FONT = 1;
    static final int PICK_BANGLA_FONT = 2;
    static final int PICK_WALLPAPER = 3;
    static final int REQUEST_STORAGE = 4;
    static final int PICK_COLORS = 5;

    private static final String PREF_STORAGE_ASKED = "storage_asked";
    private static final String PREF_KEEP_SCREEN_ON = "keep_screen_on";
    private static final String PREF_FONT_SIZE = "font_size";
    private static final String PREF_CURRENT_SESSION = "current_session";
    private static final String PREF_WALLPAPER_FIT = "wallpaper_fit";
    private static final String PREF_WALLPAPER_OPACITY = "wallpaper_opacity";
    private static final String PREF_WALLPAPER_DIM = "wallpaper_dim";
    private static final String PREF_WALLPAPER_BLUR = "wallpaper_blur";

    private static final int CONTEXT_SESSIONS = 99;
    private static final int CONTEXT_SELECT_URL = 100;
    private static final int CONTEXT_SHARE_TRANSCRIPT = 101;
    private static final int CONTEXT_RESET_TERMINAL = 102;
    private static final int CONTEXT_KILL_PROCESS = 103;
    private static final int CONTEXT_DETAILS = 104;
    private static final int CONTEXT_STORAGE = 105;
    private static final int CONTEXT_KEEP_SCREEN_ON = 106;
    private static final int CONTEXT_ABOUT_HELP = 107;
    private static final int CONTEXT_EXIT = 108;

    private static final String EXTRA_EXECUTE_SCRIPT = "execute_script";
    private static final String EXTRA_EXECUTE_ARGS = "execute_args";
    private static final String EXTRA_EXECUTE_CWD = "execute_cwd";

    private static final Pattern URL_PATTERN = Pattern.compile(
            "(?:^|[\\W])((ht|f)tp(s?)://|www\\.)"
                    + "(([\\w\\-]+\\.)+?([\\w\\-.~]+/?)*"
                    + "[\\p{Alnum}.,%_=?&#\\-+()\\[\\]*$~@!:/{};']*)",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE | Pattern.DOTALL);

    private TerminalView terminal;
    private WallpaperView wallpaperView;
    private SessionDrawer drawer;
    private EdgeSwipeLayout root;
    private LinearLayout screen;
    private FrameLayout terminalArea;
    private LinearLayout bottomBar;
    private ExtraKeysBar extraKeys;
    private TextView setup;
    private Typeface terminalTypeface = Typeface.MONOSPACE;
    private Typeface banglaTypeface;
    private File terminalFontFile;
    private File banglaFontFile;
    private File wallpaperFile;
    private Bitmap wallpaperBitmap;
    private Bitmap blurredWallpaperBitmap;
    private WallpaperView wallpaperPreview;
    private volatile int wallpaperBlurGeneration;
    private int wallpaperFit = WallpaperView.FIT_COVER;
    private int wallpaperOpacity = 100;
    private int wallpaperDim = 35;
    private boolean wallpaperBlurEnabled;
    private TermuxProperties settings = TermuxProperties.defaults();
    private BellPlayer bellPlayer;
    private BroadcastReceiver reloadReceiver;
    private int fontSp = 14;
    private boolean full;
    private boolean installing;
    private boolean exiting;
    private boolean keepScreenOn;
    private boolean keyboardShown;
    private boolean isVisible;
    private boolean copyMode;
    private boolean readyForIntents;
    private boolean startedFresh;
    private TerminalDetailsDialog activeDetails;
    private boolean pendingNewSession;
    private boolean importingWallpaper;
    private boolean importingTerminalFont;
    private boolean importingBanglaFont;
    private boolean virtualControlKeyDown;
    private boolean virtualFnKeyDown;
    private String pendingScript;
    private String[] pendingArgs;
    private String pendingCwd;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (isExitIntent(getIntent())) {
            exitApp();
            return;
        }
        full = Bootstrap.isFull(this);
        TerminalSessions.ensureContext(getApplicationContext());
        TerminalSessions.attach(this, this);
        loadPrefs();
        TermuxProperties.writeDefault(homeDir());
        settings = TermuxProperties.load(homeDir());
        buildUi();
        bellPlayer = new BellPlayer(this);
        wallpaperFile = new File(getFilesDir(), "wallpaper.img");
        loadWallpaperSync();
        reloadStyle(false);
        captureLaunchIntent(getIntent());
        ensureStorage();
        if (TerminalSessions.list().isEmpty()) {
            if (full && !Bootstrap.isInstalled(this)) {
                installBootstrap();
            } else {
                startShell();
                startedFresh = true;
                readyForIntents = true;
                maybeHandlePendingIntent();
            }
        }
        if (settings.hideSoftKeyboardOnStartup) terminal.post(new Runnable() {
            @Override public void run() { hideKeyboard(); }
        });
    }

    private File homeDir() {
        return full ? new File(getFilesDir(), "home") : getFilesDir();
    }

    private SharedPreferences prefs() {
        return getPreferences(MODE_PRIVATE);
    }

    private void loadPrefs() {
        SharedPreferences p = prefs();
        fontSp = Math.max(9, Math.min(28, p.getInt(PREF_FONT_SIZE, 14)));
        keepScreenOn = p.getBoolean(PREF_KEEP_SCREEN_ON, false);
        wallpaperFit = p.getInt(PREF_WALLPAPER_FIT, WallpaperView.FIT_COVER);
        if (wallpaperFit < WallpaperView.FIT_COVER || wallpaperFit > WallpaperView.FIT_CENTER) {
            wallpaperFit = WallpaperView.FIT_COVER;
        }
        wallpaperOpacity = Math.max(0, Math.min(100, p.getInt(PREF_WALLPAPER_OPACITY, 100)));
        wallpaperDim = Math.max(0, Math.min(95, p.getInt(PREF_WALLPAPER_DIM, 35)));
        wallpaperBlurEnabled = p.getBoolean(PREF_WALLPAPER_BLUR, false);
    }

    private void buildUi() {
        root = new EdgeSwipeLayout(this, this);
        screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);

        terminalArea = new FrameLayout(this);
        wallpaperView = new WallpaperView(this);
        wallpaperView.setVisibility(View.GONE);
        terminalArea.addView(wallpaperView, new FrameLayout.LayoutParams(-1, -1));

        terminal = new TerminalView(this, null);
        terminal.setFocusableInTouchMode(true);
        terminal.setOnKeyListener(this);
        terminal.setKeepScreenOn(keepScreenOn);
        registerForContextMenu(terminal);
        applyFontSize();
        terminalArea.addView(terminal, new FrameLayout.LayoutParams(-1, -1));

        setup = new TextView(this);
        setup.setGravity(Gravity.CENTER);
        setup.setTextColor(0xffdeebf6);
        setup.setTextSize(16);
        setup.setPadding(dp(16), dp(16), dp(16), dp(16));
        setup.setVisibility(View.GONE);
        setup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (full && !installing && !Bootstrap.isInstalled(MainActivity.this)) installBootstrap();
            }
        });
        terminalArea.addView(setup, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout.LayoutParams areaParams = new LinearLayout.LayoutParams(-1, 0, 1);
        screen.addView(terminalArea, areaParams);

        bottomBar = new LinearLayout(this);
        bottomBar.setOrientation(LinearLayout.HORIZONTAL);
        extraKeys = new ExtraKeysBar(this, this);
        bottomBar.addView(extraKeys, new LinearLayout.LayoutParams(-1, -1));
        screen.addView(bottomBar, new LinearLayout.LayoutParams(-1, dp(76)));

        root.addView(screen, new FrameLayout.LayoutParams(-1, -1));
        drawer = new SessionDrawer(this, this);
        root.addView(drawer, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);

        terminal.requestFocus();
        registerReloadReceiver();
        watchKeyboard(root);
        applyMargins();
    }

    private void watchKeyboard(final View view) {
        view.getViewTreeObserver().addOnGlobalLayoutListener(new ViewTreeObserver.OnGlobalLayoutListener() {
            @Override public void onGlobalLayout() {
                Rect visible = new Rect();
                view.getWindowVisibleDisplayFrame(visible);
                keyboardShown = view.getRootView().getHeight() - visible.bottom > dp(80);
            }
        });
    }

    private void applyFontSize() {
        if (terminal == null) return;
        terminal.setTextSize(Math.max(1, Math.round(fontSp * getResources().getDisplayMetrics().scaledDensity)));
    }

    int currentFontSize() {
        return fontSp;
    }

    void setFontSize(int sp) {
        fontSp = Math.max(9, Math.min(28, sp));
        prefs().edit().putInt(PREF_FONT_SIZE, fontSp).apply();
        applyFontSize();
    }

    void changeFontSize(boolean increase) {
        setFontSize(fontSp + (increase ? 1 : -1));
    }

    private void loadTypefaces() {
        if (terminal == null) return;
        applyFontSize();
        terminalFontFile = new File(new File(homeDir(), ".termux"), "font.ttf");
        terminalTypeface = Typeface.MONOSPACE;
        if (terminalFontFile.isFile()) {
            try {
                terminalTypeface = TerminalFont.open(terminalFontFile);
            } catch (IOException | RuntimeException invalid) {
                terminalTypeface = Typeface.MONOSPACE;
            }
        }
        terminal.setTypeface(terminalTypeface);
        banglaFontFile = new File(getDir("fonts", MODE_PRIVATE), "bangla.ttf");
        banglaTypeface = null;
        if (banglaFontFile.isFile()) {
            try {
                banglaTypeface = BanglaFont.open(banglaFontFile);
            } catch (IOException | RuntimeException invalid) {
                banglaFontFile.delete();
            }
        }
        if (banglaTypeface == null) {
            banglaTypeface = Typeface.createFromAsset(getAssets(), "NotoSansBengali-Regular.ttf");
        }
        terminal.setBanglaTypeface(banglaTypeface);
    }

    Typeface currentTerminalTypeface() {
        return terminalTypeface;
    }

    Typeface currentBanglaTypeface() {
        return banglaTypeface;
    }

    boolean hasCustomTerminalFont() {
        return terminalFontFile != null && terminalFontFile.isFile();
    }

    boolean hasCustomBanglaFont() {
        return banglaFontFile != null && banglaFontFile.isFile();
    }

    void resetTerminalFont() {
        File file = terminalFontFile != null ? terminalFontFile : new File(new File(homeDir(), ".termux"), "font.ttf");
        if (file.exists() && !file.delete()) {
            message("Could not reset the terminal font");
            return;
        }
        loadTypefaces();
        message("Terminal font reset to monospace");
    }

    void resetBanglaFont() {
        File file = banglaFontFile;
        if (file != null && file.exists() && !file.delete()) {
            message("Could not reset the Bangla font");
            return;
        }
        loadTypefaces();
        message("Bangla font reset to Noto Sans Bengali");
    }

    private void reloadExtraKeys() {
        if (extraKeys == null || bottomBar == null) return;
        extraKeys.setLayout(settings.extraKeys);
        int rows = Math.max(1, extraKeys.rowCount());
        bottomBar.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(rows * 38)));
        bottomBar.setVisibility(settings.showExtraKeys ? View.VISIBLE : View.GONE);
    }

    private void refreshColors() {
        ColorThemes.applyFromFile(homeDir());
        for (TerminalSession session : TerminalSessions.list()) {
            if (session.getEmulator() != null) session.getEmulator().mColors.reset();
        }
        if (terminal != null) terminal.invalidate();
        refreshWallpaperView();
        refreshActiveDetails();
    }

    private void reloadStyle(boolean announce) {
        if (terminal == null) return;
        settings = TermuxProperties.load(homeDir());
        boolean colorsOk = ColorThemes.applyFromFile(homeDir());
        for (TerminalSession session : TerminalSessions.list()) {
            if (session.getEmulator() != null) session.getEmulator().mColors.reset();
        }
        loadTypefaces();
        terminal.setCursorBlinkEnabled(settings.terminalCursorBlink);
        reloadExtraKeys();
        applyMargins();
        applyFullscreen();
        applySoftInputMode();
        refreshWallpaperView();
        if (announce) {
            message(colorsOk ? "Settings reloaded"
                    : "Settings reloaded; ignored invalid colors.properties");
        }
    }

    private void applyFullscreen() {
        if (getWindow() == null) return;
        if (settings.fullscreen) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }
    }

    private void applySoftInputMode() {
        if (getWindow() == null) return;
        int mode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                | (settings.hideSoftKeyboardOnStartup
                ? WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
                : WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        getWindow().setSoftInputMode(mode);
    }

    private void applyMargins() {
        if (terminalArea == null) return;
        LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) terminalArea.getLayoutParams();
        int horizontal = dp(settings.marginHorizontalDp);
        int vertical = dp(settings.marginVerticalDp);
        params.setMargins(horizontal, vertical, horizontal, vertical);
        terminalArea.setLayoutParams(params);
    }

    void updateMargins(int horizontalDp, int verticalDp, boolean persist) {
        settings.marginHorizontalDp = Math.max(0, Math.min(32, horizontalDp));
        settings.marginVerticalDp = Math.max(0, Math.min(32, verticalDp));
        applyMargins();
        if (persist) {
            try {
                TermuxProperties.writeValue(homeDir(), "terminal-margin-horizontal",
                        String.valueOf(settings.marginHorizontalDp));
                TermuxProperties.writeValue(homeDir(), "terminal-margin-vertical",
                        String.valueOf(settings.marginVerticalDp));
            } catch (IOException failure) {
                message("Could not save margins");
            }
        }
    }

    private int terminalBackgroundColor() {
        int fallback = TerminalColors.COLOR_SCHEME.mDefaultColors[TextStyle.COLOR_INDEX_BACKGROUND];
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null) current = TerminalSessions.getCurrent();
        if (current != null && current.getEmulator() != null) {
            return current.getEmulator().mColors.mCurrentColors[TextStyle.COLOR_INDEX_BACKGROUND];
        }
        return fallback;
    }

    boolean hasWallpaper() {
        return wallpaperBitmap != null && !wallpaperBitmap.isRecycled();
    }

    boolean hasWallpaperFile() {
        return wallpaperFile != null && wallpaperFile.isFile();
    }

    void refreshActiveDetails() {
        if (activeDetails != null && activeDetails.isShowing()) activeDetails.rebuild();
    }

    void onDetailsDismissed(TerminalDetailsDialog dialog) {
        if (activeDetails == dialog) activeDetails = null;
    }

    String selectThemePreset(int index) {
        try {
            ColorThemes.applyTheme(homeDir(), index);
            refreshColors();
            return null;
        } catch (Exception failure) {
            return failure.getMessage() != null ? failure.getMessage() : "Could not save theme";
        }
    }

    String readPropertiesText() {
        try {
            return TermuxProperties.readText(homeDir());
        } catch (IOException failure) {
            return "# " + (failure.getMessage() != null ? failure.getMessage() : "Could not read properties");
        }
    }

    private void applyChromeColors() {
        if (root == null) return;
        int background = terminalBackgroundColor();
        int chrome = settings.useBlackUi ? 0xff000000 : background;
        boolean wallpaper = hasWallpaper();
        if (getWindow() != null) getWindow().getDecorView().setBackgroundColor(chrome);
        root.setBackgroundColor(chrome);
        screen.setBackgroundColor(chrome);
        terminalArea.setBackgroundColor(background);
        terminal.setBackgroundColor(wallpaper ? Color.TRANSPARENT : background);
        terminal.setTerminalOpaque(!wallpaper);
        wallpaperView.setVisibility(wallpaper ? View.VISIBLE : View.GONE);
        bottomBar.setBackgroundColor(settings.useBlackUi ? 0xff000000 : 0xff151e28);
        if (setup != null) setup.setTextColor(0xffdeebf6);
    }

    private Bitmap wallpaperShownBitmap() {
        if (!hasWallpaper()) return null;
        if (wallpaperBlurEnabled && blurredWallpaperBitmap != null
                && !blurredWallpaperBitmap.isRecycled()) {
            return blurredWallpaperBitmap;
        }
        return wallpaperBitmap;
    }

    private void refreshWallpaperView() {
        if (wallpaperView == null) return;
        boolean active = hasWallpaper();
        Bitmap shown = wallpaperShownBitmap();
        if (active) {
            int width = wallpaperBitmap.getWidth();
            int height = wallpaperBitmap.getHeight();
            wallpaperView.setBitmap(shown, width, height);
            wallpaperView.setConfig(wallpaperFit, wallpaperOpacity, wallpaperDim, 0xff000000);
            if (wallpaperPreview != null) {
                wallpaperPreview.setBitmap(shown, width, height);
                wallpaperPreview.setConfig(wallpaperFit, wallpaperOpacity, wallpaperDim, 0xff000000);
            }
        } else {
            wallpaperView.setBitmap(null);
            if (wallpaperPreview != null) wallpaperPreview.setBitmap(null);
        }
        applyChromeColors();
    }

    void attachWallpaperPreview(WallpaperView preview) {
        wallpaperPreview = preview;
        if (preview == null) return;
        if (hasWallpaper()) {
            preview.setBitmap(wallpaperShownBitmap(), wallpaperBitmap.getWidth(), wallpaperBitmap.getHeight());
            preview.setConfig(wallpaperFit, wallpaperOpacity, wallpaperDim, 0xff000000);
        } else {
            preview.setBitmap(null);
        }
    }

    void detachWallpaperPreview(WallpaperView preview) {
        if (wallpaperPreview == preview) wallpaperPreview = null;
    }

    private int wallpaperMaxDimension() {
        android.util.DisplayMetrics metrics = getResources().getDisplayMetrics();
        int longest = Math.max(metrics.widthPixels, metrics.heightPixels);
        return Math.min(1600, Math.max(1024, longest));
    }

    private void loadWallpaperSync() {
        wallpaperBitmap = null;
        blurredWallpaperBitmap = null;
        wallpaperBlurGeneration++;
        if (wallpaperFile != null && wallpaperFile.isFile()) {
            try {
                wallpaperBitmap = Wallpaper.load(wallpaperFile, wallpaperMaxDimension());
            } catch (IOException | RuntimeException | OutOfMemoryError invalid) {
                wallpaperFile.delete();
                wallpaperBitmap = null;
            }
        }
        if (wallpaperBlurEnabled && wallpaperBitmap != null) computeBlurAsync();
    }

    private void computeBlurAsync() {
        final Bitmap source = wallpaperBitmap;
        if (source == null || source.isRecycled()) return;
        final int generation = ++wallpaperBlurGeneration;
        new Thread(new Runnable() {
            @Override public void run() {
                final Bitmap blurred;
                try {
                    blurred = Wallpaper.blur(source, 18);
                } catch (RuntimeException | OutOfMemoryError failure) {
                    return;
                }
                if (blurred == null) return;
                if (generation != wallpaperBlurGeneration) {
                    blurred.recycle();
                    return;
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed() || generation != wallpaperBlurGeneration
                                || source != wallpaperBitmap || !wallpaperBlurEnabled) {
                            blurred.recycle();
                            return;
                        }
                        blurredWallpaperBitmap = blurred;
                        refreshWallpaperView();
                    }
                });
            }
        }, "wallpaper-blur").start();
    }

    Bitmap wallpaperBitmap() {
        return wallpaperBitmap;
    }

    Bitmap wallpaperShownPreviewBitmap() {
        return wallpaperShownBitmap();
    }

    int wallpaperFit() {
        return wallpaperFit;
    }

    int wallpaperOpacity() {
        return wallpaperOpacity;
    }

    int wallpaperDim() {
        return wallpaperDim;
    }

    boolean wallpaperBlurEnabled() {
        return wallpaperBlurEnabled;
    }

    Bitmap blurredWallpaperBitmap() {
        return blurredWallpaperBitmap;
    }

    void updateWallpaperConfig(int fit, int opacity, int dim, boolean blur) {
        boolean blurChanged = blur != wallpaperBlurEnabled;
        wallpaperFit = fit < WallpaperView.FIT_COVER || fit > WallpaperView.FIT_CENTER
                ? WallpaperView.FIT_COVER : fit;
        wallpaperOpacity = Math.max(0, Math.min(100, opacity));
        wallpaperDim = Math.max(0, Math.min(95, dim));
        wallpaperBlurEnabled = blur;
        prefs().edit()
                .putInt(PREF_WALLPAPER_FIT, wallpaperFit)
                .putInt(PREF_WALLPAPER_OPACITY, wallpaperOpacity)
                .putInt(PREF_WALLPAPER_DIM, wallpaperDim)
                .putBoolean(PREF_WALLPAPER_BLUR, wallpaperBlurEnabled)
                .apply();
        if (blurChanged) {
            if (blur) {
                if (blurredWallpaperBitmap == null || blurredWallpaperBitmap.isRecycled()) {
                    computeBlurAsync();
                }
            } else {
                wallpaperBlurGeneration++;
                blurredWallpaperBitmap = null;
            }
        }
        refreshWallpaperView();
    }

    private void replaceWallpaperBitmap(Bitmap bitmap) {
        wallpaperBlurGeneration++;
        // Old bitmaps may still be read by a blur worker or a drawing pass; let GC reclaim them.
        wallpaperBitmap = bitmap;
        blurredWallpaperBitmap = null;
        if (wallpaperBlurEnabled && wallpaperBitmap != null) computeBlurAsync();
        refreshWallpaperView();
    }

    void removeWallpaper() {
        if (importingWallpaper) {
            message("A wallpaper is still being set");
            return;
        }
        if (wallpaperFile != null && wallpaperFile.exists() && !wallpaperFile.delete()) {
            message("Could not remove the wallpaper");
            return;
        }
        wallpaperBlurGeneration++;
        replaceWallpaperBitmap(null);
        message("Wallpaper removed");
    }

    void pickFile(String mimeType, int request, String failure) {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType(mimeType);
        try {
            startActivityForResult(pick, request);
        } catch (ActivityNotFoundException unavailable) {
            message(failure);
        }
    }

    private void importWallpaper(final Uri uri) {
        if (importingWallpaper) {
            message("A wallpaper is still being set");
            return;
        }
        importingWallpaper = true;
        final int maxDimension = wallpaperMaxDimension();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final Bitmap bitmap = Wallpaper.importImage(
                            getApplicationContext(), uri, wallpaperFile, maxDimension);
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) {
                                bitmap.recycle();
                                return;
                            }
                            importingWallpaper = false;
                            replaceWallpaperBitmap(bitmap);
                            refreshActiveDetails();
                            message("Wallpaper applied");
                        }
                    });
                } catch (IOException | RuntimeException | OutOfMemoryError failure) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) return;
                            importingWallpaper = false;
                            message("Could not use that image. Choose JPEG, PNG or WebP up to 10 MB");
                        }
                    });
                }
            }
        }, "wallpaper-import").start();
    }

    private void importTerminalFont(final Uri uri) {
        if (importingTerminalFont) return;
        importingTerminalFont = true;
        new Thread(new Runnable() {
            @Override public void run() {
                File temp = null;
                try {
                    File dir = new File(homeDir(), ".termux");
                    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create directory");
                    File destination = new File(dir, "font.ttf");
                    temp = File.createTempFile("terminal-font", ".ttf", dir);
                    TerminalFont.copy(getContentResolver().openInputStream(uri), temp);
                    TerminalFont.open(temp);
                    final File candidate = temp;
                    final File target = destination;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) {
                                candidate.delete();
                                return;
                            }
                            if (target.exists() && !target.delete()) {
                                candidate.delete();
                                importTerminalFontFailed();
                                return;
                            }
                            if (!candidate.renameTo(target)) {
                                candidate.delete();
                                importTerminalFontFailed();
                                return;
                            }
                            importingTerminalFont = false;
                            loadTypefaces();
                            refreshActiveDetails();
                            message("Terminal font applied");
                        }
                    });
                } catch (IOException | RuntimeException failure) {
                    if (temp != null) temp.delete();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { importTerminalFontFailed(); }
                    });
                }
            }
        }, "terminal-font-import").start();
    }

    private void importTerminalFontFailed() {
        importingTerminalFont = false;
        if (isDestroyed()) return;
        message("Choose a TrueType or OpenType font up to 8 MB");
    }

    private void importBanglaFont(final Uri uri) {
        if (importingBanglaFont) return;
        importingBanglaFont = true;
        final File destination = new File(getDir("fonts", MODE_PRIVATE), "bangla.ttf");
        new Thread(new Runnable() {
            @Override public void run() {
                File temp = null;
                try {
                    temp = File.createTempFile("bangla-font", ".ttf", destination.getParentFile());
                    BanglaFont.copy(getContentResolver().openInputStream(uri), temp);
                    BanglaFont.open(temp);
                    final File candidate = temp;
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) {
                                candidate.delete();
                                return;
                            }
                            if (destination.exists() && !destination.delete()) {
                                candidate.delete();
                                importBanglaFontFailed();
                                return;
                            }
                            if (!candidate.renameTo(destination)) {
                                candidate.delete();
                                importBanglaFontFailed();
                                return;
                            }
                            importingBanglaFont = false;
                            loadTypefaces();
                            refreshActiveDetails();
                            message("Bangla font applied");
                        }
                    });
                } catch (IOException | RuntimeException failure) {
                    if (temp != null) temp.delete();
                    runOnUiThread(new Runnable() {
                        @Override public void run() { importBanglaFontFailed(); }
                    });
                }
            }
        }, "bangla-font-import").start();
    }

    private void importBanglaFontFailed() {
        importingBanglaFont = false;
        if (isDestroyed()) return;
        message("Choose a Unicode Bangla TTF or OTF up to 4 MB");
    }

    String saveColorsText(String text) {
        try {
            Properties props = new Properties();
            props.load(new StringReader(text));
            Properties clean = ColorThemes.sanitizeForSave(props);
            ColorThemes.validate(clean);
            ColorThemes.writeProperties(homeDir(), clean);
            refreshColors();
            return null;
        } catch (Exception failure) {
            return failure.getMessage() != null ? failure.getMessage() : "Invalid color scheme";
        }
    }

    String saveCustomColors(Properties props) {
        try {
            ColorThemes.writeProperties(homeDir(), props);
            refreshColors();
            return null;
        } catch (Exception failure) {
            return failure.getMessage() != null ? failure.getMessage() : "Invalid colors";
        }
    }

    void resetColorsNow() {
        ColorThemes.reset(homeDir());
        refreshColors();
    }

    String exportColorsText() {
        try {
            return ColorThemes.readText(homeDir());
        } catch (IOException failure) {
            return ColorThemes.serialize(ColorThemes.propertiesFromCurrent());
        }
    }

    private void importColors(final Uri uri) {
        try {
            Properties props = ColorThemes.readLimited(
                    getContentResolver().openInputStream(uri), 256 * 1024);
            ColorThemes.writeProperties(homeDir(), props);
            refreshColors();
            message("Color scheme imported");
        } catch (Exception failure) {
            message("Could not import color scheme: "
                    + (failure.getMessage() != null ? failure.getMessage() : "invalid file"));
        }
    }

    String writeProperty(String key, String value) {
        try {
            TermuxProperties.writeValue(homeDir(), key, value);
            reloadStyle(false);
            return null;
        } catch (IOException failure) {
            return failure.getMessage() != null ? failure.getMessage() : "Could not save setting";
        }
    }

    String savePropertiesText(String text) {
        try {
            TermuxProperties.writeText(homeDir(), text);
            reloadStyle(false);
            return null;
        } catch (Exception failure) {
            return failure.getMessage() != null ? failure.getMessage() : "Could not save properties";
        }
    }

    boolean keepScreenOn() {
        return keepScreenOn;
    }

    void setKeepScreenOn(boolean enabled) {
        keepScreenOn = enabled;
        if (terminal != null) terminal.setKeepScreenOn(enabled);
        prefs().edit().putBoolean(PREF_KEEP_SCREEN_ON, enabled).apply();
        message(enabled ? "Screen will stay on" : "Screen timeout restored");
    }

    private void toggleKeepScreenOn() {
        setKeepScreenOn(!keepScreenOn);
    }

    TermuxProperties settings() {
        return settings;
    }

    private void captureLaunchIntent(Intent intent) {
        if (intent == null) return;
        if ((getPackageName() + ".action.NEW_SESSION").equals(intent.getAction())) {
            pendingNewSession = true;
        }
        String script = intent.getStringExtra(EXTRA_EXECUTE_SCRIPT);
        if (script != null && !script.isEmpty()) {
            pendingScript = script;
            pendingArgs = intent.getStringArrayExtra(EXTRA_EXECUTE_ARGS);
            pendingCwd = intent.getStringExtra(EXTRA_EXECUTE_CWD);
        }
    }

    private void maybeHandlePendingIntent() {
        if (!readyForIntents) return;
        if (pendingNewSession) {
            pendingNewSession = false;
            if (!startedFresh) addNewSession(false, null);
        }
        startedFresh = false;
        if (pendingScript != null) {
            String script = pendingScript;
            String[] args = pendingArgs;
            String cwd = pendingCwd;
            pendingScript = null;
            pendingArgs = null;
            pendingCwd = null;
            openExecuteScript(script, args, cwd);
        }
    }

    private void openExecuteScript(String scriptPath, String[] args, String cwd) {
        File script = new File(scriptPath);
        if (!script.isFile()) {
            message("Script not found: " + scriptPath);
            return;
        }
        if (TerminalSessions.list().size() >= TerminalSessions.MAX_SESSIONS) {
            showMaxSessionsDialog();
            return;
        }
        File cwdDir = cwd != null && !cwd.isEmpty() ? new File(cwd) : homeDir();
        if (!cwdDir.isDirectory()) cwdDir = homeDir();
        String name = script.getName();
        int dot = name.lastIndexOf('.');
        if (dot > 0) name = name.substring(0, dot);
        name = name.replace('-', ' ');
        if (name.trim().isEmpty()) name = null;
        TerminalSession created = createTermSession(scriptPath, args,
                cwdDir.getAbsolutePath(), false, name);
        if (created != null) {
            if (drawer != null) drawer.close();
            switchToSession(created, true);
        }
    }

    private String[] buildEnv(boolean failSafe, String cwd) {
        File files = getFilesDir();
        File home = homeDir();
        String h = home.getAbsolutePath();
        String external = Environment.getExternalStorageDirectory() != null
                ? Environment.getExternalStorageDirectory().getAbsolutePath() : "/sdcard";
        if (!full) {
            String shell = "/system/bin/sh";
            return new String[]{"HOME=" + h, "TMPDIR=" + getCacheDir(), "SHELL=" + shell,
                    "PATH=/system/bin:/system/xbin:/vendor/bin", "ANDROID_ROOT=/system",
                    "ANDROID_DATA=/data", "EXTERNAL_STORAGE=" + external, "PWD=" + cwd,
                    "TERM=xterm-256color", "LANG=en_US.UTF-8", "ENV=/dev/null", "PS1=$ "};
        }
        File prefix = new File(files, "usr");
        String p = prefix.getAbsolutePath();
        if (failSafe) {
            return new String[]{"HOME=" + h, "PREFIX=" + p, "TERM=xterm-256color",
                    "PATH=/system/bin:/system/xbin:/vendor/bin", "ANDROID_ROOT=/system",
                    "ANDROID_DATA=/data", "EXTERNAL_STORAGE=" + external, "PWD=" + cwd};
        }
        File data = files.getParentFile();
        String dataDir = data != null ? data.getAbsolutePath() : files.getAbsolutePath();
        return new String[]{"HOME=" + h, "PREFIX=" + p, "TERMUX__PREFIX=" + p,
                "TERMUX__ROOTFS=" + files.getAbsolutePath(),
                "TERMUX__HOME=" + h, "TERMUX__USER_ID=0",
                "TERMUX_APP__DATA_DIR=" + dataDir,
                "TERMUX_APP__PACKAGE_NAME=" + getPackageName(),
                "TERMUX_APP__APP_VERSION_NAME=1.0.0",
                "TERMUX_APP__APP_VERSION_CODE=6",
                "TERMUX_VERSION=1.0.0",
                "TMPDIR=" + p + "/tmp",
                "SHELL=" + p + "/bin/bash",
                "PATH=" + p + "/bin:/system/bin:/system/xbin:/vendor/bin",
                "LD_LIBRARY_PATH=" + p + "/lib", "ANDROID_ROOT=/system",
                "ANDROID_DATA=/data", "EXTERNAL_STORAGE=" + external, "PWD=" + cwd,
                "TERM=xterm-256color", "COLORTERM=truecolor", "LANG=en_US.UTF-8"};
    }

    private TerminalSession createTermSession(String executablePath, String[] arguments,
                                               String cwd, boolean failSafe, String sessionName) {
        if (cwd == null || cwd.isEmpty()) cwd = homeDir().getAbsolutePath();
        LogicalDirs.ensure(homeDir());
        String prefix = new File(getFilesDir(), "usr").getAbsolutePath();
        boolean isLoginShell = false;
        if (executablePath == null) {
            if (full && !failSafe) {
                for (String binary : new String[]{"login", "bash", "zsh"}) {
                    File candidate = new File(prefix, "bin/" + binary);
                    if (candidate.canExecute()) {
                        executablePath = candidate.getAbsolutePath();
                        break;
                    }
                }
                if (executablePath == null) executablePath = "/system/bin/sh";
                isLoginShell = true;
            } else if (failSafe) {
                executablePath = "/system/bin/sh";
                isLoginShell = true;
            } else {
                executablePath = "/system/bin/sh";
                if (arguments == null) arguments = new String[]{"-i"};
            }
        }
        String[] processArgs = ProcessArgs.setup(executablePath, arguments, prefix);
        executablePath = processArgs[0];
        int slash = executablePath.lastIndexOf('/');
        String processName = (isLoginShell ? "-" : "")
                + (slash == -1 ? executablePath : executablePath.substring(slash + 1));
        String[] args = new String[processArgs.length];
        args[0] = processName;
        if (processArgs.length > 1) {
            System.arraycopy(processArgs, 1, args, 1, processArgs.length - 1);
        }
        String[] env = buildEnv(failSafe, cwd);
        TerminalSession created = TerminalSessions.create(
                executablePath, cwd, args, env, sessionName);
        if (sessionName != null) created.mSessionName = sessionName;
        return created;
    }

    private static final class LogicalDirs {
        static void ensure(File dir) {
            if (dir != null && !dir.isDirectory()) dir.mkdirs();
        }
    }

    private void startShell() {
        if (full) Bootstrap.removeExpiredRepositories(new File(getFilesDir(), "usr"));
        TermuxProperties.writeDefault(homeDir());
        TerminalSession created = createTermSession(null, null, homeDir().getAbsolutePath(), false, null);
        if (created != null) switchToSession(created, false);
    }

    private void switchToSession(TerminalSession session) {
        switchToSession(session, true);
    }

    private boolean switchToSession(TerminalSession session, boolean announce) {
        if (session == null || TerminalSessions.indexOf(session) < 0) return false;
        TerminalSessions.setCurrent(session);
        prefs().edit().putString(PREF_CURRENT_SESSION, session.mHandle).apply();
        boolean attached = terminal.attachSession(session);
        if (extraKeys != null) extraKeys.clearModifiers();
        if (attached) {
            terminal.invalidate();
            applyChromeColors();
            if (announce && isVisible) noteSessionInfo(session);
        }
        if (drawer != null) drawer.refresh();
        TerminalSessions.updateNotification();
        return attached;
    }

    private void restoreCurrentSession() {
        String stored = prefs().getString(PREF_CURRENT_SESSION, null);
        TerminalSession target = TerminalSessions.findByHandle(stored);
        if (target == null) {
            List<TerminalSession> sessions = TerminalSessions.list();
            if (!sessions.isEmpty()) target = sessions.get(sessions.size() - 1);
        }
        if (target != null) switchToSession(target, false);
    }

    private void showMaxSessionsDialog() {
        new AlertDialog.Builder(this)
                .setTitle("Maximum terminals reached")
                .setMessage("Close a terminal session before creating another (maximum "
                        + TerminalSessions.MAX_SESSIONS + ").")
                .setPositiveButton(android.R.string.ok, null)
                .show();
    }

    private void addNewSession(boolean failSafe, String sessionName) {
        if (TerminalSessions.list().size() >= TerminalSessions.MAX_SESSIONS) {
            showMaxSessionsDialog();
            return;
        }
        TerminalSession created = createTermSession(null, null,
                homeDir().getAbsolutePath(), failSafe, sessionName);
        if (created == null) return;
        if (drawer != null) drawer.close();
        switchToSession(created, true);
    }

    private interface TextAction {
        void onText(String text);
    }

    private void promptText(String title, String initial, String positive, final TextAction action) {
        final EditText input = new EditText(this);
        input.setSingleLine(true);
        input.setText(initial == null ? "" : initial);
        input.setSelectAllOnFocus(true);
        FrameLayout container = new FrameLayout(this);
        int padding = dp(20);
        container.setPadding(padding, padding / 2, padding, 0);
        container.addView(input, new FrameLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setView(container)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(positive, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        action.onText(input.getText().toString());
                    }
                })
                .show();
    }

    private void renameSession(final TerminalSession session) {
        if (session == null) return;
        String initial = session.mSessionName;
        if (initial == null || initial.isEmpty()) {
            initial = session.getTitle();
        }
        promptText("Rename session", initial, "Rename", new TextAction() {
            @Override public void onText(String text) {
                session.mSessionName = text.trim();
                if (drawer != null) drawer.refresh();
            }
        });
    }

    private void showSessionMenu(final TerminalSession session) {
        if (session == null) return;
        String[] options = {"Rename", "Close session"};
        new AlertDialog.Builder(this)
                .setTitle(sessionTitle(session))
                .setItems(options, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (which == 0) renameSession(session);
                        else confirmCloseSession(session);
                    }
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmCloseSession(final TerminalSession session) {
        if (session.isRunning()) {
            new AlertDialog.Builder(this)
                    .setTitle("Close session?")
                    .setMessage("Stop the running shell in this session?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Close", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface dialog, int which) {
                            closeSession(session);
                        }
                    })
                    .show();
        } else {
            closeSession(session);
        }
    }

    private void closeSession(TerminalSession session) {
        if (session == null) return;
        boolean wasCurrent = session == terminal.getCurrentSession()
                || session == TerminalSessions.getCurrent();
        if (TerminalSessions.indexOf(session) < 0) return;
        TerminalSessions.remove(session);
        if (session.isRunning()) session.finishIfRunning();
        if (drawer != null) drawer.refresh();
        TerminalSessions.updateNotification();
        if (wasCurrent) {
            TerminalSession next = TerminalSessions.getCurrent();
            if (next == null) finishNoSessions();
            else switchToSession(next, true);
        }
    }

    private void removeFinishedSession(TerminalSession session) {
        if (session == null || TerminalSessions.indexOf(session) < 0) return;
        boolean wasCurrent = session == terminal.getCurrentSession()
                || session == TerminalSessions.getCurrent();
        TerminalSessions.remove(session);
        if (drawer != null) drawer.refresh();
        TerminalSessions.updateNotification();
        if (wasCurrent) {
            TerminalSession next = TerminalSessions.getCurrent();
            if (next == null) finishNoSessions();
            else switchToSession(next, true);
        }
    }

    private void finishNoSessions() {
        prefs().edit().remove(PREF_CURRENT_SESSION).apply();
        TerminalNotificationService.stop(this);
        if (!exiting && !isFinishing() && !isDestroyed()) {
            finishAndRemoveTask();
        }
    }

    private String sessionTitle(TerminalSession session) {
        int index = TerminalSessions.indexOf(session);
        StringBuilder builder = new StringBuilder("[").append(index + 1).append("]");
        if (session.mSessionName != null && !session.mSessionName.isEmpty()) {
            builder.append(' ').append(session.mSessionName);
        }
        String title = session.getTitle();
        if (title != null && !title.isEmpty()) {
            builder.append(session.mSessionName == null ? " " : "\n").append(title);
        }
        return builder.toString();
    }

    private void noteSessionInfo(TerminalSession session) {
        if (!isVisible) return;
        message(sessionTitle(session));
    }

    private void installBootstrap() {
        if (installing) return;
        installing = true;
        terminal.setVisibility(View.GONE);
        setup.setVisibility(View.VISIBLE);
        setup.setText("Setting up Termux packages…\nFirst launch only");
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    Bootstrap.install(MainActivity.this, new Bootstrap.Progress() {
                        @Override public void onProgress(final int files) {
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (!isDestroyed()) setup.setText("Extracting packages…\n" + files + " files");
                                }
                            });
                        }
                    });
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) return;
                            installing = false;
                            setup.setVisibility(View.GONE);
                            terminal.setVisibility(View.VISIBLE);
                            terminal.requestFocus();
                            reloadStyle(false);
                            startShell();
                            startedFresh = true;
                            readyForIntents = true;
                            maybeHandlePendingIntent();
                        }
                    });
                } catch (final Exception failure) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isDestroyed()) return;
                            installing = false;
                            setup.setText("Setup failed. Tap to retry.\n" + failure.getMessage());
                        }
                    });
                }
            }
        }, "bootstrap").start();
    }

    private void registerReloadReceiver() {
        if (reloadReceiver != null) return;
        final String packageName = getPackageName();
        final String action = packageName + ".app.reload_style";
        reloadReceiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                String request = intent == null ? null : intent.getStringExtra(action);
                if ("storage".equals(request)) {
                    storageAction();
                    return;
                }
                reloadStyle(true);
            }
        };
        IntentFilter filter = new IntentFilter(action);
        try {
            // 4 is Context.RECEIVER_NOT_EXPORTED (API 33+, literal keeps API 28 compilation).
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(reloadReceiver, filter, 4);
            else registerReceiver(reloadReceiver, filter);
        } catch (RuntimeException ignored) {
            reloadReceiver = null;
        }
    }

    private void unregisterReloadReceiver() {
        if (reloadReceiver == null) return;
        try {
            unregisterReceiver(reloadReceiver);
        } catch (IllegalArgumentException ignored) {
        }
        reloadReceiver = null;
    }

    private void hideKeyboard() {
        if (terminal == null) return;
        InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (input != null && terminal.getWindowToken() != null) {
            input.hideSoftInputFromWindow(terminal.getWindowToken(), 0);
        }
        keyboardShown = false;
    }

    private void toggleKeyboard() {
        InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (input == null) return;
        if (keyboardShown) {
            if (terminal.getWindowToken() != null) {
                input.hideSoftInputFromWindow(terminal.getWindowToken(), 0);
            }
            keyboardShown = false;
        } else {
            terminal.requestFocus();
            input.showSoftInput(terminal, InputMethodManager.SHOW_IMPLICIT);
            keyboardShown = true;
        }
    }

    private void toggleShowExtraKeys() {
        settings.showExtraKeys = !settings.showExtraKeys;
        try {
            TermuxProperties.writeValue(homeDir(), "show-extra-keys",
                    String.valueOf(settings.showExtraKeys));
        } catch (IOException failure) {
            message("Could not save setting");
            return;
        }
        if (extraKeys != null) extraKeys.clearModifiers();
        if (bottomBar != null) bottomBar.setVisibility(settings.showExtraKeys ? View.VISIBLE : View.GONE);
        message(settings.showExtraKeys ? "Extra keys shown" : "Extra keys hidden");
    }

    private void confirmExit() {
        hideKeyboard();
        new AlertDialog.Builder(this)
                .setTitle("Exit terminal?")
                .setMessage("Running commands will be stopped.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Exit", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        exitApp();
                    }
                })
                .show();
    }

    private boolean isExitIntent(Intent intent) {
        return intent != null && (getPackageName() + ".action.EXIT").equals(intent.getAction());
    }

    private void exitApp() {
        if (exiting) return;
        exiting = true;
        hideKeyboard();
        if (drawer != null) drawer.close();
        if (bellPlayer != null) {
            bellPlayer.release();
            bellPlayer = null;
        }
        TerminalSessions.finishAll();
        TerminalNotificationService.stop(this);
        finishAndRemoveTask();
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (isExitIntent(intent)) {
            exitApp();
            return;
        }
        captureLaunchIntent(intent);
        maybeHandlePendingIntent();
    }

    @Override protected void onStart() {
        super.onStart();
        isVisible = true;
        registerReloadReceiver();
        if (TerminalSessions.list().isEmpty()) {
            if (!installing && !(full && !Bootstrap.isInstalled(this))) {
                startShell();
                startedFresh = true;
                readyForIntents = true;
                maybeHandlePendingIntent();
            }
        } else {
            if (!isFinishing()) restoreCurrentSession();
            readyForIntents = true;
            maybeHandlePendingIntent();
            TerminalSessions.updateNotification();
            if (terminal != null) terminal.onScreenUpdated();
            if (drawer != null) drawer.refresh();
        }
        if (bellPlayer == null) bellPlayer = new BellPlayer(this);
        if (settings.hideSoftKeyboardOnStartup && terminal != null) {
            terminal.post(new Runnable() {
                @Override public void run() { hideKeyboard(); }
            });
        }
    }

    @Override protected void onStop() {
        super.onStop();
        isVisible = false;
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null) current = TerminalSessions.getCurrent();
        if (current != null) {
            prefs().edit().putString(PREF_CURRENT_SESSION, current.mHandle).apply();
        }
        unregisterReloadReceiver();
        if (drawer != null) drawer.close();
        if (extraKeys != null) extraKeys.clearModifiers();
    }

    @Override protected void onDestroy() {
        unregisterReloadReceiver();
        wallpaperBlurGeneration++;
        if (bellPlayer != null) {
            bellPlayer.release();
            bellPlayer = null;
        }
        TerminalSessions.detach(this);
        wallpaperPreview = null;
        // A wallpaper blur worker or the next draw may still hold these; let GC reclaim them.
        wallpaperBitmap = null;
        blurredWallpaperBitmap = null;
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (drawer != null && drawer.isOpen()) {
            drawer.close();
        } else {
            super.onBackPressed();
        }
    }

    @Override public void onCreateContextMenu(ContextMenu menu, View view, ContextMenu.ContextMenuInfo info) {
        super.onCreateContextMenu(menu, view, info);
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : TerminalSessions.getCurrent();
        if (view != terminal || current == null) return;
        hideKeyboard();
        menu.add(Menu.NONE, CONTEXT_SESSIONS, 0, "Sessions");
        menu.add(Menu.NONE, CONTEXT_SELECT_URL, 1, "Select URL");
        menu.add(Menu.NONE, CONTEXT_SHARE_TRANSCRIPT, 2, "Select all and share");
        menu.add(Menu.NONE, CONTEXT_RESET_TERMINAL, 3, "Reset terminal");
        menu.add(Menu.NONE, CONTEXT_KILL_PROCESS, 4, "Kill process (" + current.getPid() + ")")
                .setEnabled(current.isRunning());
        menu.add(Menu.NONE, CONTEXT_DETAILS, 5, "Terminal details");
        menu.add(Menu.NONE, CONTEXT_STORAGE, 6, "Storage access");
        menu.add(Menu.NONE, CONTEXT_KEEP_SCREEN_ON, 7, "Keep screen on")
                .setCheckable(true).setChecked(keepScreenOn);
        menu.add(Menu.NONE, CONTEXT_ABOUT_HELP, 8, "About & help");
        menu.add(Menu.NONE, CONTEXT_EXIT, 9, "Exit");
    }

    @Override public boolean onContextItemSelected(MenuItem item) {
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : TerminalSessions.getCurrent();
        switch (item.getItemId()) {
            case CONTEXT_SESSIONS:
                openDrawer();
                return true;
            case CONTEXT_SELECT_URL:
                showUrlSelection();
                return true;
            case CONTEXT_SHARE_TRANSCRIPT:
                shareTranscript();
                return true;
            case CONTEXT_RESET_TERMINAL:
                if (current != null) {
                    current.reset();
                    message("Terminal reset");
                }
                return true;
            case CONTEXT_KILL_PROCESS:
                confirmKillProcess();
                return true;
            case CONTEXT_DETAILS:
                showDetails();
                return true;
            case CONTEXT_STORAGE:
                storageAction();
                return true;
            case CONTEXT_KEEP_SCREEN_ON:
                toggleKeepScreenOn();
                return true;
            case CONTEXT_ABOUT_HELP:
                showAboutHelp();
                return true;
            case CONTEXT_EXIT:
                confirmExit();
                return true;
            default:
                return super.onContextItemSelected(item);
        }
    }

    private void showDetails() {
        hideKeyboard();
        if (activeDetails != null && activeDetails.isShowing()) return;
        activeDetails = new TerminalDetailsDialog(this);
        activeDetails.show();
    }

    private void showUrlSelection() {
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null || current.getEmulator() == null) return;
        String text = current.getEmulator().getScreen().getTranscriptText();
        LinkedHashSet<CharSequence> urlSet = extractUrls(text);
        if (urlSet.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setMessage("No URL found in the terminal")
                    .setPositiveButton("Close", null)
                    .show();
            return;
        }
        final CharSequence[] urls = urlSet.toArray(new CharSequence[0]);
        Collections.reverse(Arrays.asList(urls));
        final AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Select URL")
                .setItems(urls, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface di, int which) {
                        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(ClipData.newPlainText("url", urls[which]));
                        }
                        message("URL copied to clipboard");
                    }
                })
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface di) {
                ListView list = dialog.getListView();
                list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
                    @Override public boolean onItemLongClick(AdapterView<?> parent, View view,
                                                           int position, long id) {
                        dialog.dismiss();
                        String url = urls[position].toString();
                        if (url.startsWith("www.")) url = "http://" + url;
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                        } catch (ActivityNotFoundException unavailable) {
                            message("No browser available");
                        }
                        return true;
                    }
                });
            }
        });
        dialog.show();
    }

    private static LinkedHashSet<CharSequence> extractUrls(String text) {
        LinkedHashSet<CharSequence> urlSet = new LinkedHashSet<>();
        Matcher matcher = URL_PATTERN.matcher(text);
        while (matcher.find()) {
            int matchStart = matcher.start(1);
            int matchEnd = matcher.end();
            urlSet.add(text.substring(matchStart, matchEnd));
        }
        return urlSet;
    }

    private void shareTranscript() {
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null || current.getEmulator() == null) return;
        String text = current.getEmulator().getScreen().getTranscriptTextWithoutJoinedLines().trim();
        final int MAX_LENGTH = 100_000;
        if (text.length() > MAX_LENGTH) {
            int cutOffIndex = text.length() - MAX_LENGTH;
            int nextNewlineIndex = text.indexOf('\n', cutOffIndex);
            if (nextNewlineIndex != -1 && nextNewlineIndex != text.length() - 1) {
                cutOffIndex = nextNewlineIndex + 1;
            }
            text = text.substring(cutOffIndex).trim();
        }
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, text);
        intent.putExtra(Intent.EXTRA_SUBJECT, "Termux transcript");
        try {
            startActivity(Intent.createChooser(intent, "Share transcript"));
        } catch (ActivityNotFoundException unavailable) {
            message("No app available to share");
        }
    }

    private void doPaste() {
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null || current.getEmulator() == null) return;
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        ClipData clipData = clipboard.getPrimaryClip();
        if (clipData == null || clipData.getItemCount() == 0) return;
        CharSequence paste = clipData.getItemAt(0).coerceToText(this);
        if (paste != null && paste.length() > 0) current.getEmulator().paste(paste.toString());
    }

    private void confirmKillProcess() {
        final TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null) return;
        final int pid = current.getPid();
        new AlertDialog.Builder(this)
                .setTitle("Kill process?")
                .setMessage("Stop the running shell (PID " + pid + ")?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Kill", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (current.isRunning()) current.finishIfRunning();
                        message("Process stopped");
                    }
                })
                .show();
    }

    private void showAboutHelp() {
        hideKeyboard();
        String version = "1.0.0";
        try {
            version = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception ignored) {
        }
        new AlertDialog.Builder(this)
                .setTitle("About & help")
                .setMessage((full ? "Termux Full " : "Termux Lite ") + version
                        + "\nPackage " + getPackageName() + "\n\n"
                        + "Swipe from the left edge or choose More… → Sessions to manage up to 8 "
                        + "sessions. Tap a session to switch, long-press to rename or close it. "
                        + "New session supports a long-press for naming, and Failsafe starts a "
                        + "system shell.\n\n"
                        + "Long-press the terminal: Copy / Paste, or More for Sessions, Select URL, "
                        + "Select all and share, Reset terminal, Kill process, Terminal details, "
                        + "Storage access, Keep screen on, About & help and Exit.\n\n"
                        + "CTRL/ALT then next key · FN then arrows/function keys · KBD toggles "
                        + "keyboard (long-press toggles extra keys) · swipe up on / or - for \\ or | · "
                        + "pinch changes text size\n"
                        + "Ctrl+Alt+letters: n/p switch sessions, c new, r rename, u URLs, v paste, "
                        + "m menu, k keyboard, +/- text size, 1-9 jump to session\n"
                        + "Storage at ~/storage · Run exit to close a session\n\n"
                        + "GPLv3 · terminal modules from Termux v0.73")
                .setPositiveButton("Close", null)
                .show();
    }

    private void ensureStorage() {
        if (Storage.hasAccess(this)) {
            setupStorage(false);
            return;
        }
        SharedPreferences prefs = prefs();
        if (!prefs.getBoolean(PREF_STORAGE_ASKED, false)) {
            prefs.edit().putBoolean(PREF_STORAGE_ASKED, true).apply();
            Storage.request(this, REQUEST_STORAGE);
        }
    }

    private void storageAction() {
        if (Storage.hasAccess(this)) {
            setupStorage(true);
            return;
        }
        SharedPreferences prefs = prefs();
        boolean asked = prefs.getBoolean(PREF_STORAGE_ASKED, false);
        if (asked && Build.VERSION.SDK_INT >= 23
                && !shouldShowRequestPermissionRationale(Storage.PERMISSIONS[0])) {
            openAppSettings();
            return;
        }
        prefs.edit().putBoolean(PREF_STORAGE_ASKED, true).apply();
        Storage.request(this, REQUEST_STORAGE);
    }

    private void openAppSettings() {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName())));
        } catch (ActivityNotFoundException unavailable) {
            message("Open Android Settings → Apps → " + getPackageName());
        }
    }

    private void setupStorage(final boolean announce) {
        if (!Storage.hasAccess(this)) {
            if (announce) storageAction();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                String result;
                try {
                    File home = homeDir();
                    if (!home.isDirectory() && !home.mkdirs()) {
                        throw new IOException("Cannot create " + home);
                    }
                    Storage.setup(home);
                    result = null;
                } catch (IOException | RuntimeException problem) {
                    result = problem.getMessage();
                }
                final String failure = result;
                if (!announce) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isDestroyed()) return;
                        message(failure == null
                                ? "Storage ready at ~/storage"
                                : "Storage setup failed: " + failure);
                    }
                });
            }
        }, "storage-setup").start();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        if (request != REQUEST_STORAGE) return;
        if (Storage.hasAccess(this)) setupStorage(true);
        else message("Storage permission denied");
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        switch (request) {
            case PICK_TERMINAL_FONT:
                if ("content".equals(uri.getScheme())) importTerminalFont(uri);
                break;
            case PICK_BANGLA_FONT:
                if ("content".equals(uri.getScheme())) importBanglaFont(uri);
                break;
            case PICK_WALLPAPER:
                importWallpaper(uri);
                break;
            case PICK_COLORS:
                importColors(uri);
                break;
            default:
                break;
        }
    }

    @Override public void onSessionTextChanged(TerminalSession session) {
        if (terminal != null && terminal.getCurrentSession() == session) {
            terminal.onScreenUpdated();
        }
    }

    @Override public void onSessionTitleChanged(TerminalSession session) {
        if (drawer != null) drawer.refresh();
    }

    @Override public void onSessionFinished(TerminalSession finished) {
        if (extraKeys != null) extraKeys.clearModifiers();
        if (exiting) return;
        if (TerminalSessions.indexOf(finished) < 0) {
            if (drawer != null) drawer.refresh();
            TerminalSessions.updateNotification();
            return;
        }
        String title = sessionTitle(finished);
        boolean wasCurrent = finished == terminal.getCurrentSession()
                || finished == TerminalSessions.getCurrent();
        int status = finished.getExitStatus();
        if (status == 0 || status == 130) {
            TerminalSessions.remove(finished);
            if (drawer != null) drawer.refresh();
            TerminalSessions.updateNotification();
            if (wasCurrent) {
                TerminalSession next = TerminalSessions.getCurrent();
                if (next == null) finishNoSessions();
                else switchToSession(next, true);
            } else if (isVisible) {
                message(title + " finished");
            }
        } else {
            if (drawer != null) drawer.refresh();
            TerminalSessions.updateNotification();
            if (isVisible && !wasCurrent) message(title + " finished");
        }
    }

    @Override public void onSessionClipboardText(TerminalSession session, String text) {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (clipboard != null) clipboard.setPrimaryClip(ClipData.newPlainText("Terminal", text));
    }

    @Override public void onSessionBell(TerminalSession session) {
        if (isVisible && bellPlayer != null) bellPlayer.bell(settings.bellBehaviour);
    }

    @Override public void onSessionColorsChanged(TerminalSession session) {
        if (terminal != null && terminal.getCurrentSession() == session) {
            terminal.invalidate();
            applyChromeColors();
        }
    }

    @Override public void onSessionSelected(TerminalSession session) {
        if (session != null) switchToSession(session, true);
    }

    @Override public void onSessionLongPressed(TerminalSession session) {
        showSessionMenu(session);
    }

    @Override public void onNewSession() {
        addNewSession(false, null);
    }

    @Override public void onNewSessionLongPressed() {
        promptText("New named session", "", "Create", new TextAction() {
            @Override public void onText(String text) {
                String name = text.trim();
                addNewSession(false, name.isEmpty() ? null : name);
            }
        });
    }

    @Override public void onFailsafeSession() {
        addNewSession(true, null);
    }

    @Override public void onKeyboardClicked() {
        if (drawer != null) drawer.close();
        toggleKeyboard();
    }

    @Override public void onKeyboardLongPressed() {
        if (drawer != null) drawer.close();
        toggleShowExtraKeys();
    }

    @Override public void onCloseClicked() {
        if (drawer != null) drawer.close();
    }

    @Override public boolean canEdgeSwipe() {
        return !exiting && !copyMode && drawer != null && !drawer.isOpen();
    }

    @Override public void onEdgeSwipe() {
        openDrawer();
    }

    private void openDrawer() {
        if (exiting || copyMode || drawer == null || drawer.isOpen()) return;
        drawer.open();
    }

    @Override public void onExtraKey(ExtraKeysBar bar, String name) {
        sendExtraKey(name);
    }

    @Override public void onKeyboardTap() {
        toggleKeyboard();
    }

    @Override public void onKeyboardLongPress() {
        toggleShowExtraKeys();
    }

    private void sendExtraKey(String name) {
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        if (current == null) return;
        int mods = 0;
        boolean control = extraKeys != null && extraKeys.consumeControl();
        boolean alt = extraKeys != null && extraKeys.consumeAlt();
        boolean fn = extraKeys != null && extraKeys.consumeFn();
        if (control) mods |= KeyHandler.KEYMOD_CTRL;
        if (alt) mods |= KeyHandler.KEYMOD_ALT;
        if ("SPACE".equals(name)) {
            writeLiteral(" ", mods, current);
            return;
        }
        int code = ExtraKeys.keyCode(name);
        if (code != 0) {
            if (fn) {
                // FN does not alter named keys other than serving as a one-shot modifier.
            }
            if (terminal.getCurrentSession() == current && current.getEmulator() != null) {
                terminal.handleKeyCode(code, mods);
            }
            return;
        }
        if (fn && name.length() > 0) {
            int cp = name.codePointAt(0);
            if (applyFnCodePoint(cp, current)) return;
        }
        writeLiteral(name, mods, current);
    }

    private void writeLiteral(String text, int mods, TerminalSession session) {
        if (session == null || text == null || text.isEmpty()) return;
        boolean ctrl = (mods & KeyHandler.KEYMOD_CTRL) != 0;
        boolean alt = (mods & KeyHandler.KEYMOD_ALT) != 0;
        if (text.codePointCount(0, text.length()) == 1) {
            int codePoint = text.codePointAt(0);
            if (ctrl) codePoint = controlCode(codePoint);
            session.writeCodePoint(alt, codePoint);
        } else {
            if (alt) session.write("\033");
            session.write(text);
        }
    }

    private static int controlCode(int codePoint) {
        if (codePoint >= 'a' && codePoint <= 'z') return codePoint - 'a' + 1;
        if (codePoint >= 'A' && codePoint <= 'Z') return codePoint - 'A' + 1;
        switch (codePoint) {
            case ' ': case '2': return 0;
            case '[': case '3': return 27;
            case '\\': case '4': return 28;
            case ']': case '5': return 29;
            case '^': case '6': return 30;
            case '_': case '7': case '/': return 31;
            case '8': return 127;
            default: return codePoint;
        }
    }

    private boolean applyFnCodePoint(int codePoint, TerminalSession session) {
        if (session == null) return false;
        int resultingKeyCode = -1;
        int resultingCodePoint = -1;
        boolean altDown = false;
        int lowerCase = Character.toLowerCase(codePoint);
        switch (lowerCase) {
            case 'w': resultingKeyCode = KeyEvent.KEYCODE_DPAD_UP; break;
            case 'a': resultingKeyCode = KeyEvent.KEYCODE_DPAD_LEFT; break;
            case 's': resultingKeyCode = KeyEvent.KEYCODE_DPAD_DOWN; break;
            case 'd': resultingKeyCode = KeyEvent.KEYCODE_DPAD_RIGHT; break;
            case 'p': resultingKeyCode = KeyEvent.KEYCODE_PAGE_UP; break;
            case 'n': resultingKeyCode = KeyEvent.KEYCODE_PAGE_DOWN; break;
            case 't': resultingKeyCode = KeyEvent.KEYCODE_TAB; break;
            case 'i': resultingKeyCode = KeyEvent.KEYCODE_INSERT; break;
            case 'h': resultingCodePoint = '~'; break;
            case 'u': resultingCodePoint = '_'; break;
            case 'l': resultingCodePoint = '|'; break;
            case '1': case '2': case '3': case '4': case '5':
            case '6': case '7': case '8': case '9':
                resultingKeyCode = (codePoint - '1') + KeyEvent.KEYCODE_F1;
                break;
            case '0': resultingKeyCode = KeyEvent.KEYCODE_F10; break;
            case 'e': resultingCodePoint = 27; break;
            case '.': resultingCodePoint = 28; break;
            case 'b': case 'f': case 'x':
                resultingCodePoint = lowerCase;
                altDown = true;
                break;
            case 'v':
                resultingCodePoint = -1;
                try {
                    AudioManager audio = (AudioManager) getSystemService(AUDIO_SERVICE);
                    if (audio != null) {
                        audio.adjustSuggestedStreamVolume(AudioManager.ADJUST_SAME,
                                AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                    }
                } catch (RuntimeException ignored) {
                }
                break;
            case 'q': case 'k':
                toggleShowExtraKeys();
                break;
            default:
                break;
        }
        if (resultingKeyCode != -1) {
            TerminalEmulator emulator = session.getEmulator();
            if (emulator != null) {
                String code = KeyHandler.getCode(resultingKeyCode, 0,
                        emulator.isCursorKeysApplicationMode(), emulator.isKeypadApplicationMode());
                if (code != null) session.write(code);
            }
        } else if (resultingCodePoint != -1) {
            session.writeCodePoint(altDown, resultingCodePoint);
        }
        return true;
    }

    private void dispatchShortcut(int action, TerminalSession session) {
        switch (action) {
            case TermuxProperties.SHORTCUT_CREATE_SESSION:
                addNewSession(false, null);
                break;
            case TermuxProperties.SHORTCUT_PREVIOUS_SESSION:
                switchToSession(false);
                break;
            case TermuxProperties.SHORTCUT_NEXT_SESSION:
                switchToSession(true);
                break;
            case TermuxProperties.SHORTCUT_RENAME_SESSION:
                renameSession(session);
                break;
            default:
                break;
        }
    }

    private void switchToSession(boolean forward) {
        List<TerminalSession> sessions = TerminalSessions.list();
        if (sessions.isEmpty()) return;
        TerminalSession current = terminal != null ? terminal.getCurrentSession() : null;
        int index = sessions.indexOf(current);
        if (forward) {
            if (++index >= sessions.size()) index = 0;
        } else {
            if (--index < 0) index = sessions.size() - 1;
        }
        switchToSession(sessions.get(index), true);
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent e, TerminalSession current) {
        if (exiting || current == null) return false;
        if (handleVirtualKeys(keyCode, e, true)) return true;
        if (keyCode == KeyEvent.KEYCODE_ENTER && !current.isRunning()) {
            removeFinishedSession(current);
            return true;
        }
        if (e.isCtrlPressed() && e.isAltPressed()) {
            int unicodeChar = e.getUnicodeChar(0);
            if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN || unicodeChar == 'n') {
                switchToSession(true);
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_UP || unicodeChar == 'p') {
                switchToSession(false);
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                openDrawer();
            } else if (keyCode == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (drawer != null) drawer.close();
            } else if (unicodeChar == 'k') {
                toggleKeyboard();
            } else if (unicodeChar == 'm') {
                terminal.showContextMenu();
            } else if (unicodeChar == 'r') {
                renameSession(current);
            } else if (unicodeChar == 'c') {
                addNewSession(false, null);
            } else if (unicodeChar == 'u') {
                showUrlSelection();
            } else if (unicodeChar == 'v') {
                doPaste();
            } else if (unicodeChar == '+' || e.getUnicodeChar(KeyEvent.META_SHIFT_ON) == '+') {
                changeFontSize(true);
            } else if (unicodeChar == '-') {
                changeFontSize(false);
            } else if (unicodeChar >= '1' && unicodeChar <= '9') {
                int num = unicodeChar - '1';
                List<TerminalSession> sessions = TerminalSessions.list();
                if (sessions.size() > num) switchToSession(sessions.get(num), true);
            }
            return true;
        }
        return false;
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent e) {
        return handleVirtualKeys(keyCode, e, false);
    }

    private boolean handleVirtualKeys(int keyCode, KeyEvent event, boolean down) {
        InputDevice inputDevice = event.getDevice();
        if (inputDevice != null && inputDevice.getKeyboardType() == InputDevice.KEYBOARD_TYPE_ALPHABETIC) {
            return false;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            virtualControlKeyDown = down;
            return true;
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            virtualFnKeyDown = down;
            return true;
        }
        return false;
    }

    @Override public float onScale(float scale) {
        if (scale > 0.90f && scale < 1.10f) return scale;
        changeFontSize(scale > 1);
        return 1;
    }

    @Override public boolean readControlKey() {
        boolean extra = extraKeys != null && extraKeys.consumeControl();
        return extra || virtualControlKeyDown;
    }

    @Override public boolean readAltKey() {
        return extraKeys != null && extraKeys.consumeAlt();
    }

    @Override public boolean onCodePoint(int codePoint, boolean ctrlDown, TerminalSession session) {
        if (exiting || session == null) return false;
        boolean fn = (extraKeys != null && extraKeys.consumeFn()) || virtualFnKeyDown;
        if (fn) return applyFnCodePoint(codePoint, session);
        if (!session.isRunning() && (codePoint == '\r' || codePoint == '\n')) {
            removeFinishedSession(session);
            return true;
        }
        if (ctrlDown) {
            if (codePoint == 106 && !session.isRunning()) {
                removeFinishedSession(session);
                return true;
            }
            int action = settings.shortcutAction(codePoint);
            if (action != 0) {
                dispatchShortcut(action, session);
                return true;
            }
        }
        return false;
    }

    @Override public void onSingleTapUp(MotionEvent e) {
        keyboardShown = true;
        terminal.requestFocus();
        InputMethodManager input = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (input != null) input.showSoftInput(terminal, 0);
    }

    @Override public boolean shouldBackButtonBeMappedToEscape() {
        return settings.backIsEscape;
    }

    @Override public void copyModeChanged(boolean copyMode) {
        this.copyMode = copyMode;
        if (copyMode && drawer != null && drawer.isOpen()) drawer.close();
    }

    @Override public boolean onLongPress(MotionEvent e) {
        return false;
    }

    int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
