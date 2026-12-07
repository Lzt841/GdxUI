package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.gdxui.widget.UiPanel;

/** Per-application UI resources. Create and dispose on the render thread. */
public final class UiContext implements Disposable {
    private UiTheme theme;
    private final UiRenderer renderer;
    private final UiFonts fonts;
    private final UiMetrics metrics;
    private final UiLocalization localization = new UiLocalization();
    private UiStage stage;
    private UiOverlays overlays;
    private UiTextInputAdapter textInputAdapter = new GdxTextInputAdapter();
    private com.badlogic.gdx.Input.KeyboardHeightObserver keyboardHeightObserver;
    private int keyboardHeight;
    private UiWindowInsets windowInsets = UiWindowInsets.NONE;
    private boolean platformWindowInsets;
    private boolean reducedMotion;
    private boolean disposed;

    public UiContext() {
        this(UiTheme.light(), new UiFonts());
    }

    /** Transfers ownership of the font collection to this context. */
    public UiContext(UiTheme theme, UiFonts fonts) {
        if (theme == null || fonts == null) throw new IllegalArgumentException("Theme and fonts are required");
        this.theme = theme;
        this.fonts = fonts;
        renderer = new UiRenderer();
        // Reuse the already uploaded UI white pixel for a neutral, transient
        // emoji outline while the deferred colour atlas is being prepared.
        fonts.setEmojiPlaceholder(renderer.white());
        metrics = new UiMetrics(new UiMetrics.Listener() {
            @Override public void uiScaleChanged(float scale) {
                if (UiContext.this.stage != null) UiContext.this.stage.setUiScale(scale);
                requestRendering();
            }
            @Override public void fontScaleChanged(float scale) {
                UiContext.this.fonts.setScaleMultiplier(scale);
                invalidateLayouts();
                requestRendering();
            }
            @Override public void spacingChanged() {
                invalidateLayouts();
                requestRendering();
            }
        });
        localization.addListener(new Runnable() {
            @Override public void run() { invalidateLayouts(); requestRendering(); }
        });
    }

    void attach(UiStage stage) {
        if (this.stage != null) throw new IllegalStateException("A UiContext belongs to one UiStage");
        this.stage = stage;
        overlays = new UiOverlays(this);
        stage.setUiScale(metrics.getUiScale());
        if (Gdx.input != null) {
            keyboardHeightObserver = new com.badlogic.gdx.Input.KeyboardHeightObserver() {
                @Override public void onKeyboardHeightChanged(final int height) {
                    Runnable update = new Runnable() {
                        @Override public void run() {
                            if (disposed || platformWindowInsets) return;
                            setInsets(new UiWindowInsets(windowInsets.left, windowInsets.top,
                                windowInsets.right, windowInsets.bottom, height));
                        }
                    };
                    if (Gdx.app != null) Gdx.app.postRunnable(update); else update.run();
                }
            };
            try { Gdx.input.setKeyboardHeightObserver(keyboardHeightObserver); }
            catch (UnsupportedOperationException ignored) { keyboardHeightObserver = null; }
            catch (AbstractMethodError ignored) { keyboardHeightObserver = null; }
        }
    }

    public UiTheme theme() { return theme; }
    public UiRenderer renderer() { return renderer; }
    public UiFonts fonts() { return fonts; }
    public UiMetrics metrics() { return metrics; }
    public UiLocalization localization() { return localization; }
    public String tr(String key) { return localization.text(key); }
    public String tr(String key, Object... arguments) { return localization.text(key, arguments); }
    public void setLocale(java.util.Locale locale) { localization.setLocale(locale); }
    public void setLocale(String languageTag) { localization.setLocale(languageTag); }
    public UiStage stage() { return stage; }

    /**
     * Native hosts report only pixels overlapping the GL surface. An adjustResize
     * surface already ends above the keyboard and must report keyboardBottom=0.
     * Call on the rendering thread; explicit hosts supersede the fallback observer.
     */
    public void setWindowInsets(int left, int top, int right, int bottom, int keyboardBottom) {
        if (disposed) return;
        platformWindowInsets = true;
        setInsets(new UiWindowInsets(left, top, right, bottom, keyboardBottom));
    }

    public UiWindowInsets windowInsets() { return windowInsets; }
    /** Whether a native host reports geometry already relative to this rendering surface. */
    public boolean hasPlatformWindowInsets() { return platformWindowInsets; }

