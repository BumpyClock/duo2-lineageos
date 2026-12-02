package org.lineageos.duo.posture;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityManager;
import android.widget.TextView;

import com.android.internal.policy.DuoPanelGeometry;

final class FoldPrompt implements DisplayManager.DisplayListener {
    private final Context context;
    private final Display display;
    private final WindowManager wm;
    private final DisplayManager dm;
    private final Handler handler;
    private TextView view;
    private Posture side;
    private Runnable ready;
    private Runnable choose;
    private boolean reported;
    private final Rect frame = new Rect();
    // SYSTEM_OVERLAY types are forced non-touchable by DisplayPolicy. SYSTEM_DIALOG accepts input.
    private static final int TYPE = WindowManager.LayoutParams.TYPE_SYSTEM_DIALOG;

    FoldPrompt(Context app, Handler handler) {
        this.handler = handler;
        dm = app.getSystemService(DisplayManager.class);
        display = dm.getDisplay(Display.DEFAULT_DISPLAY);
        context = app.createWindowContext(display, TYPE, null);
        wm = context.getSystemService(WindowManager.class);
    }

    void show(Posture pane, Runnable select, Runnable drawn) {
        hide();
        side = pane;
        choose = select;
        ready = drawn;
        dm.registerDisplayListener(this, handler);
        layout();
    }

    void hide() {
        handler.removeCallbacks(retry);
        dm.unregisterDisplayListener(this);
        if (view != null) wm.removeViewImmediate(view);
        view = null;
        side = null;
        choose = null;
        ready = null;
        frame.setEmpty();
        reported = false;
    }

    private final Runnable retry = this::layout;

    private void layout() {
        if (side == null) return;
        Rect displayBounds = wm.getMaximumWindowMetrics().getBounds();
        int w = displayBounds.width(), h = displayBounds.height();
        if (DuoPanelGeometry.mode(DuoPanelGeometry.DUO2, w, h) != DuoPanelGeometry.MODE_SPANNED) {
            handler.removeCallbacks(retry);
            handler.postDelayed(retry, 50);
            return;
        }
        int[] r = DuoPanelGeometry.layout(DuoPanelGeometry.DUO2, w, h, display.getRotation())[side.composition];
        Rect position = new Rect(r[0], r[1], r[2], r[3]);
        if (position.equals(frame) && view != null) return;
        frame.set(position);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(frame.width(), frame.height(), TYPE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED, PixelFormat.OPAQUE);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = position.left;
        lp.y = position.top;
        lp.setFitInsetsTypes(0);
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setTitle("Duo folded screen confirmation");
        if (view != null) {
            wm.updateViewLayout(view, lp);
            return;
        }
        TextView text = new TextView(context);
        text.setText(R.string.fold_confirmation);
        text.setTextSize(22);
        text.setGravity(Gravity.CENTER);
        text.setTextColor(Color.WHITE);
        text.setBackgroundColor(Color.BLACK);
        text.setOnClickListener(v -> {
            if (choose != null && context.getSystemService(AccessibilityManager.class).isTouchExplorationEnabled()
                    && correctFrame(text)) choose.run();
        });
        GestureDetector detector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            private final int slop = ViewConfiguration.get(context).getScaledTouchSlop();
            private float downX, downY;
            private boolean stationary;
            @Override public boolean onDown(MotionEvent event) { return true; }
            @Override public boolean onDoubleTapEvent(MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    downX = event.getX();
                    downY = event.getY();
                    stationary = true;
                }
                float dx = event.getX() - downX, dy = event.getY() - downY;
                stationary &= dx * dx + dy * dy <= slop * slop;
                if (action == MotionEvent.ACTION_UP && stationary && choose != null && correctFrame(text)
                        && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                    choose.run();
                }
                return true;
            }
        });
        text.setOnTouchListener((v, event) -> {
            DisplayMetrics m = context.getResources().getDisplayMetrics();
            if (event.getPointerCount() == 1 && correctFrame(text)
                    && FoldConfirmation.inside(event.getX(), event.getY(), text.getWidth(), text.getHeight(), m.xdpi, m.ydpi)) {
                detector.onTouchEvent(event);
            } else {
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                detector.onTouchEvent(cancel);
                cancel.recycle();
            }
            return true;
        });
        view = text;
        wm.addView(text, lp);
        text.getViewTreeObserver().addOnPreDrawListener(() -> {
            if (!reported && view == text && correctFrame(text)) {
                reported = true;
                text.getViewTreeObserver().registerFrameCommitCallback(() -> {
                    if (view == text && ready != null && correctFrame(text)) ready.run();
                });
            }
            return true;
        });
    }

    private boolean correctFrame(TextView text) {
        int[] xy = new int[2];
        text.getLocationOnScreen(xy);
        return xy[0] == frame.left && xy[1] == frame.top &&
                text.getWidth() == frame.width() && text.getHeight() == frame.height();
    }

    public void onDisplayChanged(int id) { if (id == display.getDisplayId()) layout(); }
    public void onDisplayAdded(int id) {}
    public void onDisplayRemoved(int id) { if (id == display.getDisplayId()) hide(); }
}
