# Desktop windows

`UiWindows.open(...)` uses an optional backend `UiWindowHost` to create a true top-level operating-system window. When no host is available, the same content factory is shown in a modal dialog. `UiDesktop` remains a separate option for applications that intentionally want MDI panels inside one stage.

## Borderless LWJGL3 window

Add the optional module alongside `:ui` and configure the backend window without decorations before creating `Lwjgl3Application`:

```gradle
    implementation 'com.github.Lzt841.GdxUI:ui:v1.0.0'
    implementation 'com.github.Lzt841.GdxUI:ui-lwjgl3:v1.0.0'
```

```java
Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
config.setDecorated(false);
new Lwjgl3Application(new MyApplication(), config);
```

Add the title bar to the stage and let the remaining content fill below it:

```java
UiLwjgl3WindowAdapter nativeWindow = new UiLwjgl3WindowAdapter().minimumSize(680, 540);
Table root = new Table();
root.setFillParent(true);
root.add(new UiNativeTitleBar(ui, "My application", nativeWindow))
    .height(UiNativeTitleBar.HEIGHT).growX();
root.row();
root.add(content).grow();
stage.addActor(root);

// Keep this actor above the content. Its transparent center passes input through.
UiNativeResizeBorder border = new UiNativeResizeBorder(ui, nativeWindow);
root.addActor(border);
border.setBounds(0, 0, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
// In resize(width, height), update the viewport and border bounds together.
```

The native adapter binds to the LWJGL3 window whose graphics context is current when it is constructed. Create it during the application `build` callback. Other backends can implement `UiNativeWindowAdapter` or omit this title bar.

## Independent native windows

In the LWJGL3 launcher, keep a host bound to the running application and open content with a factory. Each child gets its own stage, UI context and GL-backed resources; actors are created for that child rather than shared with the main stage.

```java
UiWindowHost windows = new UiLwjgl3WindowHost((Lwjgl3Application) Gdx.app);
UiWindowHandle inspector = UiWindows.open(ui, windows, "Inspector", 520, 420,
    childUi -> new InspectorPanel(childUi));
```

The host creates undecorated top-level windows and renders its own title bar, minimize/maximize/close buttons, corner grip and transparent six-logical-pixel resize border. All four edges and four corners use the bound GLFW window's screen pointer and its initial rectangle; resizing a left/top edge preserves the opposite edge, including at the minimum size. The host sets a minimum child-window size of 480×320. The gallery main window uses 680×540. Maximize disables the border, and focus loss cancels child-window gestures. Custom hosts should match `minimumSize(...)` to their backend's configured window limits.

Use `handle.isNative()` to distinguish the modal fallback when platform-specific behavior matters. On Android, iOS, Web or a backend without a `UiWindowHost`, `UiWindows.open` presents the content in a keyboard-focus managed modal. The fluent `initialVisible(false)` option creates hidden native windows for framebuffer verification without showing them; normal windows are visible by default.

These are real GLFW windows, but the self-rendered chrome does not implement every operating-system shell feature. In particular it does not provide a Windows Snap Layout flyout, native title-bar accessibility or platform-native touch resize gestures. The gallery's desktop implementation is the verified target; macOS/Linux window-manager interactions require separate device testing.

## In-app multi-window surface

`UiDesktop` is a full-stage container. Open multiple windows by adding different content actors:

```java
UiDesktop desktop = new UiDesktop(ui);
desktop.setFillParent(true);
stage.addActor(desktop);

desktop.openWindow("Inspector", inspectorContent, 24, 80, 310, 420);
desktop.openWindow("Preview", previewContent, 360, 120, 520, 360);
```

The desktop handles z-order, activation, title-bar dragging, lower-right resizing, close callbacks, collapse to the title bar, and maximize/restore to the desktop bounds. This is an in-app MDI surface; it does not provide window taskbar entries, operating-system snapping, multiple GL contexts, or independent native-window lifecycle management. Maximize is constrained to the `UiDesktop` actor, so make that actor fill its stage for a desktop-like work area.

The LWJGL3 showcase opens two independent system windows with **Ctrl+M** and closes them with the same shortcut. The separate `UiDesktop` API still supports in-app stacking, drag, resize, collapse and maximize when an application needs it.
