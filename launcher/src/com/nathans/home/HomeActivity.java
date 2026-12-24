package com.nathans.home;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Home screen: clocks, weather, a main row of apps and a folder for the rest. */
public final class HomeActivity extends Activity {
    private static final int COLUMNS = 5;
    /** The last place in the main row belongs to the folder. */
    private static final int DOCK_MAX = COLUMNS - 1;
    private static final String KEY_ZIP = "zip";
    /** A Sky name, or absent to follow the local weather. */
    private static final String KEY_SKY = "sky";
    private static final long REFRESH_MS = 20 * 60 * 1000;
    private static final long FIRST_RETRY_MS = 10 * 1000;

    private final ExecutorService loader = Executors.newSingleThreadExecutor();
    private final List<TileView> tiles = new ArrayList<>();
    private final List<TileView> folderTiles = new ArrayList<>();
    private final List<View> buttons = new ArrayList<>();
    private final ExecutorService network = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<AppEntry> apps = new ArrayList<>();
    private Weather weather;

    private float dp;
    private int marginX, gap, tileW, tileH, dockTop, folderTop, rowPitch;

    private FrameLayout root;
    private AmbientView ambient;
    private FrameLayout content;
    private View dock;
    private View header;
    private View clock;
    private LinearLayout menu;
    private View scrim;
    private TextView temperature;
    private TextView conditions;
    private FrameLayout folder;
    private FrameLayout folderContent;
    private TileView folderTile;
    private TileView movingTile;
    private View beforeMenu;

    private long refreshedAt;
    private long retryMs = FIRST_RETRY_MS;
    private boolean started;

    private int selected;
    private boolean moving;
    private boolean swallowConfirm;

    private final Runnable refreshLoop = new Runnable() {
        @Override
        public void run() {
            refreshOnline();
            handler.postDelayed(this, REFRESH_MS);
        }
    };
    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            reload();
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        widgetPrefs().edit().remove("addon").apply(); // from the removed Nuvio row
        measureLayout();
        buildScreen();

