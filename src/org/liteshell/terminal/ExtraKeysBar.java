package org.liteshell.terminal;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;

/** Termux-style extra keys bar with modifiers, haptics, key repeat and swipe-up symbols. */
final class ExtraKeysBar extends LinearLayout {
    interface Listener {
        void onExtraKey(ExtraKeysBar bar, String name);
        void onKeyboardTap();
        void onKeyboardLongPress();
    }

    private static final int COLOR_TEXT = 0xffdeebf6;
    private static final int COLOR_ACTIVE = 0xff59e2bb;
    private static final int COLOR_PRESSED = 0x7fffffff;
    private static final long REPEAT_DELAY_MS = 400;
    private static final long REPEAT_INTERVAL_MS = 80;

    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextView controlButton;
    private TextView altButton;
    private TextView fnButton;
    private PopupWindow popup;
    private View popupAnchor;
    private String popupKey;
    private Runnable repeatRunnable;
    private TextView repeatView;
    private String repeatKey;
    private int repeatCount;

    ExtraKeysBar(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setOrientation(VERTICAL);
    }

    void setLayout(String[][] layout) {
        cancelRepeat();
        dismissPopup();
        removeAllViews();
        controlButton = null;
        altButton = null;
        fnButton = null;
        if (layout == null) return;
        int rows = Math.min(4, layout.length);
        for (int r = 0; r < rows; r++) {
            String[] names = layout[r];
            if (names == null) continue;
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            int padding = dp(2);
            row.setPadding(padding, padding, padding, padding);
            for (String raw : names) {
                if (raw == null || raw.trim().isEmpty()) continue;
                String name = ExtraKeys.canonical(raw);
                row.addView(createKey(name), new LayoutParams(0, -1, 1f));
            }
            addView(row, new LayoutParams(-1, 0, 1f));
        }
    }

    int rowCount() {
        return getChildCount();
    }

    void clearModifiers() {
        setModifier(controlButton, false);
        setModifier(altButton, false);
        setModifier(fnButton, false);
    }

    boolean consumeControl() {
        boolean on = controlButton != null && controlButton.isSelected();
        setModifier(controlButton, false);
        return on;
    }

    boolean consumeAlt() {
        boolean on = altButton != null && altButton.isSelected();
        setModifier(altButton, false);
        return on;
    }

    boolean consumeFn() {
        boolean on = fnButton != null && fnButton.isSelected();
        setModifier(fnButton, false);
        return on;
    }

    private boolean isSpecial(String name) {
        return "CTRL".equals(name) || "ALT".equals(name) || "FN".equals(name);
    }

    private boolean isArrow(String name) {
        return "UP".equals(name) || "DOWN".equals(name) || "LEFT".equals(name) || "RIGHT".equals(name);
    }

    private boolean hasPopup(String name) {
        return "/".equals(name) || "-".equals(name);
    }

