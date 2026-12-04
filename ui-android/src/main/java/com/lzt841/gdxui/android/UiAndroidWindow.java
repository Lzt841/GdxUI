package com.lzt841.gdxui.android;

import android.app.Activity;
import android.graphics.Color;
import android.os.Build;
import android.os.Looper;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.gdxui.UiContext;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Android window chrome and keyboard geometry for a custom-rendered UiStage.
 *
 * <p>Construct on the render thread after creating the context, then call
 * {@link #install()}. The default is edge-to-edge content with transparent,
 * visible system bars. {@link #immersive(boolean)} optionally hides both bars.
 * The GL view keeps drawing its complete surface; the safe content root and
 * caret scrolling use insets measured <em>inside that actual surface</em>.
 * Consequently a platform that already resized the surface for the IME does
 * not have its keyboard height subtracted a second time.</p>
 *
 * <p>Call {@link #syncTheme()} from the application's render callback so system
 * icons follow the shared light/dark palette. This only posts Android work when
 * the theme changes. Call {@link #dispose()} before disposing the UiContext.</p>
 */
public final class UiAndroidWindow implements Disposable {
    private final Activity activity;
    private final View surface;
    private final UiContext ui;
    private final Application application;
    private final int[] surfaceLocation = new int[2];
    private final AtomicBoolean dispatchQueued = new AtomicBoolean();
    private volatile Snapshot pending;
    private volatile boolean disposed;
    private volatile boolean immersive;
    private volatile boolean desiredDark;
    private boolean installed;
    private int lastWindowWidth;
    private int unobscuredWindowHeight;
    private WindowInsetsCompat lastInsets;

    private final View.OnLayoutChangeListener layoutListener = new View.OnLayoutChangeListener() {
        @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                             int oldLeft, int oldTop, int oldRight, int oldBottom) {
            updateInsets(ViewCompat.getRootWindowInsets(surface));
        }
    };
    private final ViewTreeObserver.OnWindowFocusChangeListener focusListener =
        new ViewTreeObserver.OnWindowFocusChangeListener() {
            @Override public void onWindowFocusChanged(boolean hasFocus) {
                if (hasFocus && !disposed) {
                    applyChrome();
                    ViewCompat.requestApplyInsets(surface);
                }
            }
        };

    public UiAndroidWindow(Activity activity, View glSurface, UiContext ui) {
        if (activity == null || glSurface == null || ui == null)
            throw new IllegalArgumentException("Activity, GL surface and UiContext are required");
        this.activity = activity;
        surface = glSurface;
        this.ui = ui;
        application = Gdx.app;
        desiredDark = ui.theme().dark;
    }

    /** Installs once. Safe to call from the GL thread or the Android UI thread. */
    public UiAndroidWindow install() {
        onUiThread(new Runnable() {
            @Override public void run() {
                if (disposed || installed) return;
                installed = true;
                Window window = activity.getWindow();
                // Keep window pan out of the coordinate system used by the GL
                // caret and InputConnection. Insets, rather than a translation
                // of the entire activity, reveal the active editor.
                window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                WindowCompat.setDecorFitsSystemWindows(window, false);
                window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                    | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
                    | WindowManager.LayoutParams.FLAG_FULLSCREEN);
                window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
                window.setStatusBarColor(Color.TRANSPARENT);
                window.setNavigationBarColor(Color.TRANSPARENT);
                if (Build.VERSION.SDK_INT >= 28) {
                    WindowManager.LayoutParams attributes = window.getAttributes();
                    attributes.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                        ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                        : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
                    window.setAttributes(attributes);
                    window.setNavigationBarDividerColor(Color.TRANSPARENT);
                }
                if (Build.VERSION.SDK_INT >= 29) {
                    window.setStatusBarContrastEnforced(false);
                    window.setNavigationBarContrastEnforced(false);
                }
                surface.addOnLayoutChangeListener(layoutListener);
                surface.getViewTreeObserver().addOnWindowFocusChangeListener(focusListener);
                ViewCompat.setOnApplyWindowInsetsListener(surface, (view, insets) -> {
                    updateInsets(insets);
                    // IME/system windows can change icon appearance while the
                    // app retains focus. Reassert it after their inset update.
                    applyTheme();
                    // Do not consume: another application-owned overlay may
                    // also need system/IME geometry.
                    return insets;
                });
                ViewCompat.setWindowInsetsAnimationCallback(surface,
                    new WindowInsetsAnimationCompat.Callback(
                        WindowInsetsAnimationCompat.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
                        @Override public WindowInsetsCompat onProgress(WindowInsetsCompat insets,
                                List<WindowInsetsAnimationCompat> animations) {
                            updateInsets(insets);
                            return insets;
                        }

                        @Override public void onEnd(WindowInsetsAnimationCompat animation) {
                            updateInsets(ViewCompat.getRootWindowInsets(surface));
                            applyTheme();
                        }
                    });
                applyChrome();
                // Explicitly select the platform-insets path immediately, even
                // before the first real inset dispatch, to avoid a competing
                // backend KeyboardHeightObserver moving the content twice.
                publish(0, 0, 0, 0, 0);
                updateInsets(ViewCompat.getRootWindowInsets(surface));
                ViewCompat.requestApplyInsets(surface);
            }
        });
        return this;
    }

    /** Chooses hidden transient system bars or visible transparent bars. */
    public UiAndroidWindow immersive(boolean value) {
        if (immersive == value) return this;
        immersive = value;
        refresh();
        return this;
    }

    public boolean isImmersive() { return immersive; }

    /** Call from render; unchanged themes allocate and post nothing. */
    public void syncTheme() {
        boolean dark = ui.theme().dark;
        if (desiredDark == dark) return;
        desiredDark = dark;
        onUiThread(new Runnable() {
            @Override public void run() { if (installed && !disposed) applyTheme(); }
        });
    }

    /** Requests chrome and inset refresh, for example after a host reconfiguration. */
    public void refresh() {
        onUiThread(new Runnable() {
            @Override public void run() {
                if (!installed || disposed) return;
                applyChrome();
                updateInsets(ViewCompat.getRootWindowInsets(surface));
                ViewCompat.requestApplyInsets(surface);
            }
        });
    }

    private void applyChrome() {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(activity.getWindow(), surface);
        controller.setSystemBarsBehavior(WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
        if (immersive) controller.hide(WindowInsetsCompat.Type.systemBars());
        else controller.show(WindowInsetsCompat.Type.systemBars());
        applyTheme();
    }

    private void applyTheme() {
        // Window focus, IME windows and a host backend can replace appearance
        // flags without changing the GdxUI palette. Refresh must restore the
        // requested flags rather than trust a cache of our last write.
        applyAppearance(activity.getWindow(), surface, desiredDark);
    }

    static void applyAppearance(Window window, View surface, boolean dark) {
        WindowInsetsControllerCompat controller = WindowCompat.getInsetsController(window, surface);
        // Read the actual flags, retaining recovery after another window resets
        // them while avoiding repeated system writes on duplicate insets.
        if (Build.VERSION.SDK_INT >= 23 && controller.isAppearanceLightStatusBars() == dark)
            controller.setAppearanceLightStatusBars(!dark);
        if (Build.VERSION.SDK_INT >= 26 && controller.isAppearanceLightNavigationBars() == dark)
            controller.setAppearanceLightNavigationBars(!dark);
        // Android 5 cannot display dark status icons; Android 5-7 cannot
        // display dark navigation icons. A light canvas needs a small dark
        // scrim on those releases to keep system buttons readable.
        int status = Build.VERSION.SDK_INT < 23 && !dark ? 0x66000000 : Color.TRANSPARENT;
        int navigation = Build.VERSION.SDK_INT < 26 && !dark ? 0x99000000 : Color.TRANSPARENT;
        if (window.getStatusBarColor() != status) window.setStatusBarColor(status);
        if (window.getNavigationBarColor() != navigation) window.setNavigationBarColor(navigation);
    }

    private void updateInsets(WindowInsetsCompat insets) {
        if (disposed || !installed) return;
        if (insets != null) lastInsets = insets;
        else insets = lastInsets;
        if (insets == null || surface.getWidth() <= 0 || surface.getHeight() <= 0) return;

        View decor = activity.getWindow().getDecorView();
        int windowWidth = decor.getWidth();
        int windowHeight = decor.getHeight();
        if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Rect bounds = activity.getWindowManager().getCurrentWindowMetrics().getBounds();
            windowWidth = bounds.width();
            windowHeight = bounds.height();
        }
        if (windowWidth <= 0 || windowHeight <= 0) return;
        Insets keyboard = insets.getInsets(WindowInsetsCompat.Type.ime());
        // During a hide animation visibility may already be false while its
        // animated bottom inset is still nonzero. Keep following that geometry.
        boolean imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime()) || keyboard.bottom > 0;
        // On older adjustResize implementations the decor can report only the
        // resized height. Keep its most recent full height while the IME is
        // visible; a width change starts a new orientation/window baseline.
        if (windowWidth != lastWindowWidth || !imeVisible) unobscuredWindowHeight = windowHeight;
        else if (Build.VERSION.SDK_INT < 30) windowHeight = Math.max(windowHeight, unobscuredWindowHeight);
        lastWindowWidth = windowWidth;

        Insets safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
        surface.getLocationInWindow(surfaceLocation);
        int x = surfaceLocation[0], y = surfaceLocation[1];
        int width = surface.getWidth(), height = surface.getHeight();
        int left = clamp(safe.left - x, width);
        int top = clamp(safe.top - y, height);
        int right = clamp(x + width - (windowWidth - safe.right), width);
        int bottom = clamp(y + height - (windowHeight - safe.bottom), height);
        int imeBottom = imeVisible ? clamp(y + height - (windowHeight - keyboard.bottom), height) : 0;
        publish(left, top, right, bottom, imeBottom);
    }

    private static int clamp(int value, int maximum) { return Math.max(0, Math.min(maximum, value)); }

    private void publish(int left, int top, int right, int bottom, int ime) {
        Snapshot previous = pending;
        if (previous != null && previous.same(left, top, right, bottom, ime)) return;
        pending = new Snapshot(left, top, right, bottom, ime);
        queueDispatch();
    }

    private void queueDispatch() {
        if (application == null || disposed || !dispatchQueued.compareAndSet(false, true)) return;
        application.postRunnable(new Runnable() {
            @Override public void run() {
                Snapshot value = pending;
                dispatchQueued.set(false);
                if (disposed || value == null) return;
                ui.setWindowInsets(value.left, value.top, value.right, value.bottom, value.ime);
                if (pending != value) queueDispatch();
            }
        });
    }

    private void onUiThread(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) action.run();
        else activity.runOnUiThread(action);
    }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        onUiThread(new Runnable() {
            @Override public void run() {
                if (!installed) return;
                installed = false;
                surface.removeOnLayoutChangeListener(layoutListener);
                ViewTreeObserver observer = surface.getViewTreeObserver();
                if (observer.isAlive()) observer.removeOnWindowFocusChangeListener(focusListener);
                ViewCompat.setOnApplyWindowInsetsListener(surface, null);
                ViewCompat.setWindowInsetsAnimationCallback(surface, null);
                lastInsets = null;
                pending = null;
            }
        });
    }

    private static final class Snapshot {
        final int left, top, right, bottom, ime;
        Snapshot(int left, int top, int right, int bottom, int ime) {
            this.left = left; this.top = top; this.right = right; this.bottom = bottom; this.ime = ime;
        }
        boolean same(int left, int top, int right, int bottom, int ime) {
            return this.left == left && this.top == top && this.right == right && this.bottom == bottom && this.ime == ime;
        }
    }
}
