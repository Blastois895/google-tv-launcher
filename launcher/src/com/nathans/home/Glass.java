package com.nathans.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/** Dark liquid glass: a see-through smoked panel whose rim catches light at two corners. */
final class Glass extends Drawable {
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint sheen = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final float radius;
    private final float dp;

    Glass(int color, float radius, float dp) {
        this.radius = radius;
        this.dp = dp;
        fill.setColor(color);
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(1.2f * dp);
    }

    void setColor(int color) {
        fill.setColor(color);
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect b) {
        box.set(b);
        box.inset(0.6f * dp, 0.6f * dp);
        sheen.setShader(new LinearGradient(0, b.top, 0, b.bottom,
                new int[] {0x1AFFFFFF, 0x05FFFFFF, 0x00FFFFFF, 0x0AFFFFFF},
                new float[] {0f, 0.32f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        rim.setShader(new LinearGradient(b.left, b.top, b.right, b.bottom,
                new int[] {0x8CFFFFFF, 0x24FFFFFF, 0x12FFFFFF, 0x59FFFFFF},
                new float[] {0f, 0.35f, 0.65f, 1f}, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        float r = Math.min(radius, box.height() / 2);
        canvas.drawRoundRect(box, r, r, fill);
        canvas.drawRoundRect(box, r, r, sheen);
        canvas.drawRoundRect(box, r, r, rim);
    }

    @Override
    public void setAlpha(int alpha) {}

    @Override
    public void setColorFilter(ColorFilter filter) {}

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }

    /**
     * Turns flat tile art into dark tinted glass, once, so it costs nothing to draw later.
     * The banner's background becomes smoked glass; its logo is lifted off and kept solid.
     */
    static Bitmap tile(Bitmap art, float radius, float dp) {
        int w = art.getWidth();
        int h = art.getHeight();
        int[] in = new int[w * h];
        int[] out = new int[w * h];
        art.getPixels(in, 0, w, 0, 0, w, h);

        float[] back = new float[3];
        float sum = 0;
        for (int x = 0; x < w; x++) {
            for (int y : new int[] {EDGE, h - 1 - EDGE}) sum += luminance(in[y * w + x]);
        }
        boolean lightArt = sum / (2 * w) > 0.5f;
        boolean[] enclosed = lightArt ? enclosed(in, w, h) : null;

        float band = 12 * dp;
        float[] logo = new float[4];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // Distance inside a rounded rectangle, and the direction to its edge.
                float cx = x + 0.5f - w / 2f;
                float cy = y + 0.5f - h / 2f;
                float qx = Math.abs(cx) - (w / 2f - radius);
                float qy = Math.abs(cy) - (h / 2f - radius);
                float nx, ny, inside;
                if (qx > 0 && qy > 0) {
                    float len = (float) Math.sqrt(qx * qx + qy * qy);
                    inside = radius - len;
                    nx = qx / len;
                    ny = qy / len;
                } else if (qx > qy) {
                    inside = radius - qx;
                    nx = 1;
                    ny = 0;
                } else {
                    inside = radius - qy;
                    nx = 0;
                    ny = 1;
                }
                if (inside <= 0) continue;
                nx *= Math.signum(cx);
                ny *= Math.signum(cy);

                int c = in[y * w + x];
                background(in, w, h, x, y, back);
                if (lightArt) liftLogo(c, back, enclosed[y * w + x], logo);
                else keepLogo(c, back, logo);

                // Smoked glass with a hint of the brand colour.
                float tint = lightArt ? 0.05f : 0.20f;
                // Logos stop short of the edge; anything there is a border in the banner art.
                float m = logo[3] * smooth(4 * dp, 6.5f * dp, inside);
                float a = GLASS_ALPHA + (1 - GLASS_ALPHA) * m;
                float g0 = (1 - m) * GLASS_ALPHA;
                float r = (logo[0] * m + (12 + back[0] * tint) * g0) / (m + g0);
                float g = (logo[1] * m + (14 + back[1] * tint) * g0) / (m + g0);
                float b = (logo[2] * m + (21 + back[2] * tint) * g0) / (m + g0);

                // Light on the glass: a bright rim, an inner glow and a sheen from above.
                float dot = nx * 0.55f + ny * 0.83f;
                float near = Math.max(0, 1 - inside / band);
                float edge = Math.max(0, 1 - inside / (1.6f * dp));
                float light = edge * (0.14f + (dot < 0 ? 0.60f : 0.34f) * dot * dot);
                light += near * near * 0.09f * (0.4f + 0.6f * Math.abs(dot));
                light += 0.08f * smooth(0.45f, 0f, y / (float) h) * (1 - m);
                light = Math.min(light, 0.95f);
                float total = light + a * (1 - light);
                float keep = a * (1 - light) / total;
                float white = 255 * light / total;
                out[y * w + x] = Math.round(255 * total * Math.min(1, inside)) << 24
                        | Math.round(r * keep + white) << 16
                        | Math.round(g * keep + white) << 8
                        | Math.round(b * keep + white);
            }
        }
        return Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
    }

    private static final int EDGE = 3;
    private static final float GLASS_ALPHA = 0.66f;

    /** Estimates the background behind a pixel from the tile's four edges (handles gradients). */
    private static void background(int[] in, int w, int h, int x, int y, float[] back) {
        float u = x / (w - 1f);
        float v = y / (h - 1f);
        int left = in[y * w + EDGE];
        int right = in[y * w + w - 1 - EDGE];
        int top = in[EDGE * w + x];
        int bottom = in[(h - 1 - EDGE) * w + x];
        for (int i = 0; i < 3; i++) {
            int s = 16 - 8 * i;
            float across = (left >> s & 255) * (1 - u) + (right >> s & 255) * u;
            float down = (top >> s & 255) * (1 - v) + (bottom >> s & 255) * v;
            back[i] = (across + down) / 2;
        }
    }

    /** On dark or coloured art the logo is already readable: keep whatever stands out. */
    private static void keepLogo(int c, float[] back, float[] logo) {
        float distance = 0;
        for (int i = 0; i < 3; i++) {
            logo[i] = c >> (16 - 8 * i) & 255;
            distance += (logo[i] - back[i]) * (logo[i] - back[i]);
        }
        logo[3] = smooth(30, 110, (float) Math.sqrt(distance));
    }

    /**
     * On light art, removes the background colour to leave the logo with clean edges, then
     * brightens parts that would be too dark to read on smoked glass.
     */
    private static void liftLogo(int c, float[] back, boolean solid, float[] logo) {
        float alpha = 0;
        for (int i = 0; i < 3; i++) {
            float v = c >> (16 - 8 * i) & 255;
            float room = v < back[i] ? back[i] : 255 - back[i];
            if (room > 12) alpha = Math.max(alpha, Math.abs(v - back[i]) / room);
            logo[i] = v;
        }
        if (solid) {
            logo[3] = 1;
            return;
        }
        logo[3] = smooth(0.04f, 0.16f, alpha) * Math.min(1, alpha);
        if (logo[3] < 0.01f) return;
        float max = 1;
        for (int i = 0; i < 3; i++) {
            logo[i] = Math.max(0, Math.min(255, back[i] + (logo[i] - back[i]) / alpha));
            max = Math.max(max, logo[i]);
        }
        float lift = smooth(0.68f, 0.45f, max / 255);
        float target = 236;
        for (int i = 0; i < 3; i++) {
            float bright = target * (0.55f + 0.45f * logo[i] / max); // paler, same hue
            if (max < 60) bright = target; // black lettering becomes plain white
            logo[i] += (bright - logo[i]) * lift;
        }
    }

    /**
     * Finds background-coloured shapes sealed inside a vivid logo, such as the play arrow
     * in YouTube's red badge, which should stay solid. Holes in letters are left as glass.
     */
    private static boolean[] enclosed(int[] in, int w, int h) {
        boolean[] keep = new boolean[w * h];
        boolean[] seen = new boolean[w * h];
        int[] stack = new int[w * h];
        for (int start = 0; start < in.length; start++) {
            if (seen[start] || !pale(in[start])) continue;
            int size = 0, next = 0, vivid = 0, rim = 0;
            boolean open = false;
            seen[start] = true;
            stack[size++] = start;
            while (next < size) {
                int at = stack[next++];
                int x = at % w, y = at / w;
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) {
                    open = true;
                    continue;
                }
                for (int to : new int[] {at - 1, at + 1, at - w, at + w}) {
                    if (pale(in[to])) {
                        if (!seen[to]) {
                            seen[to] = true;
                            stack[size++] = to;
                        }
                    } else {
                        rim++;
                        // Look past the blended edge pixel for the true colour.
                        int past = Math.max(0, Math.min(in.length - 1, to + 2 * (to - at)));
                        if (vivid(in[past])) vivid++;
                    }
                }
            }
            if (open || vivid * 2 < rim) continue;
            for (int i = 0; i < size; i++) {
                int at = stack[i];
                for (int to : new int[] {at, at - 1, at + 1, at - w, at + w}) keep[to] = true;
            }
        }
        return keep;
    }

    private static boolean pale(int c) {
        return Math.min(Math.min(c >> 16 & 255, c >> 8 & 255), c & 255) > 200;
    }

    private static boolean vivid(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        int max = Math.max(r, Math.max(g, b));
        return max > 130 && max - Math.min(r, Math.min(g, b)) > max / 2;
    }

    private static float luminance(int c) {
        return (0.3f * (c >> 16 & 255) + 0.59f * (c >> 8 & 255) + 0.11f * (c & 255)) / 255f;
    }

    private static float smooth(float from, float to, float v) {
        float x = Math.max(0, Math.min(1, (v - from) / (to - from)));
        return x * x * (3 - 2 * x);
    }
}
