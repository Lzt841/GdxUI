package com.lzt841.gdxui.lwjgl3;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Graphics;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Window;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowConfiguration;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3WindowListener;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiWindowContentFactory;
import com.lzt841.gdxui.UiWindowHandle;
import com.lzt841.gdxui.UiWindowHost;
import com.lzt841.gdxui.widget.UiNativeResizeBorder;
import com.lzt841.gdxui.widget.UiNativeResizeGrip;
import com.lzt841.gdxui.widget.UiNativeTitleBar;

/**
 * Creates independent LWJGL3 operating-system windows with self-rendered,
 * undecorated chrome. Each window owns its own Scene2D stage and UiContext.
 */
public final class UiLwjgl3WindowHost implements UiWindowHost, Disposable {
    private final Lwjgl3Application application;
    private final Array<NativeHandle> windows = new Array<NativeHandle>();
    private boolean disposed;
    private boolean initialVisible = true;

    public UiLwjgl3WindowHost(Lwjgl3Application application) {
        if (application == null) throw new IllegalArgumentException("Lwjgl3Application is required");
        this.application = application;
    }

    /** Controls whether subsequently created system windows are shown immediately. */
    public UiLwjgl3WindowHost initialVisible(boolean visible) {
        initialVisible = visible;
        return this;
    }

    @Override public boolean isAvailable() { return !disposed; }

    @Override public UiWindowHandle openWindow(String title, int width, int height, UiWindowContentFactory contentFactory) {
        if (!isAvailable() || contentFactory == null) return null;
        final NativeHandle handle = new NativeHandle(this);
        final WindowApplication windowApplication = new WindowApplication(handle, title, contentFactory);
        Lwjgl3WindowConfiguration configuration = new Lwjgl3WindowConfiguration();
        configuration.setTitle(title == null ? "GdxUI" : title);
        configuration.setWindowedMode(Math.max(480, width), Math.max(320, height));
        configuration.setWindowSizeLimits(480, 320, -1, -1);
        configuration.setDecorated(false);
        // GLFW still owns the system window. Scene2D's edge border forwards
        // pointer resizing because undecorated GLFW windows have no OS frame.
        configuration.setResizable(true);
        configuration.setInitialVisible(initialVisible);
        configuration.setWindowListener(new Lwjgl3WindowListener() {
            @Override public void created(Lwjgl3Window window) { handle.window = window; }
            @Override public void iconified(boolean iconified) { }
            @Override public void maximized(boolean maximized) { }
            @Override public void focusLost() { windowApplication.cancelInteraction(); }
            @Override public void focusGained() { }
            @Override public boolean closeRequested() { handle.open = false; return true; }
            @Override public void filesDropped(String[] files) { }
            @Override public void refreshRequested() { }
        });
        windows.add(handle);
        handle.window = application.newWindow(windowApplication, configuration);
        handle.open = handle.window != null;
        if (!handle.open) windows.removeValue(handle, true);
        return handle.open ? handle : null;
    }

    private void forget(NativeHandle handle) { windows.removeValue(handle, true); }

    @Override public void dispose() {
        if (disposed) return;
        disposed = true;
        Array<NativeHandle> copy = new Array<NativeHandle>(windows);
        for (NativeHandle handle : copy) handle.close();
        windows.clear();
    }

    private static final class NativeHandle implements UiWindowHandle {
        private final UiLwjgl3WindowHost host;
        private Lwjgl3Window window;
        private boolean open;
        NativeHandle(UiLwjgl3WindowHost host) { this.host = host; }
        @Override public boolean isOpen() { return open && window != null; }
        @Override public boolean isNative() { return true; }
        @Override public void close() {
            if (!open) return;
            open = false;
            if (window != null) window.closeWindow();
            host.forget(this);
        }
    }

    private final class WindowApplication extends ApplicationAdapter {
        private final NativeHandle handle;
        private final String title;
        private final UiWindowContentFactory contentFactory;
        private UiContext ui;
        private UiStage stage;
        private UiLwjgl3WindowAdapter nativeWindow;
        private InputProcessor previousInput;
        private Table root;
        private Actor windowContent;
        private Container<Actor> contentViewport;
        private UiNativeTitleBar titleBar;
        private UiNativeResizeGrip resizeGrip;
        private UiNativeResizeBorder resizeBorder;

        WindowApplication(NativeHandle handle, String title, UiWindowContentFactory contentFactory) {
            this.handle = handle;
            this.title = title == null ? "GdxUI" : title;
            this.contentFactory = contentFactory;
        }

