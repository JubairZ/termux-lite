package org.liteshell.terminal;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.termux.terminal.TerminalColors;
import com.termux.terminal.TextStyle;

import java.util.Properties;

/** Expanded Terminal details dialog: fonts, colors, wallpaper and behavior settings. */
final class TerminalDetailsDialog {
    private static final int TEXT_PRIMARY = 0xffe0e9f2;
    private static final int TEXT_SECONDARY = 0xff8fa3b8;
    private static final int ACCENT = 0xff59e2bb;
    private static final int DANGER = 0xffff9e9e;
    private static final int PANEL = 0xff151e28;
    private static final int FIELD = 0xff1e2b38;

    private final MainActivity main;
    private AlertDialog dialog;
    private ScrollView scroll;
    private LinearLayout body;
    private WallpaperView preview;

    TerminalDetailsDialog(MainActivity main) {
        this.main = main;
    }

    void show() {
        scroll = new ScrollView(main);
        scroll.setFillViewport(true);
        body = new LinearLayout(main);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(main.dp(18), main.dp(6), main.dp(18), main.dp(10));
        scroll.addView(body, new FrameLayout.LayoutParams(-1, -2));
        build();
        dialog = new AlertDialog.Builder(main)
                .setTitle("Terminal details")
                .setView(scroll)
                .setPositiveButton("Close", null)
                .create();
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface unused) {
                if (preview != null) {
                    main.detachWallpaperPreview(preview);
                    preview = null;
                }
                main.onDetailsDismissed(TerminalDetailsDialog.this);
            }
        });
        dialog.show();
    }

    boolean isShowing() {
        return dialog != null && dialog.isShowing();
    }

    void rebuild() {
        if (dialog == null || !dialog.isShowing()) return;
        int y = scroll.getScrollY();
        build();
        scroll.post(new Runnable() {
            @Override public void run() {
                if (scroll != null) scroll.scrollTo(0, y);
            }
        });
    }

    private void build() {
        body.removeAllViews();
        preview = null;
        buildTextSize();
        divider();
        buildTerminalFont();
        divider();
        buildBanglaFont();
        divider();
        buildColors();
        divider();
        buildWallpaper();
        divider();
        buildBehavior();
    }

    private TextView section(String text) {
        TextView label = new TextView(main);
        label.setText(text);
        label.setTextSize(12);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        label.setTextColor(ACCENT);
        label.setAllCaps(true);
        label.setLetterSpacing(0.08f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = main.dp(8);
        params.bottomMargin = main.dp(4);
        label.setLayoutParams(params);
        return label;
    }

    private TextView note(String text) {
        TextView label = new TextView(main);
        label.setText(text);
        label.setTextSize(13);
        label.setTextColor(TEXT_SECONDARY);
        label.setLineSpacing(main.dp(2), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = main.dp(4);
        label.setLayoutParams(params);
        return label;
    }

    private TextView actionButton(String text, int color, View.OnClickListener listener) {
        TextView button = new TextView(main);
        button.setText(text);
        button.setTextSize(14);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setTextColor(color);
        button.setGravity(Gravity.CENTER);
        button.setMinHeight(main.dp(40));
        button.setPadding(main.dp(12), main.dp(8), main.dp(12), main.dp(8));
        button.setBackgroundResource(R.drawable.key);
        button.setFocusable(true);
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMargins(0, main.dp(4), main.dp(6), 0);
        button.setLayoutParams(params);
        return button;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(main);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = main.dp(2);
        row.setLayoutParams(params);
        return row;
    }

    private void divider() {
        View view = new View(main);
        view.setBackgroundColor(0xff1e2b38);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, main.dp(1));
        params.topMargin = main.dp(14);
        params.bottomMargin = main.dp(4);
        view.setLayoutParams(params);
        body.addView(view);
    }

    private TextView previewBox(String text, Typeface typeface, float sizeSp) {
        TextView view = new TextView(main);
        view.setText(text);
        view.setTypeface(typeface);
        view.setTextSize(sizeSp);
        view.setGravity(Gravity.CENTER);
        view.setTextColor(TEXT_PRIMARY);
        view.setBackgroundColor(PANEL);
        view.setPadding(main.dp(8), main.dp(16), main.dp(8), main.dp(12));
        view.setLineSpacing(main.dp(3), 1f);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = main.dp(6);
        view.setLayoutParams(params);
        return view;
    }

    private SeekBar slider(int max, int value, SeekBar.OnSeekBarChangeListener listener) {
        SeekBar seek = new SeekBar(main);
        seek.setMax(max);
        seek.setProgress(Math.max(0, Math.min(max, value)));
        seek.setOnSeekBarChangeListener(listener);
        return seek;
    }

    private void buildTextSize() {
        body.addView(section("Text size"));
        final TextView value = note(main.currentFontSize() + " sp");
        body.addView(value);
        SeekBar seek = slider(19, main.currentFontSize() - 9,
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        int sp = 9 + progress;
                        value.setText(sp + " sp");
                        if (fromUser) main.setFontSize(sp);
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar) {}
                    @Override public void onStopTrackingTouch(SeekBar bar) {}
                });
        body.addView(seek);
        LinearLayout row = row();
        row.addView(actionButton("A−", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.changeFontSize(false);
                rebuild();
            }
        }));
        row.addView(actionButton("A+", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.changeFontSize(true);
                rebuild();
            }
        }));
        body.addView(row);
        body.addView(note("Pinch in the terminal or use Ctrl+Alt+Plus / Ctrl+Alt+Minus to change text size."));
    }

    private void buildTerminalFont() {
        body.addView(section("Terminal font"));
        body.addView(previewBox("Terminal 0123456789\n~ $ echo Hello World", 
                main.currentTerminalTypeface(), 17f));
        body.addView(note(main.hasCustomTerminalFont()
                ? "Custom font: ~/.termux/font.ttf"
                : "System monospace (default)"));
        LinearLayout row = row();
        row.addView(actionButton("Choose TTF/OTF", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.pickFile("*/*", MainActivity.PICK_TERMINAL_FONT, "Android file picker unavailable");
            }
        }));
        if (main.hasCustomTerminalFont()) {
            row.addView(actionButton("Reset", DANGER, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    main.resetTerminalFont();
                    rebuild();
                }
            }));
        }
        body.addView(row);
        body.addView(note("TrueType or OpenType font up to 8 MB. Stored at ~/.termux/font.ttf."));
    }

    private void buildBanglaFont() {
        body.addView(section("Bangla font"));
        body.addView(previewBox("বাংলা ভাষা · শিক্ষা · যুক্তাক্ষর\nআমার সোনার বাংলা", 
                main.currentBanglaTypeface(), 20f));
        body.addView(note(main.hasCustomBanglaFont()
                ? "Custom Bangla font"
                : "Noto Sans Bengali (bundled)"));
        LinearLayout row = row();
        row.addView(actionButton("Choose TTF/OTF", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.pickFile("*/*", MainActivity.PICK_BANGLA_FONT, "Android file picker unavailable");
            }
        }));
        if (main.hasCustomBanglaFont()) {
            row.addView(actionButton("Reset", DANGER, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    main.resetBanglaFont();
                    rebuild();
                }
            }));
        }
        body.addView(row);
        body.addView(note("Unicode Bangla TTF or OTF up to 4 MB. Used for Bangla shaping in the terminal."));
    }

    private void buildColors() {
        body.addView(section("Colors & theme"));
        body.addView(note("Current theme: " + ColorThemes.currentThemeName()));
        int[] current = TerminalColors.COLOR_SCHEME.mDefaultColors;
        LinearLayout primary = row();
        addSwatch(primary, "BG " + ColorThemes.toHex(current[TextStyle.COLOR_INDEX_BACKGROUND]),
                current[TextStyle.COLOR_INDEX_BACKGROUND]);
        addSwatch(primary, "FG " + ColorThemes.toHex(current[TextStyle.COLOR_INDEX_FOREGROUND]),
                current[TextStyle.COLOR_INDEX_FOREGROUND]);
        addSwatch(primary, "Cursor " + ColorThemes.toHex(current[TextStyle.COLOR_INDEX_CURSOR]),
                current[TextStyle.COLOR_INDEX_CURSOR]);
        body.addView(primary);
        for (int rowIndex = 0; rowIndex < 2; rowIndex++) {
            LinearLayout swatches = row();
            for (int i = 0; i < 8; i++) {
                View swatch = new View(main);
                swatch.setBackgroundColor(current[rowIndex * 8 + i]);
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, main.dp(18), 1f);
                params.setMargins(1, main.dp(2), 1, main.dp(2));
                swatches.addView(swatch, params);
            }
            body.addView(swatches);
        }

        LinearLayout row1 = row();
        row1.addView(actionButton("Choose theme", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                chooseTheme();
            }
        }));
        row1.addView(actionButton("Quick hex colors", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                editHexColors();
            }
        }));
        body.addView(row1);

        LinearLayout row2 = row();
        row2.addView(actionButton("Edit colors.properties", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                editColorsText();
            }
        }));
        row2.addView(actionButton("Import file", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.pickFile("*/*", MainActivity.PICK_COLORS, "Android file picker unavailable");
            }
        }));
        body.addView(row2);

        LinearLayout row3 = row();
        row3.addView(actionButton("Copy colors.properties", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                String text = main.exportColorsText();
                ClipboardManager clipboard = (ClipboardManager) main.getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("colors.properties", text));
                    main.message("Color scheme copied to clipboard");
                }
            }
        }));
        row3.addView(actionButton("Reset colors", DANGER, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.resetColorsNow();
                main.message("Colors reset to Midnight");
                rebuild();
            }
        }));
        body.addView(row3);
        body.addView(note("Saved to ~/.termux/colors.properties and applied to every session. "
                + "Supported keys: foreground, background, cursor, color0–color255."));
    }

    private void addSwatch(LinearLayout parent, String label, int color) {
        TextView swatch = new TextView(main);
        swatch.setText(label);
        swatch.setTextSize(11);
        swatch.setGravity(Gravity.CENTER);
        swatch.setPadding(main.dp(4), main.dp(6), main.dp(4), main.dp(6));
        swatch.setBackgroundColor(color);
        int luminance = (int) (0.299 * ((color >> 16) & 0xff)
                + 0.587 * ((color >> 8) & 0xff) + 0.114 * (color & 0xff));
        swatch.setTextColor(luminance > 140 ? 0xff111111 : 0xfff5f5f5);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.setMargins(1, main.dp(2), 1, main.dp(2));
        parent.addView(swatch, params);
    }

    private void chooseTheme() {
        final String[] names = ColorThemes.names();
        int selected = -1;
        String current = ColorThemes.currentThemeName();
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(current)) {
                selected = i;
                break;
            }
        }
        new AlertDialog.Builder(main)
                .setTitle("Color theme")
                .setSingleChoiceItems(names, selected, new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        d.dismiss();
                        String error = main.selectThemePreset(which);
                        if (error != null) main.message(error);
                        rebuild();
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private EditText field(String hint, String value) {
        EditText input = new EditText(main);
        input.setSingleLine(true);
        input.setHint(hint);
        input.setText(value);
        input.setTextColor(TEXT_PRIMARY);
        input.setHintTextColor(0xff6f8296);
        input.setBackgroundColor(FIELD);
        input.setPadding(main.dp(10), main.dp(8), main.dp(10), main.dp(8));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = main.dp(6);
        input.setLayoutParams(params);
        return input;
    }

    private void editHexColors() {
        Properties props = ColorThemes.propertiesFromCurrent();
        LinearLayout container = new LinearLayout(main);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(main.dp(20), main.dp(8), main.dp(20), main.dp(4));
        final EditText bg = field("Background #RRGGBB", props.getProperty("background", "#0b1016"));
        final EditText fg = field("Foreground #RRGGBB", props.getProperty("foreground", "#e0e9f2"));
        final EditText cursor = field("Cursor #RRGGBB", props.getProperty("cursor", "#59e2bb"));
        container.addView(bg);
        container.addView(fg);
        container.addView(cursor);
        container.addView(note("Use #RGB or #RRGGBB. Missing # is accepted. All other palette colors stay unchanged."));
        new AlertDialog.Builder(main)
                .setTitle("Quick hex colors")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Apply", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String[] values = {bg.getText().toString(), fg.getText().toString(),
                                cursor.getText().toString()};
                        String[] keys = {"background", "foreground", "cursor"};
                        Properties updated = ColorThemes.propertiesFromCurrent();
                        for (int i = 0; i < keys.length; i++) {
                            int color = ColorThemes.parseHex(values[i]);
                            if (color == 0) {
                                main.message("Invalid color for " + keys[i] + ": " + values[i]);
                                return;
                            }
                            updated.setProperty(keys[i], ColorThemes.toHex(color));
                        }
                        String error = main.saveCustomColors(updated);
                        if (error != null) main.message(error);
                        else main.message("Colors applied");
                        rebuild();
                    }
                })
                .show();
    }

    private void editColorsText() {
        final EditText input = field("foreground=#e0e9f2", main.exportColorsText());
        input.setSingleLine(false);
        input.setGravity(Gravity.LEFT | Gravity.TOP);
        input.setMinLines(8);
        input.setTypeface(Typeface.MONOSPACE);
        FrameLayout container = new FrameLayout(main);
        container.setPadding(main.dp(20), main.dp(8), main.dp(20), main.dp(4));
        container.addView(input, new FrameLayout.LayoutParams(-1, main.dp(220)));
        new AlertDialog.Builder(main)
                .setTitle("colors.properties")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String error = main.saveColorsText(input.getText().toString());
                        if (error != null) main.message(error);
                        else main.message("Color scheme saved");
                        rebuild();
                    }
                })
                .show();
    }

    private void buildWallpaper() {
        body.addView(section("Wallpaper"));
        preview = new WallpaperView(main);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(-1, main.dp(130));
        previewParams.topMargin = main.dp(6);
        preview.setLayoutParams(previewParams);
        body.addView(preview);
        main.attachWallpaperPreview(preview);

        android.graphics.Bitmap bitmap = main.wallpaperBitmap();
        if (bitmap != null && !bitmap.isRecycled()) {
            body.addView(note("Wallpaper applied: " + bitmap.getWidth() + " × " + bitmap.getHeight()
                    + " · fit " + WallpaperView.FIT_NAMES[main.wallpaperFit()]));
        } else {
            body.addView(note("No wallpaper set. Terminal stays opaque with its theme background."));
        }

        LinearLayout row = row();
        row.addView(actionButton("Choose image", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.pickFile("image/*", MainActivity.PICK_WALLPAPER, "Android image picker unavailable");
            }
        }));
        row.addView(actionButton("Fit: " + WallpaperView.FIT_NAMES[main.wallpaperFit()], ACCENT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        chooseWallpaperFit();
                    }
                }));
        if (bitmap != null || main.hasWallpaperFile()) {
            row.addView(actionButton("Remove", DANGER, new View.OnClickListener() {
                @Override public void onClick(View v) {
                    main.removeWallpaper();
                    rebuild();
                }
            }));
        }
        body.addView(row);

        final TextView opacityValue = note("Opacity: " + main.wallpaperOpacity() + "%");
        body.addView(opacityValue);
        body.addView(slider(100, main.wallpaperOpacity(), new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                opacityValue.setText("Opacity: " + progress + "%");
                if (fromUser) {
                    main.updateWallpaperConfig(main.wallpaperFit(), progress,
                            main.wallpaperDim(), main.wallpaperBlurEnabled());
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        }));

        final TextView dimValue = note("Dark overlay: " + main.wallpaperDim() + "%");
        body.addView(dimValue);
        body.addView(slider(95, main.wallpaperDim(), new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                dimValue.setText("Dark overlay: " + progress + "%");
                if (fromUser) {
                    main.updateWallpaperConfig(main.wallpaperFit(), main.wallpaperOpacity(),
                            progress, main.wallpaperBlurEnabled());
                }
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        }));

        CheckBox blur = checkBox("Blur wallpaper", main.wallpaperBlurEnabled(),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        main.updateWallpaperConfig(main.wallpaperFit(), main.wallpaperOpacity(),
                                main.wallpaperDim(), checked);
                    }
                });
        body.addView(blur);
        LinearLayout resetRow = row();
        resetRow.addView(actionButton("Reset adjustments", ACCENT, new View.OnClickListener() {
            @Override public void onClick(View v) {
                main.updateWallpaperConfig(WallpaperView.FIT_COVER, 100, 35, false);
                rebuild();
            }
        }));
        body.addView(resetRow);
        body.addView(note("JPEG, PNG or WebP up to 10 MB. The image is downscaled and stored privately. "
                + "The terminal becomes transparent while a wallpaper is active; opacity and dark "
                + "overlay keep text readable. Blur is computed in the background."));
    }

    private void chooseWallpaperFit() {
        new AlertDialog.Builder(main)
                .setTitle("Wallpaper fit")
                .setSingleChoiceItems(WallpaperView.FIT_NAMES, main.wallpaperFit(),
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                d.dismiss();
                                main.updateWallpaperConfig(which, main.wallpaperOpacity(),
                                        main.wallpaperDim(), main.wallpaperBlurEnabled());
                                rebuild();
                            }
                        })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private CheckBox checkBox(String label, boolean checked,
                              CompoundButton.OnCheckedChangeListener listener) {
        CheckBox box = new CheckBox(main);
        box.setText(label);
        box.setTextSize(14);
        box.setTextColor(TEXT_PRIMARY);
        box.setChecked(checked);
        box.setPadding(main.dp(2), main.dp(4), main.dp(2), main.dp(4));
        box.setOnCheckedChangeListener(listener);
        return box;
    }

    private void buildBehavior() {
        body.addView(section("Behavior"));
        final TermuxProperties settings = main.settings();

        body.addView(checkBox("Show extra keys bar", settings.showExtraKeys,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("show-extra-keys", String.valueOf(checked));
                    }
                }));

        final TextView bellRow = note("Bell: " + TermuxProperties.bellName(settings.bellBehaviour));
        LinearLayout bellLayout = row();
        bellLayout.addView(actionButton("Bell: " + TermuxProperties.bellName(settings.bellBehaviour),
                ACCENT, new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String next = TermuxProperties.nextBellValue(main.settings().bellBehaviour);
                        if (saveProperty("bell-character", next)) rebuild();
                    }
                }));
        bellLayout.addView(bellRow);
        body.addView(bellLayout);

        body.addView(checkBox("Back key sends Escape", settings.backIsEscape,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("back-key", checked ? "escape" : "back");
                    }
                }));
        body.addView(checkBox("Cursor blink", settings.terminalCursorBlink,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("terminal-cursor-blink", String.valueOf(checked));
                    }
                }));
        body.addView(checkBox("Fullscreen (hide status bar)", settings.fullscreen,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("fullscreen", String.valueOf(checked));
                    }
                }));
        body.addView(checkBox("Black UI chrome", settings.useBlackUi,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("use-black-ui", String.valueOf(checked));
                    }
                }));
        body.addView(checkBox("Hide soft keyboard on startup", settings.hideSoftKeyboardOnStartup,
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        saveProperty("hide-soft-keyboard-on-startup", String.valueOf(checked));
                    }
                }));
        body.addView(checkBox("Keep screen on", main.keepScreenOn(),
                new CompoundButton.OnCheckedChangeListener() {
                    @Override public void onCheckedChanged(CompoundButton button, boolean checked) {
                        main.setKeepScreenOn(checked);
                    }
                }));

        final TextView horizontalValue = note("Horizontal margin: "
                + main.settings().marginHorizontalDp + " dp");
        body.addView(horizontalValue);
        final SeekBar horizontal = slider(32, main.settings().marginHorizontalDp,
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        horizontalValue.setText("Horizontal margin: " + progress + " dp");
                        if (fromUser) {
                            main.updateMargins(progress, main.settings().marginVerticalDp, false);
                        }
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar) {}
                    @Override public void onStopTrackingTouch(SeekBar bar) {
                        main.updateMargins(bar.getProgress(), main.settings().marginVerticalDp, true);
                    }
                });
        body.addView(horizontal);

        final TextView verticalValue = note("Vertical margin: "
                + main.settings().marginVerticalDp + " dp");
        body.addView(verticalValue);
        final SeekBar vertical = slider(32, main.settings().marginVerticalDp,
                new SeekBar.OnSeekBarChangeListener() {
                    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        verticalValue.setText("Vertical margin: " + progress + " dp");
                        if (fromUser) {
                            main.updateMargins(main.settings().marginHorizontalDp, progress, false);
                        }
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar) {}
                    @Override public void onStopTrackingTouch(SeekBar bar) {
                        main.updateMargins(main.settings().marginHorizontalDp, bar.getProgress(), true);
                    }
                });
        body.addView(vertical);

        LinearLayout shortcutRow = row();
        shortcutRow.addView(actionButton("Shortcuts & properties help", ACCENT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        showShortcutsHelp();
                    }
                }));
        shortcutRow.addView(actionButton("Edit termux.properties", ACCENT,
                new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        editPropertiesText();
                    }
                }));
        body.addView(shortcutRow);
        body.addView(note("Settings are stored in ~/.termux/termux.properties. "
                + "Run termux-reload-settings to reload files you edit inside the shell."));
    }

    private boolean saveProperty(String key, String value) {
        String error = main.writeProperty(key, value);
        if (error != null) {
            main.message(error);
            return false;
        }
        return true;
    }

    private void showShortcutsHelp() {
        new AlertDialog.Builder(main)
                .setTitle("Shortcuts & properties")
                .setMessage("Extra keys\n"
                        + "• CTRL / ALT / FN are one-shot modifiers for the next key.\n"
                        + "• KBD toggles the soft keyboard; long-press KBD toggles the extra-keys bar.\n"
                        + "• Swipe up on / or - for \\ or |.\n"
                        + "• Hold an arrow key to repeat it.\n"
                        + "• With FN: w/a/s/d arrows, p/n PageUp/PageDown, t Tab, i Insert, "
                        + "h ~, u _, l |, 1-9 F1-F9, 0 F10, e Esc, . Ctrl+\\, b/f/x Alt+B/F/X, "
                        + "v volume panel, q/k toggle extra keys.\n"
                        + "• Volume Down acts as CTRL and Volume Up as FN on non-alphabetic keyboards.\n\n"
                        + "Ctrl+Alt shortcuts\n"
                        + "• n / p or Down / Up: next / previous session\n"
                        + "• c new session, r rename, 1-9 jump to session\n"
                        + "• u select URL, v paste, m context menu\n"
                        + "• k keyboard, +/- text size\n"
                        + "• Right opens the sessions drawer, Left closes it\n\n"
                        + "termux.properties keys\n"
                        + "extra-keys, bell-character (vibrate/beep/ignore), back-key (back/escape), "
                        + "show-extra-keys, fullscreen, use-black-ui, hide-soft-keyboard-on-startup, "
                        + "terminal-cursor-blink, terminal-margin-horizontal, terminal-margin-vertical, "
                        + "shortcut.create-session, shortcut.next-session, shortcut.previous-session, "
                        + "shortcut.rename-session.\n\n"
                        + "Files\n"
                        + "~/.termux/font.ttf, ~/.termux/colors.properties, "
                        + "~/.termux/termux.properties, cached wallpaper in app storage.\n\n"
                        + "Gestures\n"
                        + "Swipe from the left edge to open the sessions drawer. Long-press the "
                        + "terminal for Copy / Paste / More….")
                .setPositiveButton("Close", null)
                .show();
    }

    private void editPropertiesText() {
        final EditText input = field("show-extra-keys = true", main.readPropertiesText());
        input.setSingleLine(false);
        input.setGravity(Gravity.LEFT | Gravity.TOP);
        input.setMinLines(8);
        input.setTypeface(Typeface.MONOSPACE);
        FrameLayout container = new FrameLayout(main);
        container.setPadding(main.dp(20), main.dp(8), main.dp(20), main.dp(4));
        container.addView(input, new FrameLayout.LayoutParams(-1, main.dp(230)));
        new AlertDialog.Builder(main)
                .setTitle("termux.properties")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String error = main.savePropertiesText(input.getText().toString());
                        if (error != null) main.message(error);
                        else main.message("Properties saved");
                        rebuild();
                    }
                })
                .show();
    }
}
