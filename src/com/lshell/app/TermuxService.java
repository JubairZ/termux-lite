package com.lshell.app;

import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.os.PowerManager;

/** Implements the base termux-wake-lock and termux-wake-unlock commands. */
public final class TermuxService extends Service {
    private PowerManager.WakeLock wakeLock;

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        if ((getPackageName() + ".service_wake_lock").equals(action)) {
            acquireWakeLock();
            return START_NOT_STICKY;
        }
        if ((getPackageName() + ".service_wake_unlock").equals(action)) {
            releaseWakeLock();
            stopSelf();
            return START_NOT_STICKY;
        }
        releaseWakeLock();
        stopSelf();
        return START_NOT_STICKY;
    }

    private void acquireWakeLock() {
        if (wakeLock == null) {
            PowerManager power = (PowerManager) getSystemService(Context.POWER_SERVICE);
            if (power == null) return;
            wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "termux:wake-lock");
            wakeLock.setReferenceCounted(false);
        }
        wakeLock.acquire();
    }

    private void releaseWakeLock() {
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
