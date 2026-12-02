package org.lineageos.duo.posture;

import android.app.ActivityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.display.DisplayManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

final class GlanceController {
    private static final String EVENT = "org.lineageos.duo.action.GLANCE_CATEGORY";
    private static final String PERMISSION = "org.lineageos.duo.permission.APPLY_POSTURE";
    private static final String MASTER = "spine_notification";
    private static final String CALLS = "spine_call_notification";
    private static final String MESSAGES = "spine_message_notification";
    private static final String BATTERY = "spine_battery_notification";
    private static final String VOLUME = "spine_volume_notification";
    private final Context context;
    private final PowerManager power;
    private final Handler handler;
    private GlanceWindow window;
    private final Runnable timeout = this::endPulse;
    private final GlanceState.RingLease ring = new GlanceState.RingLease();
    private GlanceState.Kind current;
    private boolean closed;
    private boolean cast;
    private boolean attached;
    private boolean ownedWake;
    private Integer plugged;
    private int volume = -1;

    GlanceController(Context context, Handler handler) {
        this.context = context;
        this.handler = handler;
        power = context.getSystemService(PowerManager.class);
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        ContentObserver settings = new ContentObserver(handler) {
            @Override public void onChange(boolean selfChange) {
                if (current != null && (!enabled(MASTER) || !enabled(key(current)))) endPulse();
                updateCover();
            }
        };
        for (String key : new String[]{MASTER, CALLS, MESSAGES, BATTERY, VOLUME}) {
            context.getContentResolver().registerContentObserver(Settings.System.getUriFor(key),
                    false, settings, UserHandle.USER_ALL);
        }
        IntentFilter local = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
        local.addAction(Intent.ACTION_BATTERY_LOW);
        local.addAction(Intent.ACTION_SCREEN_OFF);
        local.addAction(Intent.ACTION_USER_SWITCHED);
        local.addAction(Intent.ACTION_USER_PRESENT);
        local.addAction(AudioManager.VOLUME_CHANGED_ACTION);
        context.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent event) { localEvent(event); }
        }, local, null, handler, Context.RECEIVER_NOT_EXPORTED);
        context.registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context ignored, Intent event) {
                if (event.getIntExtra("user", UserHandle.USER_NULL) != ActivityManager.getCurrentUser()) return;
                String category = event.getStringExtra("category");
                long lease = event.getLongExtra("lease", 0);
                if (category == null) return;
                switch (category) {
                    case "clock": if (power.isInteractive()) pulse(GlanceState.Kind.CLOCK, 0); break;
                    case "message": pulse(GlanceState.Kind.MESSAGE, 0); break;
                    case "missed": pulse(GlanceState.Kind.MISSED_CALL, 0); break;
                    case "ring":
                        if (lease > 0 && pulse(GlanceState.Kind.RING, 0)) ring.start(lease, SystemClock.uptimeMillis());
                        break;
                    case "ring-renew":
                        if (current == GlanceState.Kind.RING && power.isInteractive() && closed && attached
                                && enabled(MASTER) && enabled(CALLS) && ring.renew(lease, SystemClock.uptimeMillis())) {
                            handler.removeCallbacks(timeout);
                            handler.postDelayed(timeout, GlanceState.Kind.RING.millis);
                        }
                        break;
                    case "ring-ended": if (ring.matches(lease)) endPulse(); break;
                    case "cast-on": cast = true; if (current != null) endPulse(); updateCover(); break;
                    case "cast-off": cast = false; updateCover(); break;
                }
            }
        }, new IntentFilter(EVENT), PERMISSION, handler, Context.RECEIVER_EXPORTED);
    }

    private boolean enabled(String key) {
        return Settings.System.getIntForUser(context.getContentResolver(), key, 1, UserHandle.USER_CURRENT) != 0;
    }

    private static String key(GlanceState.Kind kind) {
        switch (kind) {
            case MISSED_CALL:
            case RING: return CALLS;
            case MESSAGE: return MESSAGES;
            case BATTERY: return BATTERY;
            case VOLUME: return VOLUME;
            default: return MASTER;
        }
    }

    void posture(boolean classifierClosed, Integer hall, int angle) {
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM) return;
        boolean next = GlanceState.closed(classifierClosed, hall, angle);
        if (closed == next) return;
        closed = next;
        if (!closed) clearPulse();
        updateCover();
    }

    boolean showingClosedCover() { return attached; }
    boolean ownsClosedWake() { return closed && attached && current != null && ownedWake; }

    private void updateCover() {
        boolean wanted = closed && !cast && enabled(MASTER);
        if (wanted == attached) return;
        try {
            if (wanted && window == null) {
                android.view.Display display = context.getSystemService(DisplayManager.class)
                        .getDisplay(android.view.Display.DEFAULT_DISPLAY);
                if (display == null) return;
                Context visual = context.createDisplayContext(display).createWindowContext(
                        android.view.WindowManager.LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY, null);
                window = new GlanceWindow(visual);
            }
            if (wanted) window.attach(); else window.detach();
            attached = wanted;
        } catch (RuntimeException e) {
            attached = false;
            Log.w("DuoGlance", "Cannot attach closed-screen cover", e);
        }
    }

    private void localEvent(Intent event) {
        switch (event.getAction()) {
            case Intent.ACTION_SCREEN_OFF: clearPulse(); break;
            case Intent.ACTION_USER_PRESENT: clearPulse(); break;
            case Intent.ACTION_USER_SWITCHED: endPulse(); updateCover(); break;
            case Intent.ACTION_BATTERY_CHANGED: {
                int next = event.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
                if (plugged != null && (plugged == 0) != (next == 0)) showBattery(event);
                plugged = next;
                break;
            }
            case Intent.ACTION_BATTERY_LOW: showBattery(event); break;
            case AudioManager.VOLUME_CHANGED_ACTION: {
                if (event.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) break;
                int next = event.getIntExtra(AudioManager.EXTRA_VOLUME_STREAM_VALUE, -1);
                int prior = event.getIntExtra(AudioManager.EXTRA_PREV_VOLUME_STREAM_VALUE, volume);
                AudioManager audio = context.getSystemService(AudioManager.class);
                if (next >= 0 && prior >= 0 && prior != next && audio.isMusicActive()) {
                    int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                    if (max > 0) pulse(GlanceState.Kind.VOLUME, (float) next / max);
                }
                volume = next;
                break;
            }
        }
    }

    private void showBattery(Intent e) {
        int level = e.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = e.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level >= 0 && scale > 0) pulse(GlanceState.Kind.BATTERY, (float) level / scale);
    }

    private boolean pulse(GlanceState.Kind next, float level) {
        if (!closed || !attached || cast || !window.hasBothGlasses() || !enabled(MASTER) || !enabled(key(next))
                || !GlanceState.canReplace(current, next)) return false;
        current = next;
        window.show(next, level);
        if (!power.isInteractive()) {
            power.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_APPLICATION, "Duo:Glance");
            ownedWake = true;
        } else if (next == GlanceState.Kind.CLOCK) {
            ownedWake = true;
        }
        handler.removeCallbacks(timeout);
        if (next.millis > 0) handler.postDelayed(timeout, next.millis);
        return true;
    }

    private void endPulse() {
        boolean sleep = closed && ownedWake && power.isInteractive();
        clearPulse();
        if (sleep) power.goToSleep(SystemClock.uptimeMillis(), PowerManager.GO_TO_SLEEP_REASON_TIMEOUT, 0);
    }

    private void clearPulse() {
        handler.removeCallbacks(timeout);
        ring.clear();
        ownedWake = false;
        current = null;
        if (window != null) window.show(null, 0);
    }
}
