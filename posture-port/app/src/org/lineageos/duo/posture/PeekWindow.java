package org.lineageos.duo.posture;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.os.BatteryManager;
import android.hardware.display.DisplayManager;
import android.view.Display;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.text.NumberFormat;

final class PeekWindow {
    private final Context context;
    private final WindowManager windows;
    private FrameLayout overlay;

    PeekWindow(Context app) {
        Display display = app.getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        context = app.createWindowContext(display, WindowManager.LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY, null);
        windows = context.getSystemService(WindowManager.class);
    }

    void set(Posture posture) {
        if (!posture.isPeek()) {
            if (overlay != null) windows.removeView(overlay);
            overlay = null;
            return;
        }
        if (overlay != null) return;
        FrameLayout surface = new EdgeLayout(context);
        surface.setBackgroundColor(Color.BLACK);
        for (int edge = 0; edge < 4; edge++) addClock(surface);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(-1, -1,
                WindowManager.LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_SECURE
                        | WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED, PixelFormat.OPAQUE);
        lp.setTitle("Duo Peek");
        lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        lp.setFitInsetsTypes(0);
        windows.addView(surface, lp);
        overlay = surface;
    }

    private static final class EdgeLayout extends FrameLayout {
        EdgeLayout(Context context) {
            super(context);
            setClipChildren(false);
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            super.onLayout(changed, left, top, right, bottom);
            int rotation = getDisplay().getRotation();
            for (int edge = 0; edge < getChildCount(); edge++) {
                View child = getChildAt(edge);
                int w = child.getMeasuredWidth();
                int h = child.getMeasuredHeight();
                int[] center = Posture.peekCenter(edge, rotation, getWidth(), getHeight(), h);
                int x = center[0] - w / 2;
                int y = center[1] - h / 2;
                child.layout(x, y, x + w, y + h);
                child.setRotation((edge < 2 ? -90 : 90) - rotation * 90);
            }
        }
    }

    private void addClock(FrameLayout surface) {
        LinearLayout strip = new LinearLayout(context);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setGravity(Gravity.CENTER);
        TextClock clock = new TextClock(context);
        clock.setFormat12Hour("h:mm");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(Color.WHITE);
        clock.setTextSize(18);
        clock.setGravity(Gravity.CENTER);
        strip.addView(clock);
        int percent = context.getSystemService(BatteryManager.class)
                .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (percent >= 0 && percent <= 100) {
            TextView battery = new TextView(context);
            battery.setTextColor(Color.WHITE);
            battery.setTextSize(12);
            battery.setPaddingRelative(Math.round(4 * context.getResources().getDisplayMetrics().density), 0, 0, 0);
            battery.setText(NumberFormat.getPercentInstance().format(percent / 100.0));
            strip.addView(battery);
        }
        surface.addView(strip, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT));
    }
}
