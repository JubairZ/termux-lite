package org.liteshell.terminal;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.termux.terminal.TerminalSession;

import java.util.List;

/** Left-side session drawer with session list, rename/close and new-session actions. */
final class SessionDrawer extends FrameLayout {
    interface Listener {
        void onSessionSelected(TerminalSession session);
        void onSessionLongPressed(TerminalSession session);
        void onNewSession();
        void onNewSessionLongPressed();
        void onFailsafeSession();
        void onKeyboardClicked();
        void onKeyboardLongPressed();
        void onCloseClicked();
    }

    private final Listener listener;
    private final View scrim;
    private final LinearLayout panel;
    private final ListView listView;
    private final SessionAdapter adapter;
    private final int panelWidth;
    private boolean open;
    private int animationToken;

    SessionDrawer(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        setVisibility(GONE);
        setClickable(true);

        int screenWidth = context.getResources().getDisplayMetrics().widthPixels;
        panelWidth = Math.min(dp(320), Math.max(dp(240), (int) (screenWidth * 0.84f)));

        scrim = new View(context);
        scrim.setBackgroundColor(0x99000000);
        scrim.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) {
                close();
            }
        });
        addView(scrim, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Color.WHITE);
        if (android.os.Build.VERSION.SDK_INT >= 21) panel.setElevation(dp(8));
        LayoutParams panelParams = new LayoutParams(panelWidth, LayoutParams.MATCH_PARENT);
        panelParams.gravity = Gravity.LEFT;
        panel.setClickable(true);
        addView(panel, panelParams);

        TextView title = new TextView(context);
        title.setText("Sessions");
        title.setTextColor(Color.BLACK);
        title.setTextSize(20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setPadding(dp(16), dp(16), dp(16), dp(4));
        panel.addView(title, new LinearLayout.LayoutParams(-1, -2));

        TextView hint = new TextView(context);
        hint.setText("Tap to switch · long-press to rename or close");
        hint.setTextColor(0xff607080);
        hint.setTextSize(11);
        hint.setPadding(dp(16), 0, dp(16), dp(8));
        panel.addView(hint, new LinearLayout.LayoutParams(-1, -2));

        listView = new ListView(context);
        listView.setBackgroundColor(Color.WHITE);
        listView.setDivider(null);
        listView.setDividerHeight(0);
        listView.setChoiceMode(ListView.CHOICE_MODE_NONE);
        adapter = new SessionAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                              int position, long id) {
                TerminalSession session = adapter.getItem(position);
                if (session != null) {
                    close();
                    SessionDrawer.this.listener.onSessionSelected(session);
                }
            }
        });
        listView.setOnItemLongClickListener(new android.widget.AdapterView.OnItemLongClickListener() {
            @Override public boolean onItemLongClick(android.widget.AdapterView<?> parent, View view,
                                                     int position, long id) {
                TerminalSession session = adapter.getItem(position);
                if (session != null) SessionDrawer.this.listener.onSessionLongPressed(session);
                return true;
            }
        });
        panel.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1f));

        View divider = new View(context);
        divider.setBackgroundColor(0xffdde3e8);
        panel.addView(divider, new LinearLayout.LayoutParams(-1, dp(1)));

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(0xfff4f6f8);
        footer.setPadding(dp(8), dp(8), dp(8), dp(10));

        LinearLayout row1 = new LinearLayout(context);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        TextView newButton = footerButton("New session");
        newButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { SessionDrawer.this.listener.onNewSession(); }
        });
        newButton.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                SessionDrawer.this.listener.onNewSessionLongPressed();
                return true;
            }
        });
        row1.addView(newButton, weighted());
        TextView failsafeButton = footerButton("Failsafe");
        failsafeButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { SessionDrawer.this.listener.onFailsafeSession(); }
        });
        row1.addView(failsafeButton, weighted());
        footer.addView(row1, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout row2 = new LinearLayout(context);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        TextView keyboardButton = footerButton("Keyboard");
        keyboardButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { SessionDrawer.this.listener.onKeyboardClicked(); }
        });
        keyboardButton.setOnLongClickListener(new OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                SessionDrawer.this.listener.onKeyboardLongPressed();
                return true;
            }
        });
        row2.addView(keyboardButton, weighted());
        TextView closeButton = footerButton("Close");
        closeButton.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { SessionDrawer.this.listener.onCloseClicked(); }
        });
        row2.addView(closeButton, weighted());
        footer.addView(row2, new LinearLayout.LayoutParams(-1, -2));
        panel.addView(footer, new LinearLayout.LayoutParams(-1, -2));

        // Long-press hint on the new session button is documented in About & help.
        newButton.setContentDescription("New session (long press for named or failsafe)");
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        if (open) return;
        open = true;
        refresh();
        final int token = ++animationToken;
        scrim.setAlpha(0f);
        setVisibility(VISIBLE);
        panel.setTranslationX(-panelWidth);
        panel.animate().translationX(0f).setDuration(180).start();
        scrim.animate().alpha(1f).setDuration(180).start();
    }

    void close() {
        if (!open) return;
        open = false;
        final int token = ++animationToken;
        panel.animate().translationX(-panelWidth).setDuration(160).withEndAction(new Runnable() {
            @Override public void run() {
                if (token == animationToken && !open) setVisibility(GONE);
            }
        }).start();
        scrim.animate().alpha(0f).setDuration(160).start();
    }

    void refresh() {
        adapter.notifyDataSetChanged();
    }

    private LinearLayout.LayoutParams weighted() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        params.setMargins(dp(3), dp(3), dp(3), dp(3));
        return params;
    }

    private TextView footerButton(String text) {
        TextView button = new TextView(getContext());
        button.setText(text);
        button.setTextSize(13);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setTextColor(0xff0b6b5b);
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(8), dp(11), dp(8), dp(11));
        button.setBackgroundColor(0xffe6f0ee);
        button.setClickable(true);
        button.setFocusable(true);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private final class SessionAdapter extends BaseAdapter {
        private final StyleSpan bold = new StyleSpan(Typeface.BOLD);
        private final StyleSpan italic = new StyleSpan(Typeface.ITALIC);

        @Override public int getCount() {
            return TerminalSessions.list().size();
        }

        @Override public TerminalSession getItem(int position) {
            List<TerminalSession> sessions = TerminalSessions.list();
            return position >= 0 && position < sessions.size() ? sessions.get(position) : null;
        }

        @Override public long getItemId(int position) {
            return position;
        }

        @Override public View getView(int position, View convertView, ViewGroup parent) {
            TextView row = convertView instanceof TextView ? (TextView) convertView : new TextView(getContext());
            TerminalSession session = getItem(position);
            if (session == null) return row;
            boolean running = session.isRunning();
            String name = session.mSessionName;
            String title = session.getTitle();
            String numberPart = "[" + (position + 1) + "] ";
            String namePart = TextUtils.isEmpty(name) ? "" : name;
            String titlePart = TextUtils.isEmpty(title) ? ""
                    : ((namePart.isEmpty() ? "" : "\n") + title);
            String text = numberPart + namePart + titlePart;
            SpannableString styled = new SpannableString(text);
            styled.setSpan(bold, 0, numberPart.length() + namePart.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            if (titlePart.length() > 0) {
                styled.setSpan(italic, numberPart.length() + namePart.length(), text.length(),
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            row.setText(styled);
            row.setTextSize(14);
            row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setMinHeight(dp(56));
            row.setMaxLines(2);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setSingleLine(false);
            if (running) {
                row.setPaintFlags(row.getPaintFlags() & ~Paint.STRIKE_THRU_TEXT_FLAG);
            } else {
                row.setPaintFlags(row.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
            }
            boolean current = session == TerminalSessions.getCurrent();
            row.setBackgroundColor(current ? 0xffe3f5f0 : Color.WHITE);
            int color = running || session.getExitStatus() == 0 ? Color.BLACK : Color.RED;
            row.setTextColor(color);
            return row;
        }
    }
}
