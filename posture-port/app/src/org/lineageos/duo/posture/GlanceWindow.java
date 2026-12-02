package org.lineageos.duo.posture;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.WindowManager.LayoutParams;
import java.util.Date;

final class GlanceWindow extends View {
    private final WindowManager wm;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private GlanceState.Kind kind;
    private float level;

    GlanceWindow(Context context) {
        super(context);
        wm = context.getSystemService(WindowManager.class);
        setBackgroundColor(Color.BLACK);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    }

    void attach() {
        if (getParent() != null) return;
        LayoutParams p = new LayoutParams(-1, -1, LayoutParams.TYPE_SECURE_SYSTEM_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE | LayoutParams.FLAG_NOT_TOUCHABLE
                        | LayoutParams.FLAG_LAYOUT_IN_SCREEN | LayoutParams.FLAG_SECURE
                        | LayoutParams.FLAG_SHOW_WHEN_LOCKED | LayoutParams.FLAG_FULLSCREEN,
                PixelFormat.OPAQUE);
        p.setTitle("Duo closed Glance");
        p.gravity = Gravity.TOP | Gravity.LEFT;
        p.layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        p.setFitInsetsTypes(0);
        wm.addView(this, p);
    }

    void detach() {
        kind = null;
        if (getParent() != null) wm.removeViewImmediate(this);
    }

    boolean hasBothGlasses() {
        android.graphics.Rect current = wm.getMaximumWindowMetrics().getBounds();
        return GlanceState.innerEdges(Math.max(current.width(), current.height()),
                Math.min(current.width(), current.height())) != null;
    }

    void show(GlanceState.Kind state, float amount) {
        if ((kind == GlanceState.Kind.RING) != (state == GlanceState.Kind.RING) && getParent() != null) {
            LayoutParams p = (LayoutParams) getLayoutParams();
            if (state == GlanceState.Kind.RING) p.flags |= LayoutParams.FLAG_KEEP_SCREEN_ON;
            else p.flags &= ~LayoutParams.FLAG_KEEP_SCREEN_ON;
            wm.updateViewLayout(this, p);
        }
        kind = state;
        level = Math.max(0, Math.min(1, amount));
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        if (kind == null || getDisplay() == null) return;
        drawBands(c, getWidth(), getHeight(), getDisplay().getRotation());
    }

    void drawBands(Canvas c, int width, int height, int rotation) {
        if (kind == null) return;
        int naturalWidth = rotation % 2 == 0 ? width : height;
        int naturalHeight = rotation % 2 == 0 ? height : width;
        int[] edges = GlanceState.innerEdges(naturalWidth, naturalHeight);
        if (edges == null) return;
        c.save();
        if (rotation == 1) { c.translate(0, height); c.rotate(-90); }
        if (rotation == 2) { c.translate(width, height); c.rotate(180); }
        if (rotation == 3) { c.translate(width, 0); c.rotate(90); }
        float dp = getResources().getDisplayMetrics().density;
        int band = Math.round(32 * dp);
        for (int side = 0; side < 2; side++) {
            float x = side == 0 ? edges[0] - band : edges[1];
            c.save();
            c.clipRect(x, 0, x + band, naturalHeight);
            drawBand(c, x, band, dp, naturalHeight);
            c.restore();
        }
        c.restore();
    }

    private void drawBand(Canvas c, float x, int band, float dp, int h) {
        paint.setStyle(Paint.Style.FILL);
        if (kind == GlanceState.Kind.BATTERY || kind == GlanceState.Kind.VOLUME) {
            paint.setColor(kind == GlanceState.Kind.BATTERY
                    ? (level < .15f ? 0xffff6259 : 0xff6cc56c) : 0xff9cbaff);
            c.drawRect(x, h - Math.max(2 * dp, h * level), x + band, h, paint);
            return;
        }
        if (kind == GlanceState.Kind.RING) {
            paint.setColor(0xff64ce76);
            float t = (android.os.SystemClock.uptimeMillis() % 1800L) / 1800f;
            paint.setAlpha(Math.round(105 + 150 * (1 - Math.abs(2 * t - 1))));
            c.drawRect(x, 0, x + band, h, paint);
            postInvalidateDelayed(64);
            return;
        }
        c.translate(x + band / 2f, 28 * dp);
        c.rotate(90);
        paint.setColor(Color.WHITE);
        paint.setTypeface(Typeface.DEFAULT_BOLD);
        paint.setTextSize(14 * dp);
        java.text.DateFormat format = DateFormat.getTimeFormat(getContext());
        String time = format.format(new Date());
        c.drawText(time, 0, -(paint.ascent() + paint.descent()) / 2f, paint);
        float mark = paint.measureText(time) + 13 * dp;
        if (kind == GlanceState.Kind.MESSAGE) {
            paint.setColor(0xff8db5ff);
            c.drawRoundRect(mark, -6 * dp, mark + 14 * dp, 5 * dp, 3 * dp, 3 * dp, paint);
            android.graphics.Path tip = new android.graphics.Path();
            tip.moveTo(mark + 2 * dp, 4 * dp);
            tip.lineTo(mark + 2 * dp, 8 * dp);
            tip.lineTo(mark + 7 * dp, 4 * dp);
            c.drawPath(tip, paint);
        } else if (kind == GlanceState.Kind.MISSED_CALL) {
            paint.setColor(0xffff8a80);
            paint.setStrokeWidth(2.5f * dp);
            paint.setStrokeCap(Paint.Cap.ROUND);
            c.drawLine(mark, -5 * dp, mark + 9 * dp, 4 * dp, paint);
            c.drawLine(mark + 9 * dp, 4 * dp, mark + 9 * dp, -2 * dp, paint);
            c.drawLine(mark + 9 * dp, 4 * dp, mark + 3 * dp, 4 * dp, paint);
        }
    }
}
