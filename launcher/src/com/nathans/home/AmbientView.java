package com.nathans.home;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RuntimeShader;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;

/** Flowing wallpaper in the focused app's colour, with the weather in front of it. */
final class AmbientView extends ViewGroup {
    private static final int FLOW_DIVISOR = 8;
    /** Animate every second display frame: smooth for slow motion, half the work. */
    private static final int FRAME_SKIP = 2;

    private final Scene flow;
    private Scene weather;
    private Sky sky = Sky.NONE;
    private int accent = 0xFF3D5AFE;
    private ValueAnimator accentAnimator;
    private boolean running;
    private int frame;
    private final long started = SystemClock.uptimeMillis();

    private final Choreographer.FrameCallback tick = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long nanos) {
            if (!running) return;
            if (frame++ % FRAME_SKIP == 0) {
                for (int i = 0; i < getChildCount(); i++) getChildAt(i).invalidate();
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    AmbientView(Context context) {
        super(context);
        flow = new Scene(context, Shaders.FLOW, FLOW_DIVISOR, 1f);
        addView(flow);
        applyAccent();
    }

    void start() {
        if (running) return;
        running = true;
        Choreographer.getInstance().postFrameCallback(tick);
    }

    void stop() {
        running = false;
        Choreographer.getInstance().removeFrameCallback(tick);
    }

    void setAccent(int target) {
        if (accentAnimator != null) accentAnimator.cancel();
        if (target == accent) return;
        accentAnimator = ValueAnimator.ofObject(new ArgbEvaluator(), accent, target);
        accentAnimator.setDuration(1200);
        accentAnimator.addUpdateListener(a -> {
            accent = (int) a.getAnimatedValue();
            applyAccent();
        });
        accentAnimator.start();
    }

    private void applyAccent() {
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        hsv[0] = (hsv[0] + 45f) % 360f;
        setColor("accent", accent);
        setColor("second", Color.HSVToColor(hsv));
    }

    private void setColor(String name, int color) {
        flow.shader.setFloatUniform(name, Color.red(color) / 255f,
                Color.green(color) / 255f, Color.blue(color) / 255f);
    }

    /** Cross-fades to another weather scene. */
    void setSky(Sky next, float strength) {
        if (next == sky && (weather == null || weather.strength == strength)) return;
        sky = next;
        if (weather != null) {
            Scene old = weather;
            old.animate().alpha(0f).setDuration(1200).withEndAction(() -> removeView(old)).start();
            weather = null;
        }
        if (next == Sky.NONE) return;
        weather = new Scene(getContext(), next.shader, next.divisor, strength);
        if (next == Sky.FOG || next == Sky.CLOUDS) {
            weather.shader.setFloatUniform("top", next == Sky.CLOUDS ? 1f : 0f);
        }
        weather.lightning = next == Sky.STORM;
        weather.rain = next == Sky.STORM || next == Sky.RAIN;
        weather.paint.setAlpha(190); // sits back in the darker scene
        weather.setAlpha(0f);
        addView(weather);
        weather.animate().alpha(1f).setDuration(1200).start();
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        for (int i = 0; i < getChildCount(); i++) {
            Scene scene = (Scene) getChildAt(i);
            int w = (r - l + scene.divisor - 1) / scene.divisor;
            int h = (b - t + scene.divisor - 1) / scene.divisor;
            scene.layout(0, 0, w, h);
            scene.setScaleX((r - l) / (float) w);
            scene.setScaleY((b - t) / (float) h);
        }
    }

    /** One shader, drawn into a small texture that the GPU stretches to full screen. */
    private final class Scene extends View {
        final RuntimeShader shader;
        final int divisor;
        final float strength;
        boolean rain;
        boolean lightning;
        private final Paint paint = new Paint();

        Scene(Context context, String source, int divisor, float strength) {
            super(context);
            this.divisor = divisor;
            this.strength = strength;
            shader = new RuntimeShader(source);
            shader.setFloatUniform("amount", strength);
            setPivotX(0);
            setPivotY(0);
            setLayerType(LAYER_TYPE_HARDWARE, null);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float seconds = ((SystemClock.uptimeMillis() - started) % 7_200_000L) / 1000f + 20f;
            shader.setFloatUniform("size", getWidth(), getHeight());
            shader.setFloatUniform("t", seconds);
            if (rain) shader.setFloatUniform("flash", lightning ? flash(seconds) : 0f);
            paint.setShader(shader);
            canvas.drawRect(0, 0, getWidth(), getHeight(), paint);
        }
    }

    /** A soft double flicker roughly every eleven seconds. */
    private static float flash(float seconds) {
        float s = seconds % 11f;
        float first = s < 0.5f ? 1f - s / 0.5f : 0f;
        float second = s > 0.28f && s < 1.1f ? 0.7f * (1f - (s - 0.28f) / 0.82f) : 0f;
        return 0.55f * Math.max(first, second);
    }
}