    private TextView createKey(final String name) {
        final TextView key = new TextView(getContext());
        String label = ExtraKeys.display(name);
        key.setText(label);
        key.setContentDescription(name);
        key.setGravity(Gravity.CENTER);
        key.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        key.setTextSize(label.length() == 1 ? 15 : label.length() <= 4 ? 10 : 8);
        key.setTextColor(COLOR_TEXT);
        key.setBackgroundResource(R.drawable.key);
        key.setSingleLine(true);
        key.setIncludeFontPadding(false);
        key.setPadding(dp(1), 0, dp(1), 0);
        key.setFocusable(true);

        if (isSpecial(name)) {
            if ("CTRL".equals(name)) controlButton = key;
            else if ("ALT".equals(name)) altButton = key;
            else fnButton = key;
            key.setClickable(true);
            key.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    setModifier(key, !key.isSelected());
                }
            });
        } else if ("KEYBOARD".equals(name)) {
            key.setClickable(true);
            key.setOnClickListener(new OnClickListener() {
                @Override public void onClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    listener.onKeyboardTap();
                }
            });
            key.setOnLongClickListener(new OnLongClickListener() {
                @Override public boolean onLongClick(View v) {
                    v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    listener.onKeyboardLongPress();
                    return true;
                }
            });
        } else {
            key.setClickable(true);
            key.setOnTouchListener(new OnTouchListener() {
                @Override public boolean onTouch(View v, MotionEvent event) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            v.setPressed(true);
                            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                            if (isArrow(name)) startRepeat(key, name);
                            return true;
                        case MotionEvent.ACTION_MOVE:
                            if (hasPopup(name)) {
                                if (popup == null && event.getY() < 0) {
                                    key.setPressed(false);
                                    showPopup(key, "-".equals(name) ? "|" : "\\");
                                } else if (popup != null && event.getY() > 0) {
                                    key.setPressed(true);
                                    dismissPopup();
                                }
                            }
                            return true;
                        case MotionEvent.ACTION_UP:
                        case MotionEvent.ACTION_CANCEL:
                            key.setPressed(false);
                            boolean repeated = repeatCount > 0;
                            cancelRepeat();
                            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                                if (popup != null && hasPopup(name)) {
                                    String alternate = "-".equals(name) ? "|" : "\\";
                                    dismissPopup();
                                    listener.onExtraKey(ExtraKeysBar.this, alternate);
                                } else if (!repeated) {
                                    listener.onExtraKey(ExtraKeysBar.this, name);
                                }
                            } else {
                                dismissPopup();
                            }
                            return true;
                        default:
                            return true;
                    }
                }
            });
        }
        return key;
    }

    private void setModifier(TextView button, boolean on) {
        if (button == null) return;
        button.setSelected(on);
        button.setTextColor(on ? COLOR_ACTIVE : COLOR_TEXT);
    }

    private void startRepeat(final TextView key, final String name) {
        cancelRepeat();
        repeatView = key;
        repeatKey = name;
        repeatCount = 0;
        repeatRunnable = new Runnable() {
            @Override public void run() {
                if (repeatView != key || repeatKey == null) return;
                repeatCount++;
                listener.onExtraKey(ExtraKeysBar.this, name);
                handler.postDelayed(this, REPEAT_INTERVAL_MS);
            }
        };
        handler.postDelayed(repeatRunnable, REPEAT_DELAY_MS);
    }

    private void cancelRepeat() {
        if (repeatRunnable != null) {
            handler.removeCallbacks(repeatRunnable);
            repeatRunnable = null;
        }
        repeatView = null;
        repeatKey = null;
        repeatCount = 0;
    }

    private void showPopup(View anchor, String text) {
        dismissPopup();
        int width = Math.max(dp(32), anchor.getWidth());
        int height = Math.max(dp(32), anchor.getHeight());
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextColor(Color.WHITE);
        view.setTextSize(16);
        view.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        view.setGravity(Gravity.CENTER);
        view.setBackgroundColor(COLOR_PRESSED);
        view.setPadding(0, 0, 0, 0);
        PopupWindow window = new PopupWindow(view, Math.max(width, LayoutParams.WRAP_CONTENT),
                Math.max(height, LayoutParams.WRAP_CONTENT), false);
        window.setBackgroundDrawable(new ColorDrawable(0x00000000));
        window.setOutsideTouchable(true);
        window.setFocusable(false);
        try {
            window.showAsDropDown(anchor, 0, -2 * height);
        } catch (RuntimeException ignored) {
            return;
        }
        popup = window;
        popupAnchor = anchor;
        popupKey = text;
    }

    private void dismissPopup() {
        if (popup != null) {
            try {
                popup.dismiss();
            } catch (RuntimeException ignored) {
            }
            popup = null;
        }
        popupAnchor = null;
        popupKey = null;
    }

    @Override protected void onDetachedFromWindow() {
        cancelRepeat();
        dismissPopup();
        super.onDetachedFromWindow();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
