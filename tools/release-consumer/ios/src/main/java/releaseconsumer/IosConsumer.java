package releaseconsumer;

import com.badlogic.gdx.backends.iosrobovm.IOSApplication;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.ios.UiIosTextInputAdapter;
import com.lzt841.gdxui.layout.UiConstrainedBox;
import com.lzt841.gdxui.layout.UiResponsiveLayout;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.UiCalendar;
import com.lzt841.gdxui.widget.UiDateRangePicker;
import com.lzt841.gdxui.widget.UiDateTime;
import com.lzt841.gdxui.widget.UiFilePicker;
import com.lzt841.gdxui.widget.UiPasswordField;
import com.lzt841.gdxui.widget.UiSearchField;
import com.lzt841.gdxui.widget.UiVirtualList;
import java.util.Collections;
import java.util.concurrent.Executor;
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

    /** Core APIs arrive transitively through ui-ios; these calls never instantiate UIKit during verification. */
    public static Actor[] additions120(UiContext ui) {
        UiDateTime day = new UiDateTime(2026, 12, 7, 0, 0);
        return new Actor[] {
            new UiSearchField(ui, "Search").text("portable"),
            new UiPasswordField(ui, "Password").revealed(false),
            new UiCalendar(ui, day).firstDayOfWeek(0),
            new UiDateRangePicker(ui).value(day, day.plusDays(1)),
            new UiVirtualList<String>(ui, 36, () -> new UiButton(ui, ""),
                (actor, value) -> ((UiButton)actor).setText(value)).items(Collections.singletonList("Row")),
            new UiConstrainedBox(ui, new UiButton(ui, "Bounded")).maxSize(400, 240),
            new UiResponsiveLayout(ui).add("compact", 0, new UiButton(ui, "Compact"))
                .add("wide", 640, new UiButton(ui, "Wide"))
        };
    }

    public static UiFilePicker asynchronousFiles(UiContext ui, UiFileSystemAdapter adapter, Executor executor) {
        return new UiFilePicker(ui, adapter).readExecutor(executor::execute);
    }
}