        IntentFilter filter = new IntentFilter();
        filter.addAction(Intent.ACTION_PACKAGE_ADDED);
        filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
        filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        registerReceiver(packages, filter);
        reload();
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        ambient.start();
        long stale = SystemClock.elapsedRealtime() - refreshedAt;
        handler.postDelayed(refreshLoop,
                refreshedAt == 0 ? 0 : Math.max(0, REFRESH_MS - stale));
    }

    @Override
    protected void onStop() {
        started = false;
        ambient.stop();
        handler.removeCallbacks(refreshLoop);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(packages);
        loader.shutdownNow();
        network.shutdownNow();
        super.onDestroy();
    }

    /** Home pressed while already home: return to the first app. */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        closeMenu();
        stopMoving();
        folder.setVisibility(View.GONE);
        select(0);
    }

    // ---- Layout ----

    private void measureLayout() {
        dp = getResources().getDisplayMetrics().density;
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        marginX = px(56);
        gap = px(18);
        tileW = (screenW - 2 * marginX - (COLUMNS - 1) * gap) / COLUMNS;
        tileH = tileW * 9 / 16;
        rowPitch = tileH + px(46);
        dockTop = screenH - tileH - px(92);
        folderTop = px(104);
    }

    private void buildScreen() {
        root = new FrameLayout(this);
        ambient = new AmbientView(this);
        root.addView(ambient, new FrameLayout.LayoutParams(-1, -1));

        // Half the screen high at the top centre, behind everything else.
        clock = new AnalogClockView(this);
        FrameLayout.LayoutParams clockLp = new FrameLayout.LayoutParams(
                getResources().getDisplayMetrics().widthPixels / 2,
                getResources().getDisplayMetrics().heightPixels / 2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        root.addView(clock, clockLp);

        header = buildHeader();
        root.addView(header, new FrameLayout.LayoutParams(-1, -2));

        content = new FrameLayout(this);
        content.setClipChildren(false);
        content.setClipToPadding(false);
        root.setClipChildren(false);
        root.addView(content, new FrameLayout.LayoutParams(-1, -2));

        dock = new View(this);
        dock.setBackground(new Glass(0x800A0C12, px(30), dp));

        folder = new FrameLayout(this);
        folder.setBackgroundColor(0x660B0D14);
        folder.setVisibility(View.GONE);
        folder.setClipChildren(false);
        folderContent = new FrameLayout(this);
        folderContent.setClipChildren(false);
        folder.addView(folderContent, new FrameLayout.LayoutParams(-1, -2));
        root.addView(folder, new FrameLayout.LayoutParams(-1, -1));

        scrim = new View(this);
        scrim.setBackgroundColor(0x99000000);
        scrim.setAlpha(0f);
        scrim.setVisibility(View.GONE);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(px(12), px(16), px(12), px(12));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(0xF2232736);
        panel.setCornerRadius(px(20));
        menu.setBackground(panel);
        menu.setElevation(px(24));
        menu.setVisibility(View.GONE);
        root.addView(menu, new FrameLayout.LayoutParams(px(260), -2, Gravity.CENTER));

        setContentView(root);
        applySky();
    }

    private View buildHeader() {
        FrameLayout bar = new FrameLayout(this);
        bar.setPadding(marginX, px(36), marginX, 0);

        // Time, then the temperature in bold, then the date and conditions.
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(style(clockText("h:mm", "H:mm"), 64, "sans-serif-thin", 0xFFFFFFFF));
        temperature = style(new TextView(this), 48, "sans-serif-medium", 0xFFFFFFFF);
        LinearLayout.LayoutParams temperatureLp = new LinearLayout.LayoutParams(-2, -2);
        temperatureLp.topMargin = px(4);
        temperatureLp.leftMargin = px(4);
        info.addView(temperature, temperatureLp);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-2, -2);
        lineLp.topMargin = px(6);
        lineLp.leftMargin = px(4);
        info.addView(style(clockText("EEEE, MMMM d", "EEEE, MMMM d"), 18, "sans-serif",
                0xB3FFFFFF), lineLp);
        conditions = style(new TextView(this), 18, "sans-serif", 0xB3FFFFFF);
        info.addView(conditions, lineLp);
        bar.addView(info, new FrameLayout.LayoutParams(-2, -2, Gravity.START));
        showWeather(null);
        LinearLayout settings = new LinearLayout(this);
        settings.setClipChildren(false);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        settings.addView(headerButton(R.drawable.ic_widgets, "Widgets", this::openWidgetMenu));
        settings.addView(headerButton(R.drawable.ic_wifi, "Network",
                () -> start(new Intent(Settings.ACTION_WIFI_SETTINGS))));
        settings.addView(headerButton(R.drawable.ic_settings, "Settings",
                () -> start(new Intent(Settings.ACTION_SETTINGS))));
        FrameLayout.LayoutParams settingsLp =
                new FrameLayout.LayoutParams(-2, -2, Gravity.END);
        settingsLp.rightMargin = -px(7); // line the last button up with the dock's tiles
        bar.addView(settings, settingsLp);

        return bar;
    }

    private TextClock clockText(String f12, String f24) {
        TextClock view = new TextClock(this);
        view.setFormat12Hour(f12);
        view.setFormat24Hour(f24);
        return view;
    }

    private static TextView style(TextView view, int sp, String font, int color) {
        view.setTextSize(sp);
        view.setTextColor(color);
        view.setTypeface(Typeface.create(font, Typeface.NORMAL));
        view.setIncludeFontPadding(false);
        return view;
    }
    private View headerButton(int icon, String name, Runnable action) {
        ImageView button = new ImageView(this);
        button.setImageResource(icon);
        button.setContentDescription(name);
        button.setPadding(px(10), px(10), px(10), px(10));
        button.setFocusable(true);
        button.setClickable(true);
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {android.R.attr.state_focused}, circle(0xFFFFFFFF));
        bg.addState(new int[0], new Glass(0x990C0E15, px(21), dp));
        button.setBackground(bg);
        button.setColorFilter(0xFFFFFFFF);
        button.setOnFocusChangeListener((v, focused) -> {
            button.setColorFilter(focused ? 0xFF11131C : 0xFFFFFFFF);
            v.animate().scaleX(focused ? 1.12f : 1f).scaleY(focused ? 1.12f : 1f)
                    .setDuration(160).start();
        });
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(42), px(42));
        lp.leftMargin = lp.rightMargin = px(7);
        button.setLayoutParams(lp);
        buttons.add(button);
        return button;
    }

    private static GradientDrawable circle(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setColor(color);
        return d;
    }

    // ---- Apps ----

    private void reload() {
        int artW = Math.round(tileW * TileView.FOCUS_SCALE);
        int artH = Math.round(tileH * TileView.FOCUS_SCALE);
        loader.execute(() -> {
            List<AppEntry> loaded = AppEntry.load(this, artW, artH);
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                apps = loaded;
                rebuild();
            });
        });
    }

    /** Lays out main row and folder again, keeping focus where it was. */
    private void rebuild() {
        if (apps.isEmpty()) return;
        moving = false;
        movingTile = null;
        View focus = menu.getVisibility() == View.VISIBLE ? beforeMenu : getCurrentFocus();
        boolean first = tiles.isEmpty();
        boolean inFolder = folderOpen();
        int folderIndex = folderTiles.indexOf(focus);
        boolean onFolderTile = focus != null && focus == folderTile;
        String keepApp = null;
        if (focus instanceof TileView) {
            TileView tile = (TileView) focus;
            if (tile.app != null) keepApp = tile.app.pkg;
        }

        List<AppEntry> main = new ArrayList<>();
        for (String pkg : AppEntry.dock(this)) {
            for (AppEntry app : apps) {
                if (app.pkg.equals(pkg) && main.size() < DOCK_MAX) main.add(app);
            }
        }
        List<AppEntry> rest = new ArrayList<>(apps);
        rest.removeAll(main);

        content.removeAllViews();
        folderContent.removeAllViews();
        tiles.clear();
        folderTiles.clear();
        folderTile = null;
        FrameLayout.LayoutParams dockLp = new FrameLayout.LayoutParams(-1, tileH + px(54));
        dockLp.leftMargin = dockLp.rightMargin = marginX - px(18);
        dockLp.topMargin = dockTop - px(18);
        content.addView(dock, dockLp);

        View target = null;
        for (AppEntry app : main) {
            TileView tile = addTile(app, content, tiles);
            if (!inFolder && app.pkg.equals(keepApp)) target = tile;
        }
        if (!rest.isEmpty()) {
            folderTile = new TileView(this, "Apps", null, tileW, tileH);
            folderTile.setArt(folderArt(rest));
            folderTile.setOnClickListener(v -> openFolder());
            folderTile.setTranslationX(tileX(tiles.size()));
            folderTile.setTranslationY(dockTop);
            content.addView(folderTile, new FrameLayout.LayoutParams(tileW, rowPitch));
            if (onFolderTile) target = folderTile;
        }

        folderContent.addView(heading("Apps", 24, px(48)));
        for (AppEntry app : rest) {
            TileView tile = addTile(app, folderContent, folderTiles);
            if (inFolder && app.pkg.equals(keepApp)) target = tile;
        }
        int rows = (rest.size() + COLUMNS - 1) / COLUMNS;
        folderContent.setMinimumHeight(folderTop + rows * rowPitch);

        if (inFolder && rest.isEmpty()) {
            folder.setVisibility(View.GONE);
            inFolder = false;
        }
        if (target == null && (first || focus instanceof TileView)) {
            if (inFolder) {
                target = folderTiles.get(Math.max(0, Math.min(folderIndex, folderTiles.size() - 1)));
            } else {
                List<View> row = mainRow();
                target = row.get(Math.min(selected, row.size() - 1));
            }
        }
        if (menu.getVisibility() == View.VISIBLE) {
            if (target != null) beforeMenu = target;
        } else if (target != null) {
            focusOn(target);
        } else if (focus != null) {
            focus.requestFocus();
        }
    }

    private TileView addTile(AppEntry app, FrameLayout parent, List<TileView> group) {
        TileView tile = new TileView(this, app.label, app, tileW, tileH);
        tile.setOnClickListener(v -> start(launchIntent(app)));
        tile.setOnLongClickListener(v -> {
            swallowConfirm = true;
            openMenu(tile);
            return true;
        });
        parent.addView(tile, new FrameLayout.LayoutParams(tileW, rowPitch));
        group.add(tile);
        place(group, group.size() - 1, false);
        return tile;
    }

    private TextView heading(String text, int sp, int top) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(0xE6FFFFFF);
        view.setTextSize(sp);
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setTranslationX(marginX);
        view.setTranslationY(top);
        view.setLayoutParams(new FrameLayout.LayoutParams(-2, -2));
        return view;
    }

    /** Folder cover: small versions of the first six apps inside. */
    private Bitmap folderArt(List<AppEntry> inside) {
        int w = Math.round(tileW * TileView.FOCUS_SCALE);
        int h = Math.round(tileH * TileView.FOCUS_SCALE);
        Bitmap art = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        canvas.drawColor(0xFF2A3040);
        float space = w * 0.05f;
        float miniW = (w - 4 * space) / 3;
        float miniH = miniW * 9 / 16;
        float top = (h - 2 * miniH - space) / 2;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        for (int i = 0; i < Math.min(6, inside.size()); i++) {
            float x = space + (i % 3) * (miniW + space);
            float y = top + (i / 3) * (miniH + space);
            Bitmap source = inside.get(i).art;
            BitmapShader shader = new BitmapShader(source,
                    Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            Matrix matrix = new Matrix();
            matrix.setScale(miniW / source.getWidth(), miniH / source.getHeight());
            matrix.postTranslate(x, y);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
            canvas.drawRoundRect(x, y, x + miniW, y + miniH, px(4), px(4), paint);
        }
        return Glass.tile(art, TileView.RADIUS * TileView.FOCUS_SCALE * dp, dp);
    }

    private boolean folderOpen() {
        return folder.getVisibility() == View.VISIBLE;
    }

    private void openFolder() {
        folder.setAlpha(0f);
        folder.setVisibility(View.VISIBLE);
        folder.animate().alpha(1f).setDuration(180).start();
        folderContent.setTranslationY(0);
        focusOn(folderTiles.get(0));
    }

    private void closeFolder() {
        if (folderTile != null) focusOn(folderTile);
        else select(0);
        folder.setVisibility(View.GONE);
    }

    private List<View> mainRow() {
        List<View> row = new ArrayList<>(tiles);
        if (folderTile != null) row.add(folderTile);
        return row;
    }

    private int tileX(int index) {
        return marginX + (index % COLUMNS) * (tileW + gap);
    }

    /** Puts a tile where its position in the main row or folder says it belongs. */
    private void place(List<TileView> group, int index, boolean animate) {
        TileView tile = group.get(index);
        float x = tileX(index);
        float y = group == tiles ? dockTop : folderTop + (index / COLUMNS) * rowPitch;
        if (animate) {
            tile.animate().translationX(x).translationY(y).setDuration(200).start();
        } else {
            tile.setTranslationX(x);
            tile.setTranslationY(y);
        }
    }

    private void select(int index) {
        List<View> row = mainRow();
        if (row.isEmpty()) buttons.get(buttons.size() - 1).requestFocus();
        else focusOn(row.get(Math.max(0, Math.min(index, row.size() - 1))));
    }

    /** Focuses a view, tints the wallpaper to match and shows home or folder. */
    private void focusOn(View view) {
        view.requestFocus();
        int inFolder = folderTiles.indexOf(view);
        if (inFolder >= 0) {
            ambient.setAccent(folderTiles.get(inFolder).app.accent);
            int hidden = Math.max(0, inFolder / COLUMNS - 2); // three rows fit
            folderContent.animate().translationY(-hidden * rowPitch).setDuration(260).start();
        } else {
            int index = mainRow().indexOf(view);
            if (index >= 0) selected = index;
            if (index >= 0 && view != folderTile) ambient.setAccent(tiles.get(index).app.accent);
        }
        float home = inFolder >= 0 ? 0f : 1f; // home fades away behind the folder
        content.animate().alpha(home).setDuration(180).start();
        clock.animate().alpha(home).setDuration(180).start();
        header.animate().alpha(home).setDuration(180).start();
    }

    private static Intent launchIntent(AppEntry app) {
        return new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
                .setComponent(app.component)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                        | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
    }

    private void start(Intent intent) {
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException e) {
            Toast.makeText(this, "Couldn't open that", Toast.LENGTH_SHORT).show();
        }
    }

    // ---- Online widgets ----

    private SharedPreferences widgetPrefs() {
        return getSharedPreferences("widgets", MODE_PRIVATE);
    }

    private void refreshOnline() {
        refreshedAt = SystemClock.elapsedRealtime();
        String zip = widgetPrefs().getString(KEY_ZIP, null);
        if (zip != null) loadWeather(zip, false);
    }

    /** Fetches weather; a ZIP the user just typed is saved only once it works. */
    private void loadWeather(String zip, boolean typed) {
        network.execute(() -> {
            Weather result = null;
            String problem = null;
            boolean offline = false;
            try {
                result = Weather.load(zip);
                if (result == null) problem = "Couldn't find ZIP code " + zip;
            } catch (Exception e) {
                problem = "Couldn't reach the weather service";
                offline = true;
            }
            Weather loaded = result;
            String message = problem;
            boolean retry = offline && !typed;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (loaded != null) {
                    weather = loaded;
                    retryMs = FIRST_RETRY_MS;
                    if (typed) widgetPrefs().edit().putString(KEY_ZIP, zip).apply();
                    showWeather(loaded);
                    applySky();
                } else if (typed) {
                    toast(message);
                } else if (retry) {
                    retrySoon();
                }
            });
        });
    }

    /** Wi-Fi is often not up yet just after a restart, so don't wait for the next refresh. */
    private void retrySoon() {
        refreshedAt = 0;
        handler.removeCallbacks(refreshLoop);
        if (started) handler.postDelayed(refreshLoop, retryMs);
        retryMs = Math.min(retryMs * 2, REFRESH_MS);
    }

    private void showWeather(Weather w) {
        if (w == null) {
            temperature.setVisibility(View.GONE);
            conditions.setText(widgetPrefs().contains(KEY_ZIP) ? "" : "Add a ZIP code for weather");
        } else {
            temperature.setVisibility(View.VISIBLE);
            temperature.setText(w.now + "\u00B0");
            conditions.setText(w.summary + "  ·  " + w.place
                    + "\nH " + w.high + "°  L " + w.low + "°");
        }
    }
    /** Uses the chosen scene, or the local weather when set to automatic. */
    private void applySky() {
        String chosen = widgetPrefs().getString(KEY_SKY, null);
        if (chosen != null) ambient.setSky(Sky.valueOf(chosen), 1f);
        else if (weather != null) ambient.setSky(weather.sky, weather.strength);
        else ambient.setSky(Sky.NONE, 1f);
    }

    private void openSkyMenu() {
        String chosen = widgetPrefs().getString(KEY_SKY, null);
        beginMenu("Weather wallpaper");
        addItem((chosen == null ? "✓  " : "") + "Match local weather", () -> {
            widgetPrefs().edit().remove(KEY_SKY).apply();
            applySky();
            if (!widgetPrefs().contains(KEY_ZIP)) toast("Add your weather ZIP code in this menu too");
        });
        for (Sky sky : Sky.values()) {
            addItem((sky.name().equals(chosen) ? "✓  " : "") + sky.label, () -> {
                widgetPrefs().edit().putString(KEY_SKY, sky.name()).apply();
                applySky();
            });
        }
        showMenu();
    }

    // ---- Widget setup ----

    private void openWidgetMenu() {
        beginMenu("Widgets");
        addItem("Weather ZIP code", this::askZip);
        addItem("Weather wallpaper", this::openSkyMenu);
        showMenu();
    }

    private void askZip() {
        ask("Weather ZIP code", "5-digit US ZIP", widgetPrefs().getString(KEY_ZIP, ""),
                InputType.TYPE_CLASS_NUMBER, text -> {
                    if (text.matches("\\d{5}")) loadWeather(text, true);
                    else toast("Enter a 5-digit ZIP code");
                });
    }

    private interface Answer {
        void accept(String text);
    }

    private void ask(String title, String hint, String value, int inputType, Answer answer) {
        beginMenu(title);
        EditText field = new EditText(this);
        field.setInputType(inputType);
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        field.setHint(hint);
        field.setText(value);
        field.setSelectAllOnFocus(true);
        field.setSingleLine(true);
        field.setTextColor(0xFFFFFFFF);
        field.setHintTextColor(0x80FFFFFF);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(px(10), 0, px(10), px(8));
        menu.addView(field, lp);
        Runnable save = () -> answer.accept(field.getText().toString().trim());
        addItem("Save", save);
        field.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            closeMenu();
            save.run();
            return true;
        });
        showMenu();
        field.post(() -> getSystemService(InputMethodManager.class).showSoftInput(field, 0));
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }

    // ---- Menus ----

    private void openMenu(TileView tile) {
        AppEntry app = tile.app;
        beginMenu(app.label);
        addItem("Open", () -> start(launchIntent(app)));
        addItem("Move", () -> {
            moving = true;
            movingTile = tile;
            tile.setMoving(true);
        });
        List<String> main = new ArrayList<>();
        for (TileView t : tiles) main.add(t.app.pkg);
        if (main.contains(app.pkg)) {
            addItem("Move to Apps folder", () -> {
                main.remove(app.pkg);
                AppEntry.saveDock(this, main);
                rebuild();
            });
        } else {
            addItem("Move to main row", () -> {
                if (main.size() >= DOCK_MAX) {
                    toast("The main row is full. Move an app to the folder first.");
                    return;
                }
                main.add(app.pkg);
                AppEntry.saveDock(this, main);
                rebuild();
            });
        }
        addItem("Hide", () -> {
            Set<String> hidden = AppEntry.hidden(this);
            hidden.add(app.pkg);
            AppEntry.setHidden(this, hidden);
            reload();
        });
        int hiddenCount = AppEntry.hidden(this).size();
        if (hiddenCount > 0) {
            addItem("Show hidden apps (" + hiddenCount + ")", () -> {
                AppEntry.setHidden(this, Collections.emptySet());
                reload();
            });
        }
        Uri uri = Uri.fromParts("package", app.pkg, null);
        addItem("App info",
                () -> start(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, uri)));
        if (!app.system) {
            addItem("Uninstall", () -> start(new Intent(Intent.ACTION_DELETE, uri)));
        }

        showMenu();
    }

    private void beginMenu(String text) {
        if (menu.getVisibility() != View.VISIBLE) beforeMenu = getCurrentFocus();
        menu.removeAllViews();
        TextView title = new TextView(this);
        title.setText(text);
        title.setTextColor(0xFFFFFFFF);
        title.setTextSize(17);
        title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        title.setPadding(px(14), px(2), px(14), px(10));
        menu.addView(title);
    }

    private void showMenu() {
        scrim.setVisibility(View.VISIBLE);
        scrim.animate().alpha(1f).setDuration(160).start();
        menu.setVisibility(View.VISIBLE);
        menu.setAlpha(0f);
        menu.setScaleX(0.94f);
        menu.setScaleY(0.94f);
        menu.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start();
        menu.getChildAt(1).requestFocus();
    }

    private void addItem(String text, Runnable action) {
        TextView item = new TextView(this);
        item.setText(text);
        item.setTextSize(15);
        item.setTextColor(0xFFFFFFFF);
        item.setPadding(px(14), px(10), px(14), px(10));
        item.setFocusable(true);
        item.setClickable(true);
        GradientDrawable on = new GradientDrawable();
        on.setColor(0xFFFFFFFF);
        on.setCornerRadius(px(12));
        StateListDrawable bg = new StateListDrawable();
        bg.addState(new int[] {android.R.attr.state_focused}, on);
        item.setBackground(bg);
        item.setOnFocusChangeListener(
                (v, focused) -> item.setTextColor(focused ? 0xFF11131C : 0xFFFFFFFF));
        item.setOnClickListener(v -> {
            closeMenu();
            action.run();
        });
        menu.addView(item, new LinearLayout.LayoutParams(-1, -2));
    }

    private void closeMenu() {
        if (menu.getVisibility() != View.VISIBLE) return;
        // Take focus back before the menu disappears.
        if (beforeMenu != null && beforeMenu.isAttachedToWindow()) focusOn(beforeMenu);
        else select(selected);
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
        menu.setVisibility(View.GONE);
        scrim.animate().alpha(0f).setDuration(160)
                .withEndAction(() -> {
                    if (menu.getVisibility() != View.VISIBLE) scrim.setVisibility(View.GONE);
                }).start();
    }

    // ---- Remote control ----

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        boolean confirm = key == KeyEvent.KEYCODE_DPAD_CENTER || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_NUMPAD_ENTER || key == KeyEvent.KEYCODE_BUTTON_A;

        // The press that opened the menu must not also activate an item in it.
        if (confirm && swallowConfirm) {
            if (!down) swallowConfirm = false;
            return true;
        }
        if (key == KeyEvent.KEYCODE_BACK) {
            if (!down) {
                if (menu.getVisibility() == View.VISIBLE) closeMenu();
                else if (moving) stopMoving();
                else if (folderOpen()) closeFolder();
                else select(0);
            }
            return true; // home has nowhere to go back to
        }
        if (menu.getVisibility() == View.VISIBLE) return menuKey(event, key, down);
        if (moving && confirm) {
            if (down) {
                swallowConfirm = true;
                stopMoving();
            }
            return true;
        }
        if (isArrow(key)) {
            if (down) navigate(key);
            return true;
        }
        if (key == KeyEvent.KEYCODE_MENU && getCurrentFocus() instanceof TileView
                && ((TileView) getCurrentFocus()).app != null) {
            if (!down && !moving) openMenu((TileView) getCurrentFocus());
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private boolean menuKey(KeyEvent event, int key, boolean down) {
        if (!isArrow(key)) return super.dispatchKeyEvent(event);
        int next = menu.indexOfChild(menu.getFocusedChild());
        if (key == KeyEvent.KEYCODE_DPAD_DOWN) next++;
        if (key == KeyEvent.KEYCODE_DPAD_UP) next--;
        if (down && next >= 1 && next < menu.getChildCount()) menu.getChildAt(next).requestFocus();
        return true;
    }

    private static boolean isArrow(int key) {
        return key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT
                || key == KeyEvent.KEYCODE_DPAD_UP || key == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    /** Focusable views from top to bottom, one list per row. */
    private List<List<? extends View>> rows() {
        List<List<? extends View>> rows = new ArrayList<>();
        if (folderOpen()) {
            for (int i = 0; i < folderTiles.size(); i += COLUMNS) {
                rows.add(folderTiles.subList(i, Math.min(i + COLUMNS, folderTiles.size())));
            }
            return rows;
        }
        rows.add(buttons);
        if (!mainRow().isEmpty()) rows.add(mainRow());
        return rows;
    }

    private void navigate(int key) {
        if (moving) {
            moveTile(key);
            return;
        }
        List<List<? extends View>> rows = rows();
        View focus = getCurrentFocus();
        int row = 0;
        while (row < rows.size() && !rows.get(row).contains(focus)) row++;
        if (row == rows.size()) {
            select(selected);
            return;
        }
        int column = rows.get(row).indexOf(focus);
        if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_RIGHT) {
            column += key == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : -1;
            if (column >= 0 && column < rows.get(row).size()) focusOn(rows.get(row).get(column));
            return;
        }
        int next = row + (key == KeyEvent.KEYCODE_DPAD_DOWN ? 1 : -1);
        if (next < 0 || next >= rows.size()) return;
        focusOn(nearest(rows.get(next), focus));
    }

    /** The view in a row closest horizontally, as seen on screen. */
    private static View nearest(List<? extends View> row, View from) {
        View best = row.get(0);
        int target = centreX(from);
        for (View view : row) {
            if (Math.abs(centreX(view) - target) < Math.abs(centreX(best) - target)) best = view;
        }
        return best;
    }

    private static int centreX(View view) {
        int[] at = new int[2];
        view.getLocationOnScreen(at);
        return at[0] + view.getWidth() / 2;
    }

    private void moveTile(int key) {
        List<TileView> group = tiles.contains(movingTile) ? tiles : folderTiles;
        int from = group.indexOf(movingTile);
        int column = from % COLUMNS;
        int target = from;
        if (key == KeyEvent.KEYCODE_DPAD_LEFT && column > 0) target--;
        if (key == KeyEvent.KEYCODE_DPAD_RIGHT && column < COLUMNS - 1) target++;
        if (key == KeyEvent.KEYCODE_DPAD_UP && from >= COLUMNS) target -= COLUMNS;
        if (key == KeyEvent.KEYCODE_DPAD_DOWN && from / COLUMNS < (group.size() - 1) / COLUMNS) {
            target = Math.min(from + COLUMNS, group.size() - 1);
        }
        if (target >= group.size() || target == from) return;
        group.add(target, group.remove(from));
        for (int i = 0; i < group.size(); i++) place(group, i, true);
        focusOn(movingTile);
    }

    private void stopMoving() {
        if (!moving) return;
        moving = false;
        movingTile.setMoving(false);
        movingTile = null;
        List<String> main = new ArrayList<>();
        List<AppEntry> order = new ArrayList<>();
        for (TileView tile : tiles) {
            main.add(tile.app.pkg);
            order.add(tile.app);
        }
        for (TileView tile : folderTiles) order.add(tile.app);
        apps = order;
        AppEntry.saveDock(this, main);
        AppEntry.saveOrder(this, order);
        if (folderTile != null) {
            folderTile.setArt(folderArt(order.subList(tiles.size(), order.size())));
        }
    }

    private int px(float value) {
        return Math.round(value * dp);
    }
}
