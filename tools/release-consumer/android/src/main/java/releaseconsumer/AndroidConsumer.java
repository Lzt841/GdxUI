package releaseconsumer;

import android.app.Activity;
import android.view.View;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.android.UiAndroidTextInputAdapter;
import com.lzt841.gdxui.android.UiAndroidBackHandler;
import com.lzt841.gdxui.android.UiAndroidWindow;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import com.lzt841.gdxui.svg.android.AndroidSvgVectorDocument;
import com.lzt841.gdxui.layout.UiButtonBar;
import com.lzt841.gdxui.layout.UiDockLayout;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiCalendar;
import com.lzt841.gdxui.widget.UiDateRangePicker;
import com.lzt841.gdxui.widget.UiDateTime;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiMultiSelect;
import com.lzt841.gdxui.widget.UiPasswordField;
import com.lzt841.gdxui.widget.UiSearchField;
import com.lzt841.gdxui.widget.UiVirtualGrid;
import java.util.Collections;
import java.util.concurrent.Executor;

/** Compile-only consumer; verification does not require an emulator or GL context. */
public final class AndroidConsumer {
    private AndroidConsumer() { }

    public static UiAndroidWindow install(Activity activity, View glSurface, UiContext ui) {
        UiFreeType.installDefault();
        CommonMarkBackend.installDefault();
        ui.setTextInputAdapter(new UiAndroidTextInputAdapter(activity, glSurface));
        return new UiAndroidWindow(activity, glSurface, ui).install();
    }

    /** Compile the published Android system-back adapter API. */
    public static UiAndroidBackHandler installBackHandler(Activity activity) {
        return new UiAndroidBackHandler(activity).install();
    }

    public static SvgVectorDocument svg(String source) {
        return new AndroidSvgVectorDocument(source);
    }

    /** Core APIs arrive transitively through the Android publication. */
    public static Actor[] additions120(UiContext ui) {
        UiDateTime day = new UiDateTime(2026, 12, 7, 0, 0);
        return new Actor[] {
            new UiSearchField(ui, "Search").text("portable"),
            new UiPasswordField(ui, "Password").revealed(false),
            new UiMultiSelect(ui, new UiMultiSelect.Option("core", "Core")).selectedKeys("core"),
            new UiCalendar(ui, day).firstDayOfWeek(0),
            new UiDateRangePicker(ui).value(day, day.plusDays(1)),
            new UiVirtualGrid<String>(ui, 80, () -> new UiButton(ui, ""),
                (actor, value) -> ((UiButton)actor).setText(value))
                .items(Collections.singletonList("Card")).autoColumns(120),
            new UiButtonBar(ui).add(new UiButton(ui, "Confirm")).equalWidth(true),
            new UiDockLayout(ui).add(new UiButton(ui, "Body"), UiDockLayout.Edge.FILL)
        };
    }

    /** The host adapter and executor define device file access and permission policy. */
    public static UiFilePicker asynchronousFiles(UiContext ui, UiFileSystemAdapter adapter, Executor executor) {
        return new UiFilePicker(ui, adapter).readExecutor(executor::execute);
    }
}
