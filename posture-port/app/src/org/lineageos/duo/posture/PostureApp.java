package org.lineageos.duo.posture;

import android.app.Activity;
import android.app.Application;
import android.app.KeyguardManager;
import android.view.accessibility.AccessibilityManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.IHwBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.RemoteException;
import android.os.SystemClock;
import android.os.SystemProperties;
import android.os.UserHandle;
import android.provider.Settings;
import android.util.Log;

import vendor.surface.displaytopology.V1_0.IDisplayTopology;
import vendor.surface.touchpen.V1_0.ITouchPen;

public final class PostureApp extends Application implements SensorEventListener {
    private static final String TAG = "DuoPosture";
    private static final String PRIVATE_POSTURE = "microsoft.sensor.posture";
    private static final String HALL = "microsoft.sensor.hall_effect";
    private static final String ACTION = "org.lineageos.duo.action.APPLY_POSTURE";
    private static final String ACTIVE_PANEL = "duo_active_panel";
    private static final String PEN_HAND = "eos_pen_dexterity";
    private static final String MANUAL_SIDE = "duo_active_screen_mode";
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable reconcile = this::requestGeometry;
    private final FoldConfirmation faces = new FoldConfirmation();
    private FoldPrompt prompt;
    private GlanceController glance;
    private Posture wantedPrompt;
    private Posture appliedPrompt;
    private long requestNumber;
    private static final String FOLD_PREFERENCE = "fold_to_right";
    private final Runnable confirmFace = this::updateSide;
    private long halGeneration;
    private final IHwBinder.DeathRecipient death =
            cookie -> handler.post(() -> {
                if ((cookie >>> 1) == halGeneration) recover(new RemoteException("HAL died: " + cookie));
            });
    private IDisplayTopology display;
    private ITouchPen touch;
    private Posture observed;
    private Posture desired;
    private Posture applied;
    private int previousComposition = -1;
    private boolean geometryPending;
    private boolean singleViewport;
    private Integer lastHall;
    private int hingeAngle = -1;
    private int lastClassifier = -1;
    private PowerManager power;
    private PeekWindow peek;

