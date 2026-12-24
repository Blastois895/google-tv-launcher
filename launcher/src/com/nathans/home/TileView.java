package com.nathans.home;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

/** App tile that lifts and shows its name while focused. */
final class TileView extends FrameLayout {
    static final float FOCUS_SCALE = 1.12f;
    /** Corner radius in dp. */
    static final int RADIUS = 18;

    final String name;
    /** The app this tile opens, or null for the folder. */
    final AppEntry app;
    private final ImageView image;
    private final FrameLayout card;
    private final View ring;
    private final TextView label;
    private final float dp;

    TileView(Context context, String name, AppEntry app, int cardW, int cardH) {
        super(context);
        this.name = name;
        this.app = app;
        dp = getResources().getDisplayMetrics().density;
        setClipChildren(false);
        setClipToPadding(false);
        setFocusable(true);
        setClickable(true);
        setLongClickable(true);
        setContentDescription(name);

        final float radius = RADIUS * dp;
        card = new FrameLayout(context);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
                outline.setAlpha(0f); // a shadow would show through the glass
            }
        });
        card.setClipToOutline(true);
        image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.FIT_XY);
        if (app != null) image.setImageBitmap(app.art);
        card.addView(image, new LayoutParams(-1, -1));

        ring = new View(context);
        GradientDrawable stroke = new GradientDrawable();
        stroke.setCornerRadius(radius);
        stroke.setStroke(Math.round(2 * dp), 0xF2FFFFFF);
        ring.setBackground(stroke);
        ring.setAlpha(0f);
        card.addView(ring, new LayoutParams(-1, -1));
        addView(card, new LayoutParams(cardW, cardH));

        label = new TextView(context);
        label.setText(name);
        label.setTextColor(0xFFFFFFFF);
        label.setTextSize(12);
        label.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        label.setGravity(Gravity.CENTER);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setAlpha(0f);
        LayoutParams lp = new LayoutParams(cardW, -2);
        lp.topMargin = cardH + Math.round(8 * dp);
        addView(label, lp);
    }

    @Override
    protected void onFocusChanged(boolean focused, int direction, android.graphics.Rect previous) {
        super.onFocusChanged(focused, direction, previous);
        float scale = focused ? FOCUS_SCALE : 1f;
        card.animate().scaleX(scale).scaleY(scale).translationZ(focused ? 16 * dp : 0)
                .setDuration(180).setInterpolator(new DecelerateInterpolator()).start();
        ring.animate().alpha(focused ? 1f : 0f).setDuration(180).start();
        label.animate().alpha(focused ? 1f : 0f).setDuration(180).start();
        setTranslationZ(focused ? 1 : 0); // draw above neighbours
    }

    void setArt(Bitmap art) {
        image.setImageBitmap(art);
    }

    void setMoving(boolean moving) {
        label.setText(moving ? "◀  Move  ▶" : name);
        card.setAlpha(moving ? 0.85f : 1f);
    }
}
