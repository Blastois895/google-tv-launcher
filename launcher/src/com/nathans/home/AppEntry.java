package com.nathans.home;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One launchable app, with its tile art already rendered. */
final class AppEntry {
    private static final String PREFS = "layout";
    private static final String KEY_ORDER = "order";
    private static final String KEY_HIDDEN = "hidden";

    private static final String KEY_DOCK = "dock";

    /** Main row on first run; every other app starts in the folder. */
    private static final List<String> DEFAULT_DOCK = Arrays.asList(
            "com.nuvio.tv",
            "io.gh.reisxd.tizentube.cobalt",
            "com.nordvpn.android",
            "com.android.vending");

    final String pkg;
    final ComponentName component;
    final String label;
    final boolean system;
    Bitmap art;
    int accent;

    private AppEntry(String pkg, ComponentName component, String label, boolean system) {
        this.pkg = pkg;
        this.component = component;
        this.label = label;
        this.system = system;
    }

    /** Loads visible apps in the saved order. Slow: call off the main thread. */
    static List<AppEntry> load(Context context, int artW, int artH) {
        PackageManager pm = context.getPackageManager();
        Map<String, ResolveInfo> found = new LinkedHashMap<>();
        collect(pm, Intent.CATEGORY_LEANBACK_LAUNCHER, false, found);
        // Sideloaded phone apps have no TV entry, so stock launchers lose them.
        collect(pm, Intent.CATEGORY_LAUNCHER, true, found);
        found.remove(context.getPackageName());
        found.remove("com.android.tv.settings"); // has its own button

        Set<String> hidden = hidden(context);
        List<AppEntry> apps = new ArrayList<>();
        for (ResolveInfo ri : found.values()) {
            ActivityInfo ai = ri.activityInfo;
            if (hidden.contains(ai.packageName)) continue;
            AppEntry entry = new AppEntry(ai.packageName,
                    new ComponentName(ai.packageName, ai.name),
                    ai.applicationInfo.loadLabel(pm).toString(), isSystem(ai.applicationInfo));
            entry.renderArt(pm, ai, artW, artH);
            float dp = context.getResources().getDisplayMetrics().density;
            entry.art = Glass.tile(entry.art, TileView.RADIUS * TileView.FOCUS_SCALE * dp, dp);
            apps.add(entry);
        }

        String saved = prefs(context).getString(KEY_ORDER, null);
        List<String> order = saved == null
                ? Collections.emptyList() : Arrays.asList(TextUtils.split(saved, ","));
        Collections.sort(apps, (a, b) -> {
            int ia = order.indexOf(a.pkg);
            int ib = order.indexOf(b.pkg);
            if (ia < 0) ia = Integer.MAX_VALUE;
            if (ib < 0) ib = Integer.MAX_VALUE;
            return ia != ib ? Integer.compare(ia, ib) : a.label.compareToIgnoreCase(b.label);
        });
        return apps;
    }

    private static void collect(PackageManager pm, String category, boolean userAppsOnly,
            Map<String, ResolveInfo> into) {
        Intent intent = new Intent(Intent.ACTION_MAIN).addCategory(category);
        for (ResolveInfo ri : pm.queryIntentActivities(intent, 0)) {
            if (userAppsOnly && isSystem(ri.activityInfo.applicationInfo)) continue;
            into.putIfAbsent(ri.activityInfo.packageName, ri);
        }
    }

    private static boolean isSystem(ApplicationInfo info) {
        return (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
    }

    private void renderArt(PackageManager pm, ActivityInfo ai, int w, int h) {
        Drawable banner = ai.loadBanner(pm);
        if (banner == null) banner = ai.applicationInfo.loadBanner(pm);

        art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        if (banner != null) {
            canvas.drawColor(0xFF1B1E2A);
            banner.setBounds(0, 0, w, h);
            banner.draw(canvas);
            accent = dominant(art);
            return;
        }

        // No TV banner: build a matching card around the app's icon.
        Drawable icon = ai.loadIcon(pm);
        int size = Math.round(h * 0.56f);
        Bitmap iconBitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        icon.setBounds(0, 0, size, size);
        icon.draw(new Canvas(iconBitmap));
        accent = dominant(iconBitmap);
        float[] hsv = new float[3];
        Color.colorToHSV(accent, hsv);
        int top = Color.HSVToColor(new float[] {hsv[0], hsv[1] * 0.7f, 0.42f});
        int bottom = Color.HSVToColor(new float[] {hsv[0], hsv[1] * 0.8f, 0.20f});
        Paint paint = new Paint(Paint.DITHER_FLAG);
        paint.setShader(new LinearGradient(0, 0, w, h, top, bottom, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, w, h, paint);
        canvas.drawBitmap(iconBitmap, (w - size) / 2f, (h - size) / 2f, null);
    }

    /** Average colour weighted towards vivid pixels, kept bright enough to glow. */
    static int dominant(Bitmap source) {
        Bitmap small = Bitmap.createScaledBitmap(source, 24, 14, true);
        float[] hsv = new float[3];
        double r = 0, g = 0, b = 0, total = 0;
        for (int y = 0; y < small.getHeight(); y++) {
            for (int x = 0; x < small.getWidth(); x++) {
                int c = small.getPixel(x, y);
                if (Color.alpha(c) < 128) continue;
                Color.colorToHSV(c, hsv);
                double weight = hsv[1] * hsv[2] + 0.001;
                r += Color.red(c) * weight;
                g += Color.green(c) * weight;
                b += Color.blue(c) * weight;
                total += weight;
            }
        }
        if (total == 0) return 0xFF5B6B9A;
        Color.colorToHSV(Color.rgb((int) (r / total), (int) (g / total), (int) (b / total)), hsv);
        if (hsv[1] < 0.15f) return 0xFF5B6B9A; // black or white art: neutral blue
        hsv[1] = Math.min(hsv[1], 0.85f);
        hsv[2] = Math.max(hsv[2], 0.75f);
        return Color.HSVToColor(hsv);
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Set<String> hidden(Context context) {
        return new HashSet<>(prefs(context).getStringSet(KEY_HIDDEN, Collections.emptySet()));
    }

    static void setHidden(Context context, Set<String> packages) {
        prefs(context).edit().putStringSet(KEY_HIDDEN, packages).apply();
    }

    /** Packages in the main row, in order. */
    static List<String> dock(Context context) {
        String saved = prefs(context).getString(KEY_DOCK, null);
        return new ArrayList<>(saved == null
                ? DEFAULT_DOCK : Arrays.asList(TextUtils.split(saved, ",")));
    }

    static void saveDock(Context context, List<String> packages) {
        prefs(context).edit().putString(KEY_DOCK, TextUtils.join(",", packages)).apply();
    }

    static void saveOrder(Context context, List<AppEntry> apps) {
        List<String> packages = new ArrayList<>();
        for (AppEntry app : apps) packages.add(app.pkg);
        prefs(context).edit().putString(KEY_ORDER, TextUtils.join(",", packages)).apply();
    }
}
