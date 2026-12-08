package releaseconsumer;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.lzt841.editor.CodeEditor;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiEmojiRenderer;
import com.lzt841.gdxui.UiFileSystemAdapter;
import com.lzt841.gdxui.UiBackHandler;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiWindowHost;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.lwjgl3.UiLwjgl3WindowHost;
import com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend;
import com.lzt841.gdxui.svg.SvgRasterizer;
import com.lzt841.gdxui.svg.SvgVectorDocument;
import com.lzt841.gdxui.svg.batik.BatikSvgRasterizer;
import com.lzt841.gdxui.svg.batik.BatikSvgVectorDocument;
import com.lzt841.gdxui.widget.UiButton;
import com.lzt841.gdxui.widget.*;
import com.lzt841.gdxui.layout.*;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Align;
import java.util.Arrays;
import java.util.concurrent.Executor;

/** Compile-only consumer: these methods are never invoked by verification. */
public final class DesktopConsumer {
    private DesktopConsumer() { }

    public static UiButton button(UiContext ui) {
        return new UiButton(ui, "Confirm", UiButton.Variant.PRIMARY);
    }

    /** Compile the platform-neutral system-back contract from the published core JAR. */
    public static boolean systemBack(UiStage stage, UiBackHandler surface) {
        stage.onBack(surface::onBack);
        return stage.back();
    }

    /** Compile the new API against published artifacts, without project substitution. */
    public static Actor[] additions(UiContext ui) {
        UiTreeSelect select = new UiTreeSelect(ui, new UiTreeSelect.Node("core", "Core")).selectedKey("core");
        UiTransfer transfer = new UiTransfer(ui).items(new UiTransfer.Item("core", "Core")).targetKeys("core");
        return new Actor[]{
            new UiForm(ui).addItem(new UiFormItem(ui, "Name", new UiTextField(ui)).required(true)),
            new UiRangeSlider(ui, 0, 100, 1, 20, 80), new UiDropdown(ui, "Actions"), new UiDescriptions(ui).put("Version", "1.4.1"),
            new UiStatistic(ui, "Count", "12"), new UiResult(ui, UiResult.Status.SUCCESS, "Ready", "Published"),
            select, transfer, new UiFlexLayout(ui).add(new UiButton(ui, "Grow"), 1),
            new UiStackLayout(ui).add(new UiButton(ui, "Overlay"), Align.topRight),
            new UiAspectRatio(ui, new UiButton(ui, "Preview"), 16f / 9f)
        };
    }

