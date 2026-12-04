package releaseconsumer;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.ios.UiIosTextInputAdapter;
import org.robovm.apple.uikit.UITextView;

/** Compile-only consumer; does not launch RoboVM or instantiate UIKit objects. */
public final class IosConsumer {
    private IosConsumer() { }

    public static UiIosTextInputAdapter install(IOSApplication application, UiContext ui) {
        UiIosTextInputAdapter adapter = new UiIosTextInputAdapter(application, ui);
        ui.setTextInputAdapter(adapter);
        return adapter;
    }

    public static UITextView nativeEditor(UiIosTextInputAdapter adapter) {
        return adapter.getInputView();
    }
}
