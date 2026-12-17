package org.liteshell.terminal;

import android.content.Context;

import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.List;

/** Process-wide list of terminal sessions, kept alive across activity recreation. */
final class TerminalSessions {
    interface Listener {
        void onSessionTextChanged(TerminalSession session);
        void onSessionTitleChanged(TerminalSession session);
        void onSessionFinished(TerminalSession session);
        void onSessionClipboardText(TerminalSession session, String text);
        void onSessionBell(TerminalSession session);
        void onSessionColorsChanged(TerminalSession session);
    }

    static final int MAX_SESSIONS = 8;

    private static final ArrayList<TerminalSession> SESSIONS = new ArrayList<>();
    private static TerminalSession current;
    private static volatile Listener listener;
    private static volatile Context appContext;

    private static final TerminalSession.SessionChangedCallback CALLBACK =
            new TerminalSession.SessionChangedCallback() {
                @Override public void onTextChanged(TerminalSession changedSession) {
                    Listener target = listener;
                    if (target != null) target.onSessionTextChanged(changedSession);
                }

                @Override public void onTitleChanged(TerminalSession changedSession) {
                    Listener target = listener;
                    if (target != null) target.onSessionTitleChanged(changedSession);
                }

                @Override public void onSessionFinished(TerminalSession finishedSession) {
                    Listener target = listener;
                    if (target != null) {
                        target.onSessionFinished(finishedSession);
                        return;
                    }
                    int status = finishedSession.getExitStatus();
                    if (status == 0 || status == 130) remove(finishedSession);
                    updateNotification();
                }

                @Override public void onClipboardText(TerminalSession session, String text) {
                    Listener target = listener;
                    if (target != null) target.onSessionClipboardText(session, text);
                }

                @Override public void onBell(TerminalSession session) {
                    Listener target = listener;
                    if (target != null) target.onSessionBell(session);
                }

                @Override public void onColorsChanged(TerminalSession session) {
                    Listener target = listener;
                    if (target != null) target.onSessionColorsChanged(session);
                }
            };

    private TerminalSessions() {}

    static void ensureContext(Context context) {
        if (appContext == null && context != null) appContext = context.getApplicationContext();
    }

    static void attach(Context context, Listener newListener) {
        ensureContext(context);
        listener = newListener;
    }

    static void detach(Listener oldListener) {
        if (listener == oldListener) listener = null;
    }

    static List<TerminalSession> list() {
        return SESSIONS;
    }

    static void setCurrent(TerminalSession session) {
        current = session;
    }

    static TerminalSession getCurrent() {
        return current;
    }

    static TerminalSession create(String shellPath, String cwd, String[] args,
                                   String[] env, String name) {
        TerminalSession session = new TerminalSession(shellPath, cwd, args, env, CALLBACK);
        session.mSessionName = name;
        SESSIONS.add(session);
        return session;
    }

    static int remove(TerminalSession session) {
        int index = SESSIONS.indexOf(session);
        if (index < 0) return -1;
        SESSIONS.remove(index);
        if (current == session) {
            current = SESSIONS.isEmpty() ? null : SESSIONS.get(Math.min(index, SESSIONS.size() - 1));
        }
        return index;
    }

    static TerminalSession findByHandle(String handle) {
        if (handle == null || handle.isEmpty()) return null;
        for (TerminalSession session : SESSIONS) {
            if (handle.equals(session.mHandle)) return session;
        }
        return null;
    }

    static int indexOf(TerminalSession session) {
        return SESSIONS.indexOf(session);
    }

    static int runningCount() {
        int count = 0;
        for (TerminalSession session : SESSIONS) {
            if (session.isRunning()) count++;
        }
        return count;
    }

    static void finishAll() {
        for (TerminalSession session : new ArrayList<>(SESSIONS)) {
            session.finishIfRunning();
        }
        SESSIONS.clear();
        current = null;
    }

    static void updateNotification() {
        Context context = appContext;
        if (context == null) return;
        int running = runningCount();
        if (running > 0) TerminalNotificationService.update(context, running);
        else TerminalNotificationService.stop(context);
    }
}
