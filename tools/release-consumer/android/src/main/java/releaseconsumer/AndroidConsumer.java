package releaseconsumer;

import android.app.Activity;
import android.view.View;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.android.UiAndroidTextInputAdapter;
import com.lzt841.gdxui.android.UiAndroidWindow;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import com.lzt841.gdxui.svg.android.AndroidSvgVectorDocument;

/** Compile-only consumer; verification does not require an emulator or GL context. */
public final class AndroidConsumer {
    private AndroidConsumer() { }

    public static UiAndroidWindow install(Activity activity, View glSurface, UiContext ui) {
        UiFreeType.installDefault();
        CommonMarkBackend.installDefault();
        ui.setTextInputAdapter(new UiAndroidTextInputAdapter(activity, glSurface));
        return new UiAndroidWindow(activity, glSurface, ui).install();
    }

    public static SvgVectorDocument svg(String source) {
        return new AndroidSvgVectorDocument(source);
    }
}