    /** Refreshes backend cutout/gesture insets when no native window host is installed. */
    void refreshPlatformInsets() {
        if (platformWindowInsets || Gdx.graphics == null) return;
        int left = Gdx.graphics.getSafeInsetLeft(), top = Gdx.graphics.getSafeInsetTop();
        int right = Gdx.graphics.getSafeInsetRight(), bottom = Gdx.graphics.getSafeInsetBottom();
        if (left == windowInsets.left && top == windowInsets.top && right == windowInsets.right
            && bottom == windowInsets.bottom && keyboardHeight == windowInsets.keyboardBottom) return;
        setInsets(new UiWindowInsets(left, top, right, bottom, keyboardHeight));
    }

    private void setInsets(UiWindowInsets value) {
        if (value.equals(windowInsets)) return;
        windowInsets = value;
        keyboardHeight = value.keyboardBottom;
        if (stage != null) stage.windowInsetsChanged();
        requestRendering();
    }

    /** Returns the adapter used by text fields and text areas for native IME input. */
    public UiTextInputAdapter textInputAdapter() { return textInputAdapter; }

    /**
     * Installs a platform text-input bridge. Pass {@code null} to disable the
     * native bridge and keep editing entirely in Scene2D key events.
     */
    public void setTextInputAdapter(UiTextInputAdapter adapter) {
        if (textInputAdapter == adapter) return;
        if (textInputAdapter != null) textInputAdapter.dispose();
        textInputAdapter = adapter;
    }

    /** Closes the active native editor when focus moves to another control. */
    void closeTextInput(boolean sendReturn, Object nextFocus) {
        if (textInputAdapter != null && !textInputAdapter.isOpenFor(nextFocus)) textInputAdapter.close(sendReturn);
    }

    public UiOverlays overlays() {
        if (overlays == null) throw new IllegalStateException("Create a UiStage before opening overlays");
        return overlays;
    }

    public void setTheme(UiTheme theme) {
        if (theme == null) throw new IllegalArgumentException("Theme is required");
        this.theme = theme;
        requestRendering();
    }

    public boolean isReducedMotion() { return reducedMotion; }
    public void setReducedMotion(boolean reducedMotion) {
        if (this.reducedMotion == reducedMotion) return;
        this.reducedMotion = reducedMotion;
        requestRendering();
    }
    public void requestRendering() { if (Gdx.graphics != null) Gdx.graphics.requestRendering(); }

    /**
     * Loads the current frame's incremental font budget and refreshes measured
     * layouts once if glyph metrics became available. Custom render loops should
     * call this before acting/drawing the stage, just as {@link UiApplication} does.
     *
     * @return the number of generated glyphs or loaded fallback pages
     */
    public int updateFonts() {
        int loaded = fonts.update();
        Group root = stage == null ? null : stage.getRoot();
        if (fonts.invalidateMeasuredLayouts(root) && root != null) invalidateLayouts(root, false);
        if (loaded > 0) requestRendering();
        return loaded;
    }

    /** Recomputes preferred sizes after a shared typography, spacing, or locale change. */
    private void invalidateLayouts() {
        if (stage != null) invalidateLayouts(stage.getRoot(), true);
    }

    private static void invalidateLayouts(Actor actor, boolean refreshMetrics) {
        if (refreshMetrics && actor instanceof UiPanel) ((UiPanel) actor).refreshMetrics();
        // This walk already visits every ancestor. Re-propagating from each leaf
        // would repeat work along the same paths in deeply nested UI trees.
        if (actor instanceof Layout) ((Layout) actor).invalidate();
        if (actor instanceof com.badlogic.gdx.scenes.scene2d.Group) {
            for (Actor child : ((Group) actor).getChildren()) invalidateLayouts(child, refreshMetrics);
        }
    }

    /** Keyboard overlap inside the current rendering surface, in logical screen pixels. */
    public int keyboardHeight() { return keyboardHeight; }

    @Override public void dispose() {
        if (disposed) return;
        closeTextInput(false, null);
        if (textInputAdapter != null) textInputAdapter.dispose();
        if (keyboardHeightObserver != null && Gdx.input != null) {
            try { Gdx.input.setKeyboardHeightObserver(null); }
            catch (UnsupportedOperationException ignored) { }
            catch (AbstractMethodError ignored) { }
            keyboardHeightObserver = null;
        }
        disposed = true;
        renderer.dispose();
        fonts.dispose();
    }
}
