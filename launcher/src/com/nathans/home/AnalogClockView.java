package com.nathans.home;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.time.LocalTime;

/** Large background clock with no face or frame: hour and minute marks and two hands. */
final class AnalogClockView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float dp = getResources().getDisplayMetrics().density;
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            postDelayed(this, 10_000 - System.currentTimeMillis() % 10_000);
        }
    };

    AnalogClockView(Context context) {
        super(context);
        paint.setStrokeCap(Paint.Cap.ROUND);
        setLayerType(LAYER_TYPE_HARDWARE, null); // redrawn only when the hands move
        setContentDescription("Clock");
    }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        removeCallbacks(tick);
        if (visibility == VISIBLE) tick.run();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        LocalTime now = LocalTime.now();
        float r = Math.min(getWidth(), getHeight()) / 2f;
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            line(canvas, i * 6, r * (hour ? 0.87f : 0.93f), r * 0.97f,
                    hour ? 2.6f : 1.1f, hour ? 0xB3FFFFFF : 0x59FFFFFF);
        }
        float minute = now.getMinute() + now.getSecond() / 60f;
        line(canvas, (now.getHour() % 12 + minute / 60f) * 30, 0, r * 0.48f, 5f, 0xD9FFFFFF);
        line(canvas, minute * 6, 0, r * 0.76f, 3.2f, 0xD9FFFFFF);
        canvas.restore();
    }

    private void line(Canvas canvas, float degrees, float from, float to, float width, int color) {
        canvas.save();
        canvas.rotate(degrees);
        paint.setColor(color);
        paint.setStrokeWidth(width * dp);
        canvas.drawLine(0, -from, 0, -to, paint);
        canvas.restore();
    }
}