    /** All sixteen widgets and fourteen layouts added in 1.2.0, from the published ui JAR. */
    public static Actor[] additions120(UiContext ui) {
        UiVirtualList<String> list = new UiVirtualList<String>(ui, 36,
            () -> new UiButton(ui, ""), (actor, value) -> ((UiButton)actor).setText(value))
            .items(Arrays.asList("First", "Second")).overscan(1);
        UiVirtualGrid<String> grid = new UiVirtualGrid<String>(ui, 96,
            () -> new UiCard(ui), (actor, value) -> ((UiCard)actor).title(value))
            .items(Arrays.asList("First", "Second")).autoColumns(160).overscan(1);
        UiCommandPalette palette = new UiCommandPalette(ui).commands(Arrays.asList(
            new UiCommandPalette.Command("open", "Open", () -> { }).group("File").keywords("load")))
            .query("open");
        UiDateTime start = new UiDateTime(2026, 12, 7, 0, 0), end = start.plusDays(2);
        return new Actor[] {
            new UiTagInput(ui, "Add tag").tags("ui", "rendering"),
            new UiCheckboxGroup(ui).addOption("core", "Core").setSelectedKeys("core"),
            new UiRadioGroup(ui).addOption("light", "Light").setSelectedKey("light"),
            new UiCard(ui, "Details").description("Retained content").body(new UiLabel(ui, "Ready", 13))
                .footer(new UiButton(ui, "Confirm").fontSize(13).contentPadding(8)),
            new UiCollapse(ui).addPane("details", "Details", new UiLabel(ui, "Content", 13), true),
            new UiSearchField(ui, "Search").text("components").onSearch(query -> { }),
            new UiAvatarGroup(ui).add(new UiAvatar(ui, "UI")).maxVisible(3).onOverflow(count -> { }),
            new UiStateView(ui, new UiLabel(ui, "Content", 13)).state(UiStateView.State.CONTENT).onRetry(() -> { }),
            new UiPasswordField(ui, "Password").text("compile-only").revealed(false),
            list,
            palette,
            new UiCascader(ui, new UiCascader.Node("ui", "UI", new UiCascader.Node("core", "Core")))
                .selectedKey("core"),
            new UiMultiSelect(ui, new UiMultiSelect.Option("core", "Core").keywords("ui"))
                .selectedKeys("core"),
            grid,
            new UiCalendar(ui, start).firstDayOfWeek(0).selectedRange(start, end),
            new UiDateRangePicker(ui).value(start, end).firstDayOfWeek(0),
            new UiBorderLayout(ui).top(new UiButton(ui, "Toolbar")).center(new UiLabel(ui, "Body", 13)),
            new UiGridLayout(ui, 2).add(new UiButton(ui, "Spanning"), 2),
            new UiMasonryLayout(ui).minColumnWidth(160).maxColumns(3).add(new UiCard(ui, "Card")),
            new UiAnchorLayout(ui).add(new UiButton(ui, "Corner"), 1, 1, 1, 1).pad(8),
            new UiConstrainedBox(ui, new UiLabel(ui, "Bounded", 13)).minSize(80, 24).maxSize(400, 240),
            new UiDeckLayout(ui).add("first", new UiLabel(ui, "First page", 13))
                .add("second", new UiLabel(ui, "Second page", 13)),
            new UiResponsiveLayout(ui).add("compact", 0, new UiLabel(ui, "Compact", 13))
                .add("wide", 640, new UiLabel(ui, "Wide", 13)),
            new UiUniformGrid(ui, 2).add(new UiButton(ui, "One")).add(new UiButton(ui, "Two")).fill(true),
            new UiButtonBar(ui).add(new UiButton(ui, "Cancel")).add(new UiButton(ui, "Confirm")).equalWidth(true),
            new UiRadialLayout(ui).add(new UiButton(ui, "Action")).radius(96).sweepAngle(180),
            new UiMultiSplitPane(ui, UiMultiSplitPane.Orientation.HORIZONTAL)
                .add(new UiLabel(ui, "Left", 13), 1).add(new UiLabel(ui, "Right", 13), 2).dividerSize(6),
            new UiWeightedGrid(ui, 2, 2).columnWeight(1, 2)
                .add(new UiButton(ui, "Spanning"), 0, 0, 2, 1).add(new UiButton(ui, "Cell"), 1, 1),
            new UiDockLayout(ui).add(new UiButton(ui, "Toolbar"), UiDockLayout.Edge.TOP)
                .add(new UiLabel(ui, "Body", 13), UiDockLayout.Edge.FILL),
            new UiScaleBox(ui, new UiButton(ui, "Preview")).contentSize(640, 360).mode(UiScaleBox.Mode.FIT)
        };
    }

    /** Application-owned CPU executor; directory snapshots and GL resources stay in their proper threads. */
    public static UiFilePicker asynchronousFiles(UiContext ui, UiFileSystemAdapter adapter, Executor executor) {
        UiFilePicker picker = new UiFilePicker(ui, adapter).readExecutor(executor::execute).extensions("java", "md");
        picker.refresh();
        picker.isLoading();
        return picker;
    }

    public static UiTreeView batchedTree(UiContext ui) {
        UiTreeView tree = new UiTreeView(ui);
        UiTreeView.Node root = new UiTreeView.Node("Root");
        tree.update(() -> {
            tree.add(root);
            root.add("First").add("Second");
            root.setExpanded(true);
        });
        tree.beginUpdate();
        try { root.add("Third"); } finally { tree.endUpdate(); }
        return tree;
    }

    public static UiEmojiRenderer.ResourceStats emojiResources(UiContext ui) {
        return ui.fonts().emoji().getResourceStats();
    }

    public static void installAdapters() {
        UiFreeType.installDefault();
        CommonMarkBackend.installDefault();
    }

    public static CodeEditor upstreamEditor(UiCodeEditor editor) {
        editor.setLanguageJava();
        return editor.getEditor();
    }

    public static UiWindowHost windows(Lwjgl3Application application) {
        return new UiLwjgl3WindowHost(application).initialVisible(false);
    }

    public static SvgVectorDocument svg(String source) {
        return new BatikSvgVectorDocument(source);
    }

    public static SvgRasterizer rasterizer() {
        return new BatikSvgRasterizer();
    }
}
