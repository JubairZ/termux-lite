package org.liteshell.terminal;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/** Keeps running terminal sessions alive with a low-priority foreground notification. */
public final class TerminalNotificationService extends Service {
    private static final String CHANNEL = "terminal-session";
    private static final int NOTIFICATION_ID = 1;
    private static final String EXTRA_COUNT = "session_count";
    private static volatile TerminalNotificationService instance;

    static void update(Context context, int sessionCount) {
        if (sessionCount <= 0) {
            stop(context);
            return;
        }
        TerminalNotificationService running = instance;
        if (running != null) {
            running.startForeground(NOTIFICATION_ID, running.buildNotification(sessionCount));
            return;
        }
        Intent intent = new Intent(context, TerminalNotificationService.class)
                .putExtra(EXTRA_COUNT, sessionCount);
        try {
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent);
            else context.startService(intent);
        } catch (RuntimeException ignored) {
            try {
                context.startService(intent);
            } catch (RuntimeException alsoIgnored) {
            }
        }
    }

    static void start(Context context) {
        update(context, 1);
    }

    static void stop(Context context) {
        NotificationManager manager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        if (manager != null) manager.cancel(NOTIFICATION_ID);
        try {
            context.stopService(new Intent(context, TerminalNotificationService.class));
        } catch (RuntimeException ignored) {
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager manager = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (manager.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel channel = new NotificationChannel(
                        CHANNEL, "Terminal sessions", NotificationManager.IMPORTANCE_LOW);
                channel.setDescription("Keeps terminal sessions running in the background");
                channel.setShowBadge(false);
                manager.createNotificationChannel(channel);
            }
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        int count = 1;
        if (intent != null) {
            count = Math.max(1, intent.getIntExtra(EXTRA_COUNT, 1));
        }
        startForeground(NOTIFICATION_ID, buildNotification(count));
        return START_NOT_STICKY;
    }

    private Notification buildNotification(int count) {
        Intent open = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pending = PendingIntent.getActivity(this, 0, open, flags);

        Intent newSession = new Intent(this, MainActivity.class)
                .setAction(getPackageName() + ".action.NEW_SESSION")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingNew = PendingIntent.getActivity(this, 2, newSession, flags);

        Intent exit = new Intent(this, MainActivity.class)
                .setAction(getPackageName() + ".action.EXIT")
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pendingExit = PendingIntent.getActivity(this, 1, exit, flags);

        String text = count == 1
                ? "1 terminal session running · tap to open"
                : count + " terminal sessions running · tap to open";
        Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        CharSequence label = getPackageManager().getApplicationLabel(getApplicationInfo());
        return builder.setSmallIcon(R.drawable.ic_stat_terminal)
                .setContentTitle(label)
                .setContentText(text)
                .setContentIntent(pending)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setShowWhen(false)
                .setPriority(Notification.PRIORITY_LOW)
                .setCategory(Notification.CATEGORY_SERVICE)
                .addAction(android.R.drawable.ic_menu_add, "New session", pendingNew)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Exit", pendingExit)
                .build();
    }

    @Override public void onTaskRemoved(Intent rootIntent) {
        if (TerminalSessions.runningCount() <= 0) stopSelf();
        super.onTaskRemoved(rootIntent);
    }

    @Override public void onDestroy() {
        if (instance == this) instance = null;
        stopForeground(true);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
