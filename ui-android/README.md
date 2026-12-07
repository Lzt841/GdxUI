# Android system back

Create `UiAndroidBackHandler` after the libGDX application has initialized its input processor, usually from the render thread after `UiApplication.create()`:

```java
private UiAndroidBackHandler backHandler;

// Once the UiApplication and UiStage have been created:
backHandler = new UiAndroidBackHandler(activity).install();
```

`UiStage` receives Android back as `Input.Keys.BACK`. Its `back()` method closes the highest-priority active UI operation, such as a menu, dialog, or native text editor, before calling the application's `stage.onBack(...)` action. Android 13+ predictive back enters the input processor from the Android UI thread; the handler moves it to the render thread before calling the existing input chain. If that chain leaves the event unhandled, `UiAndroidBackHandler` calls `Activity.onBackPressed()` on Android's UI thread. Use `.fallback(Runnable)` to supply an app-specific final action.

The handler preserves and restores the existing libGDX input processor and BACK catch setting. libGDX 1.14 routes Android 13 and later predictive back through that input processor, so the same ordering works for predictive gestures and older hardware back keys. Call `dispose()` with the host application's lifecycle, before disposing its stage or replacing the input processor.