        @Override public void create() {
            ui = new UiContext();
            ui.setTextInputAdapter(new UiLwjgl3TextInputAdapter());
            stage = new UiStage(ui);
            previousInput = Gdx.input.getInputProcessor();
            Gdx.input.setInputProcessor(stage);
            Lwjgl3Window current = Gdx.graphics instanceof Lwjgl3Graphics
                ? ((Lwjgl3Graphics)Gdx.graphics).getWindow() : handle.window;
            if (current != null) handle.window = current;
            nativeWindow = new UiLwjgl3WindowAdapter(handle.window).minimumSize(480, 320);
            nativeWindow.rememberWindowedSize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

            windowContent = contentFactory.create(ui);
            // Window content factories often return application-root Tables
            // configured with fillParent. In a native window that would make
            // the child expand across the title bar and bypass its layout cell.
            // The host owns this actor's bounds so chrome always keeps its
            // reserved strip regardless of the content's preferred size.
            if (windowContent instanceof Table) ((Table)windowContent).setFillParent(false);
            contentViewport = new Container<Actor>(windowContent).clip().fill();
            root = new Table();
            root.setFillParent(true);
            root.setName("native-window-root");
            titleBar = new UiNativeTitleBar(ui, title, nativeWindow);
            root.add(titleBar).height(UiNativeTitleBar.HEIGHT).growX();
            root.row();
            root.add(contentViewport).grow().minSize(0);
            resizeGrip = new UiNativeResizeGrip(ui, nativeWindow);
            resizeGrip.setName("native-window-resize-grip");
            root.addActor(resizeGrip);
            resizeBorder = new UiNativeResizeBorder(ui, nativeWindow);
            root.addActor(resizeBorder);
            resizeBorder.captureInputOn(stage.getRoot());
            stage.addActor(root);
            positionChrome(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        }

        @Override public void render() {
            if (nativeWindow != null) nativeWindow.rememberWindowedSize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
            ui.fonts().update();
            ScreenUtils.clear(ui.theme().background);
            stage.act(Math.min(Gdx.graphics.getDeltaTime(), 1f / 15f));
            stage.draw();
        }

        @Override public void resize(int width, int height) {
            if (stage == null) return;
            if (nativeWindow != null) nativeWindow.rememberWindowedSize(width, height);
            stage.getViewport().update(width, height, true);
            ui.overlays().resize();
            positionChrome(width, height);
        }

        private void positionChrome(int width, int height) {
            float stageWidth = stage == null || stage.getWidth() <= 0 ? width : stage.getWidth();
            float stageHeight = stage == null || stage.getHeight() <= 0 ? height : stage.getHeight();
            if (root != null) {
                root.setBounds(0, 0, stageWidth, stageHeight);
                root.invalidateHierarchy();
                root.validate();
            }
            if (titleBar != null) titleBar.toFront();
            if (resizeGrip != null) {
                resizeGrip.setPosition(stageWidth - resizeGrip.getWidth(), 0);
                resizeGrip.toFront();
            }
            if (resizeBorder != null) {
                resizeBorder.setBounds(0, 0, stageWidth, stageHeight);
                resizeBorder.edgeSize(8);
                resizeBorder.toFront();
            }
            if (titleBar != null && Math.abs(titleBar.getHeight() - Math.min(stageHeight, UiNativeTitleBar.HEIGHT)) > .01f)
                throw new IllegalStateException("Native title bar lost its reserved height during window layout");
            if (titleBar != null && contentViewport != null
                && contentViewport.getY() + contentViewport.getHeight() > titleBar.getY() + .01f)
                throw new IllegalStateException("Native window content overlapped the title bar");
            if (resizeBorder != null && width > 0 && height > 0
                && (resizeBorder.hit(1, stageHeight * .5f, true) != resizeBorder
                    || resizeBorder.hit(stageWidth - 1, stageHeight * .5f, true) != resizeBorder
                    || resizeBorder.hit(stageWidth * .5f, stageHeight - 1, true) != resizeBorder
                    || resizeBorder.hit(stageWidth * .5f, 1, true) != resizeBorder))
                throw new IllegalStateException("Native resize hit edges were obscured by window content");
        }

        private void cancelInteraction() {
            if (stage != null) stage.cancelInteraction();
            if (nativeWindow != null) { nativeWindow.endDrag(); nativeWindow.endResize(); }
        }

        @Override public void pause() { cancelInteraction(); }

        @Override public void dispose() {
            if (stage != null) stage.dispose();
            if (ui != null) ui.dispose();
            if (Gdx.input != null) Gdx.input.setInputProcessor(previousInput);
            handle.open = false;
            forget(handle);
        }
    }
}
