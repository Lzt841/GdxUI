package com.lzt841.gdxui.android;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.FrameLayout;

/** Small native host; all text edits in the tests use a real Android InputConnection. */
public final class UiAndroidInputTestActivity extends Activity {
    View surface;
    volatile int backCalls;
    @Override public void onBackPressed() { backCalls++; }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        FrameLayout root = new FrameLayout(this);
        surface = new View(this);
        root.addView(surface, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }
}
