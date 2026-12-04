package com.lzt841.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.iosrobovm.IOSScreenBounds;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.ios.UiIosTextInputAdapter;
import org.robovm.apple.coregraphics.CGRect;
import org.robovm.apple.foundation.NSAutoreleasePool;
import org.robovm.apple.uikit.UIApplication;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.backends.iosrobovm.IOSApplicationConfiguration;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.ui.Main;

/** Launches the iOS (RoboVM) application. */
public class IOSLauncher extends IOSApplication.Delegate {
    @Override
    protected IOSApplication createApplication() {
        IOSApplicationConfiguration configuration = new IOSApplicationConfiguration();
        configuration.statusBarVisible = true;
        configuration.hideHomeIndicator = false;
        configuration.hdpiMode = com.badlogic.gdx.graphics.glutils.HdpiMode.Logical;
        UiFreeType.installDefault();
        return new IOSApplication(new Main() {
            private UiIosTextInputAdapter inputBridge;
            @Override protected UiContext createContext() {
                UiContext context = super.createContext();
                inputBridge = new UiIosTextInputAdapter((IOSApplication)Gdx.app, context);
                context.setTextInputAdapter(inputBridge);
                // iOS's logical graphics coordinates use UIKit points by
                // default, retaining 44-point controls on Retina devices.
                return context;
            }
            @Override public void render() {
                inputBridge.updateWindow();
                super.render();
            }
        }, configuration) {
            @Override public IOSScreenBounds getScreenBounds() {
                // The upstream computeBounds method caches its own result
                // before our edge-to-edge adjustment. Always return the
                // adjusted bounds to callers rather than that private cache.
                return computeBounds();
            }
            @Override protected IOSScreenBounds computeBounds() {
                IOSScreenBounds previous = super.computeBounds();
                CGRect window = getUIWindow().getBounds();
                double scale = previous.backBufferWidth / (double)Math.max(1, previous.width);
                // Draw the application background behind the status bar. The
                // shared Stage safe area keeps interactive content unobscured.
                return new IOSScreenBounds(0, 0, (int)Math.round(window.getWidth()), (int)Math.round(window.getHeight()),
                    (int)Math.round(window.getWidth() * scale), (int)Math.round(window.getHeight() * scale));
            }
        };
    }

    public static void main(String[] argv) {
        NSAutoreleasePool pool = new NSAutoreleasePool();
        UIApplication.main(argv, null, IOSLauncher.class);
        pool.close();
    }
}
