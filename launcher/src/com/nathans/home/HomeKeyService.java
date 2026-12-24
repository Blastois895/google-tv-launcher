package com.nathans.home;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Keeps the Home button on this launcher while Google TV Home stays enabled, because the
 * Assistant shows its answers inside that app. Handles the Home key and nothing else, and
 * has no access to screen content (see res/xml/home_key.xml).
 */
public final class HomeKeyService extends AccessibilityService {
    private static final String GOOGLE_HOME =
            "com.google.android.apps.tv.launcherx.home.HomeActivity";

    @Override
    protected boolean onKeyEvent(KeyEvent event) {
        if (event.getKeyCode() != KeyEvent.KEYCODE_HOME) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) openHome();
        return true;
    }

    /** Fallback for when Google's home screen is opened some other way. */
    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        CharSequence screen = event.getClassName();
        if (screen != null && GOOGLE_HOME.contentEquals(screen)) openHome();
    }

    @Override
    public void onInterrupt() {
    }

    private void openHome() {
        startActivity(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setClass(this, HomeActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }
}