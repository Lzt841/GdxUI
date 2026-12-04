package com.lzt841.gdxui.android;

import android.content.Intent;
import android.os.Build;
import android.test.InstrumentationTestCase;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;

/** Native system-bar appearance, including flags changed by an IME/host window. */
@SuppressWarnings("deprecation")
public final class UiAndroidWindowTest extends InstrumentationTestCase {
    public void testLightAppearanceCanBeRestoredAfterExternalReset() {
        Intent intent = new Intent(getInstrumentation().getContext(), UiAndroidInputTestActivity.class)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        UiAndroidInputTestActivity activity = (UiAndroidInputTestActivity)getInstrumentation().startActivitySync(intent);
        try {
            getInstrumentation().runOnMainSync(() -> {
                UiAndroidWindow.applyAppearance(activity.getWindow(), activity.surface, false);
                WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(activity.getWindow(), activity.surface);
                controller.setAppearanceLightStatusBars(false);
                controller.setAppearanceLightNavigationBars(false);
                UiAndroidWindow.applyAppearance(activity.getWindow(), activity.surface, false);
                if (Build.VERSION.SDK_INT >= 23) assertTrue(controller.isAppearanceLightStatusBars());
                if (Build.VERSION.SDK_INT >= 26) assertTrue(controller.isAppearanceLightNavigationBars());
                UiAndroidWindow.applyAppearance(activity.getWindow(), activity.surface, true);
                if (Build.VERSION.SDK_INT >= 23) assertFalse(controller.isAppearanceLightStatusBars());
                if (Build.VERSION.SDK_INT >= 26) assertFalse(controller.isAppearanceLightNavigationBars());
            });
        } finally {
            getInstrumentation().runOnMainSync(activity::finish);
        }
    }
}
