package org.liteshell.terminal;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.Vibrator;
import android.util.Log;

/** Plays the terminal bell according to bell-character (vibrate, beep or ignore). */
final class BellPlayer {
    private static final long VIBRATE_MS = 50;
    private static final long MIN_PAUSE_MS = 3 * VIBRATE_MS;

    private final Vibrator vibrator;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private SoundPool soundPool;
    private int soundId = -1;
    private long lastVibrate = 0;
    private final Runnable vibrateRunnable = new Runnable() {
        @Override public void run() {
            if (vibrator != null) {
                try {
                    vibrator.vibrate(VIBRATE_MS);
                } catch (RuntimeException ignored) {
                }
            }
        }
    };

    BellPlayer(Context context) {
        Context app = context.getApplicationContext();
        Vibrator found = null;
        try {
            found = (Vibrator) app.getSystemService(Context.VIBRATOR_SERVICE);
        } catch (RuntimeException ignored) {
        }
        vibrator = found;
        try {
            soundPool = new SoundPool.Builder()
                    .setMaxStreams(1)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .build())
                    .build();
            soundId = soundPool.load(app, R.raw.bell, 1);
        } catch (RuntimeException | LinkageError failure) {
            Log.w("termux", "Bell sound unavailable", failure);
            soundPool = null;
            soundId = -1;
        }
    }

    void bell(int behaviour) {
        switch (behaviour) {
            case TermuxProperties.BELL_BEEP:
                try {
                    if (soundPool != null && soundId > 0) soundPool.play(soundId, 1f, 1f, 1, 0, 1f);
                } catch (RuntimeException ignored) {
                }
                break;
            case TermuxProperties.BELL_IGNORE:
                break;
            default:
                vibrateThrottled();
                break;
        }
    }

    private synchronized void vibrateThrottled() {
        long now = SystemClock.uptimeMillis();
        long sinceLast = now - lastVibrate;
        if (sinceLast < 0) {
            // A delayed bell is already pending.
        } else if (sinceLast < MIN_PAUSE_MS) {
            handler.postDelayed(vibrateRunnable, MIN_PAUSE_MS - sinceLast);
            lastVibrate = lastVibrate + MIN_PAUSE_MS;
        } else {
            vibrateRunnable.run();
            lastVibrate = now;
        }
    }

    void release() {
        handler.removeCallbacks(vibrateRunnable);
        if (soundPool != null) {
            try {
                soundPool.release();
            } catch (RuntimeException ignored) {
            }
            soundPool = null;
        }
    }
}