    @Override
    public void onCreate() {
        super.onCreate();
        if (UserHandle.myUserId() != UserHandle.USER_SYSTEM
                || !"surfaceduo2".equals(SystemProperties.get("ro.hardware"))
                || !SystemProperties.getBoolean("persist.debug.phh.duo.panels", true)) return;

        publishActivePanel(-1);
        power = getSystemService(PowerManager.class);
        glance = new GlanceController(this, handler);
        if (Settings.Global.getString(getContentResolver(), MANUAL_SIDE) == null) {
            int previousSide = createDeviceProtectedStorageContext()
                    .getSharedPreferences("posture", MODE_PRIVATE).getInt("side", Posture.AUTOMATIC);
            Settings.Global.putInt(getContentResolver(), MANUAL_SIDE, previousSide);
        }
        getContentResolver().registerContentObserver(Settings.Global.getUriFor(MANUAL_SIDE), false,
                new ContentObserver(handler) {
                    @Override public void onChange(boolean selfChange) { updateSide(); }
                });
        getContentResolver().registerContentObserver(Settings.Secure.getUriFor(PEN_HAND), false,
                new ContentObserver(handler) {
                    @Override public void onChange(boolean selfChange) { updateWritingHand(); }
                }, UserHandle.USER_ALL);
        getContentResolver().registerContentObserver(Settings.Secure.getUriFor(FOLD_PREFERENCE), false,
                new ContentObserver(handler) {
                    @Override public void onChange(boolean selfChange) { updateSide(); }
                });
        SensorManager sensors = getSystemService(SensorManager.class);
        Sensor posture = null;
        Sensor hall = null;
        for (Sensor sensor : sensors.getSensorList(Sensor.TYPE_ALL)) {
            if (PRIVATE_POSTURE.equals(sensor.getStringType())) posture = sensor;
            if (HALL.equals(sensor.getStringType()) && (hall == null || sensor.isWakeUpSensor())) {
                hall = sensor;
            }
        }
        boolean hasPosture = posture != null && sensors.registerListener(this, posture,
                SensorManager.SENSOR_DELAY_NORMAL, handler);
        boolean hasHall = hall != null && sensors.registerListener(this, hall,
                SensorManager.SENSOR_DELAY_NORMAL, handler);
        Sensor hinge = sensors.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE);
        if (hinge != null) sensors.registerListener(this, hinge, SensorManager.SENSOR_DELAY_NORMAL, handler);
        IntentFilter filter = new IntentFilter(Intent.ACTION_SCREEN_ON);
        filter.addAction(Intent.ACTION_SCREEN_OFF);
        filter.addAction(Intent.ACTION_USER_PRESENT);
        filter.addAction(Intent.ACTION_USER_SWITCHED);
        registerReceiver(new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_USER_SWITCHED.equals(intent.getAction())) {
                    faces.reset();
                    updateWritingHand();
                }
                if (Intent.ACTION_SCREEN_ON.equals(intent.getAction())) faces.onWake();
                syncInteractivity();
                updateSide();
            }
        }, filter, Context.RECEIVER_NOT_EXPORTED);
        Log.i(TAG, "Registered posture=" + hasPosture + " hall=" + hasHall + " hinge=" + (hinge != null));
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event.values.length == 0) return;
        String type = event.sensor.getStringType();
        if (PRIVATE_POSTURE.equals(type)) {
            float raw = event.values[0];
            if (Float.isFinite(raw) && raw == (int) raw) onClassifier((int) raw);
        } else if (HALL.equals(type)) {
            int value = (int) event.values[0];
            if (value != 0 && value != 1) return;
            if (lastHall == null || value != lastHall) Log.i(TAG, "hall=" + value);
            if (lastHall != null && value != lastHall && observed != null) {
                if (value == 0) power.goToSleep(SystemClock.uptimeMillis(),
                        PowerManager.GO_TO_SLEEP_REASON_LID_SWITCH, 0);
                else power.wakeUp(SystemClock.uptimeMillis(), PowerManager.WAKE_REASON_LID,
                        "DuoPosture:lid");
            }
            lastHall = value;
            updateSide();
        } else if (event.sensor.getType() == Sensor.TYPE_HINGE_ANGLE) {
            int angle = Math.round(event.values[0]);
            if (Float.isFinite(event.values[0]) && angle >= 0 && angle <= 360 && angle != hingeAngle) {
                hingeAngle = angle;
                if (observed != null && observed.isPeek()) updateSide();
                if (touch != null) {
                    try { touch.hingeAngle(angle); }
                    catch (RemoteException e) { recover(e); }
                }
            }
        }
        glance.posture(observed == Posture.CLOSED, lastHall, hingeAngle);
    }

    void onClassifier(int classifier) {
        Posture next = Posture.from(classifier);
        if (next == null) return;
        if (lastClassifier != classifier) {
            Log.i(TAG, "classifier=" + classifier + " posture=" + next);
            lastClassifier = classifier;
        }
        observed = next;
        updateSide();
    }

    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) {}

    int side() {
        return Settings.Global.getInt(getContentResolver(), MANUAL_SIDE, Posture.AUTOMATIC);
    }

    void cycleSide() {
        Settings.Global.putInt(getContentResolver(), MANUAL_SIDE, Posture.nextSide(side()));
    }

    private void updateSide() {
        if (observed == null) return;
        handler.removeCallbacks(confirmFace);
        boolean canSwitch = power.isInteractive() && !Integer.valueOf(0).equals(lastHall)
                && !getSystemService(KeyguardManager.class).isKeyguardLocked();
        boolean facingMe = Settings.Secure.getInt(getContentResolver(), FOLD_PREFERENCE, 0) == 1;
        boolean accessible = getSystemService(AccessibilityManager.class).isTouchExplorationEnabled();
        Posture selected = faces.update(observed, side(), hingeAngle, canSwitch, facingMe,
                accessible, SystemClock.uptimeMillis());
        Posture offer = faces.prompt();
        Posture next = offer != null ? Posture.BOTH : selected;
        if (faces.deadline() >= 0) handler.postAtTime(confirmFace, faces.deadline());
        if (next != desired || offer != wantedPrompt) {
            ++requestNumber;
            geometryPending = false;
            if (prompt != null) prompt.hide();
            wantedPrompt = offer;
            desired = next;
            applied = null;
            schedule(0);
        }
    }

    private void updateWritingHand() {
        if (touch == null) return;
        int hand = Settings.Secure.getIntForUser(getContentResolver(), PEN_HAND, 1,
                UserHandle.USER_CURRENT) == 0 ? 0 : 1;
        try {
            touch.setDexterity(hand);
        } catch (RemoteException e) {
            Log.w(TAG, "Could not send the writing hand to the touch controller", e);
        }
    }

    private void publishActivePanel(int panel) {
        Settings.Global.putInt(getContentResolver(), ACTIVE_PANEL, panel);
    }

    private void schedule(long delayMs) {
        handler.removeCallbacks(reconcile);
        handler.postDelayed(reconcile, delayMs);
    }

    private void requestGeometry() {
        if (desired == null || (desired == applied && appliedPrompt == wantedPrompt) || geometryPending) return;
        Posture requested = desired;
        Posture offer = wantedPrompt;
        long request = requestNumber;
        try {
            if (display == null) {
                display = IDisplayTopology.getService(false);
                if (display != null && !display.linkToDeath(death, halGeneration << 1)) {
                    throw new RemoteException("Display topology death notification unavailable");
                }
            }
            if (touch == null) {
                touch = ITouchPen.getService(false);
                if (touch != null && !touch.linkToDeath(death, (halGeneration << 1) | 1L)) {
                    throw new RemoteException("Touch HAL death notification unavailable");
                }
                updateWritingHand();
            }
        } catch (RemoteException | java.util.NoSuchElementException e) {
            recover(e);
            return;
        }
        if (display == null || touch == null) {
            Log.w(TAG, "Waiting for displaytopology and touchpen HALs");
            schedule(3000);
            return;
        }
        final long generation = halGeneration;
        geometryPending = true;
        Intent intent = new Intent(ACTION).setPackage("android")
                .putExtra("composition", requested.composition)
                .putExtra("confirmActivePanel", offer == null ? -1 : 1 - offer.composition);
        sendOrderedBroadcast(intent, null, new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent ack) {
                if (generation != halGeneration || request != requestNumber) return;
                geometryPending = false;
                if (getResultCode() != Activity.RESULT_OK) {
                    Log.w(TAG, "WindowManager did not acknowledge geometry. Hardware unchanged.");
                    schedule(3000);
                    return;
                }
                singleViewport = requested.composition != 2;
                if (offer != null) {
                    if (!"duo-fold-prompt-v1".equals(getResultData())) {
                        faces.dismiss();
                        updateSide();
                        return;
                    }
                    geometryPending = true;
                    long earliest = SystemClock.uptimeMillis() + FoldConfirmation.REVEAL_MS;
                    try {
                        if (prompt == null) prompt = new FoldPrompt(PostureApp.this, handler);
                        prompt.show(offer, () -> {
                            if (request == requestNumber && power.isInteractive()
                                    && !getSystemService(KeyguardManager.class).isKeyguardLocked()
                                    && faces.confirm(offer, SystemClock.uptimeMillis())) updateSide();
                        }, () -> handler.postAtTime(() -> {
                            if (generation != halGeneration || request != requestNumber) return;
                            updateSide();
                            if (request != requestNumber) return;
                            geometryPending = false;
                            applyHardware(requested, offer);
                        }, earliest));
                    } catch (RuntimeException e) {
                        Log.w(TAG, "Could not show folded screen confirmation", e);
                        geometryPending = false;
                        faces.dismiss();
                        updateSide();
                    }
                    return;
                }
                applyHardware(requested, null);
            }
        }, handler, Activity.RESULT_CANCELED, null, null);
    }

    private void applyHardware(Posture requested, Posture offer) {
        try {
            int before = display.getComposition();
            previousComposition = before;
            int result = display.setComposition(requested.composition);
            int actual = display.getComposition();
            if (result < 0 || actual != requested.composition) {
                throw new IllegalStateException("setComposition returned " + result
                        + ", readback=" + actual + ", wanted=" + requested.composition);
            }
            touch.setDisplayState(requested.composition);
            boolean interactive = power.isInteractive() && !glance.showingClosedCover();
            // Duo 2's digitizer needs a new interactive edge when leaving the left screen.
            if (before == 0 && requested.composition != 0 && interactive) {
                touch.setInteractive(true);
                touch.setInteractive(false);
            }
            touch.setInteractive(interactive);
            if (hingeAngle >= 0) touch.hingeAngle(hingeAngle);
            previousComposition = requested.composition;
            applied = requested;
            appliedPrompt = offer;
            publishActivePanel(offer != null ? 1 - offer.composition : singleViewport ? actual : -1);
            setPeek(requested);
            if (requested == Posture.CLOSED && Integer.valueOf(0).equals(lastHall)
                    && power.isInteractive() && !glance.ownsClosedWake()) {
                power.goToSleep(SystemClock.uptimeMillis(), PowerManager.GO_TO_SLEEP_REASON_LID_SWITCH, 0);
            }
            Log.i(TAG, "Applied " + requested + " composition=" + requested.composition
                    + " readback=" + actual + " hinge=" + hingeAngle);
        } catch (RemoteException | RuntimeException e) {
            recover(e);
            return;
        }
        updateSide();
        if (applied != desired) schedule(0);
    }

    private void recover(Exception e) {
        Log.w(TAG, "Posture HAL unavailable", e);
        ++halGeneration;
        handler.removeCallbacks(confirmFace);
        Posture previousOffer = wantedPrompt != null ? wantedPrompt : appliedPrompt;
        int fallback = 2;
        if (wantedPrompt != null) {
            fallback = 1 - wantedPrompt.composition;
        } else if (appliedPrompt != null && (desired == Posture.LEFT || desired == Posture.RIGHT)) {
            fallback = desired.composition;
        }
        faces.dismiss();
        if (prompt != null) prompt.hide();
        if (wantedPrompt != null) desired = wantedPrompt == Posture.LEFT ? Posture.RIGHT : Posture.LEFT;
        wantedPrompt = null;
        appliedPrompt = null;
        ++requestNumber;
        if (previousOffer != null || geometryPending || singleViewport || previousComposition == 0 || previousComposition == 1) {
            sendBroadcast(new Intent(ACTION).setPackage("android").putExtra("composition", fallback));
            if (display != null) {
                try { display.setComposition(fallback); } catch (RemoteException ignored) {}
            }
            if (touch != null) {
                try {
                    touch.setDisplayState(fallback);
                    touch.setInteractive(power.isInteractive() && !glance.showingClosedCover());
                } catch (RemoteException ignored) {}
            }
        }
        geometryPending = false;
        publishActivePanel(-1);
        setPeek(Posture.BOTH);
        if (display != null) {
            try { display.unlinkToDeath(death); } catch (RemoteException ignored) {}
        }
        if (touch != null) {
            try { touch.unlinkToDeath(death); } catch (RemoteException ignored) {}
        }
        display = null;
        touch = null;
        singleViewport = false;
        previousComposition = -1;
        applied = null;
        schedule(3000);
    }

    private void setPeek(Posture posture) {
        try {
            if (peek == null && posture.isPeek()) peek = new PeekWindow(this);
            if (peek != null) peek.set(posture);
        } catch (RuntimeException e) {
            Log.w(TAG, "Peek overlay unavailable", e);
        }
    }

    private void syncInteractivity() {
        if (touch == null) return;
        try { touch.setInteractive(power.isInteractive() && !glance.showingClosedCover()); }
        catch (RemoteException e) { recover(e); }
    }
}
