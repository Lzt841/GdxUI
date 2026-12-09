package com.lzt841.ui.demo;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Disposable;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiIcon;
import com.lzt841.gdxui.UiKeyboardCapture;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.chart.ChartType;
import com.lzt841.gdxui.chart.ChartView;
import com.lzt841.gdxui.data.UiDataTable;
import com.lzt841.gdxui.editor.UiCodeEditor;
import com.lzt841.gdxui.graph.UiCanvas;
import com.lzt841.gdxui.graph.UiFlowChart;
import com.lzt841.gdxui.graph.UiMindMap;
import com.lzt841.gdxui.graph.UiNodeGraph;
import com.lzt841.gdxui.graph.UiWorkflow;
import com.lzt841.gdxui.layout.UiSplitPane;
import com.lzt841.gdxui.layout.UiResponsiveGrid;
import com.lzt841.gdxui.layout.UiWrapLayout;
import com.lzt841.gdxui.layout.UiFlexLayout;
import com.lzt841.gdxui.layout.UiStackLayout;
import com.lzt841.gdxui.layout.UiAspectRatio;
import com.lzt841.gdxui.layout.UiBorderLayout;
import com.lzt841.gdxui.layout.UiGridLayout;
import com.lzt841.gdxui.layout.UiMasonryLayout;
import com.lzt841.gdxui.layout.UiAnchorLayout;
import com.lzt841.gdxui.layout.UiConstrainedBox;
import com.lzt841.gdxui.layout.UiDeckLayout;
import com.lzt841.gdxui.layout.UiResponsiveLayout;
import com.lzt841.gdxui.layout.UiUniformGrid;
import com.lzt841.gdxui.layout.UiButtonBar;
import com.lzt841.gdxui.layout.UiRadialLayout;
import com.lzt841.gdxui.layout.UiMultiSplitPane;
import com.lzt841.gdxui.layout.UiWeightedGrid;
import com.lzt841.gdxui.layout.UiDockLayout;
import com.lzt841.gdxui.layout.UiScaleBox;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.badlogic.gdx.utils.Align;
import com.lzt841.gdxui.widget.*;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.Consumer;

/** Interactive gallery, also serving as a real application architecture example. */
public final class ComponentGallery extends Table implements Disposable {
    private final UiContext ui;
    private final Table page = new Table();
    private Table currentBody;
    private final List<DemoCardSlot> componentSlots = new ArrayList<DemoCardSlot>();
    private Table spacingPreview;
    private UiTextField search;
    private UiSelect pageSelectorControl;
    private UiCodeEditor editor;
    private UiFilePicker.ReadExecutor fileReadExecutor;
    private UiFilePicker filePickerPreview;
    private String selectedPage = "Components", category = "All components", query = "";
    private String graphView = "Node graph";
    private String projectName = "My application", framework = "libGDX 1.14";
    private boolean checked = true, notifications = true;
    private float volume = 72;
    private boolean compact, singleColumn, phoneLayout, building;
    private boolean shellBuilt;
    private List<Demo> componentDemos;
    private final List<PreviewSlot> activePreviews = new ArrayList<PreviewSlot>();
    private UiScrollPane currentScroll;
    private final Vector2 previewPosition = new Vector2();
    private float lazyScrollX = Float.NaN, lazyScrollY = Float.NaN, lazyWidth = Float.NaN, lazyHeight = Float.NaN, lazyContentHeight = Float.NaN;
    private float lazyMaxY = Float.NaN;
    private boolean lazyScanRequested = true;
    private long previewBuildCount, codeFitBuildCount, ratingFormatCount;
    private static final int COMPONENT_CARD_BATCH_SIZE = 4;
    private final Map<String, Supplier<Actor>> extensionPages = new LinkedHashMap<String, Supplier<Actor>>();
    private final Deque<String> pageHistory = new ArrayDeque<String>();
    private boolean changingPage;

    /** Registers a platform-specific demo without adding platform libraries to the shared gallery. */
    public void registerPage(String title, Supplier<Actor> factory) {
        if (title == null || factory == null) throw new IllegalArgumentException("Page title and factory are required");
        extensionPages.put(title, factory);
        // Platform pages can be supplied by the application before the initial
        // shell is built, so they are included without rebuilding the expensive
        // first page a second time during startup.
        if (shellBuilt) buildShell();
    }

    /** Supplies the platform application's worker without adding thread APIs to shared gallery code. */
    public ComponentGallery fileReadExecutor(UiFilePicker.ReadExecutor executor) {
        fileReadExecutor = executor;
        if (filePickerPreview != null) filePickerPreview.readExecutor(executor);
        return this;
    }

    public ComponentGallery(UiContext ui) {
        this(ui, null);
    }

    /** Allows platform extensions to be registered before the first page is built. */
    public ComponentGallery(UiContext ui, Consumer<ComponentGallery> configure) {
        this.ui = ui;
        setName("component-gallery");
        // Desktop screenshot/QA runs can select a gallery page without injecting
        // pointer events. Normal applications leave this unset and start on the
        // Components page as before.
        String requestedPage = System.getProperty("gdxui.page");
        if (requestedPage != null && isPage(requestedPage)) selectedPage = normalizePage(requestedPage);
        String requestedQuery = System.getProperty("gdxui.query");
        if (requestedQuery != null) query = requestedQuery;
        String requestedGraphView = System.getProperty("gdxui.graph");
        if (requestedGraphView != null && isGraphView(requestedGraphView)) graphView = requestedGraphView;
        restorePreferences();
        if (configure != null) configure.accept(this);
        if (requestedPage != null && extensionPages.containsKey(requestedPage)) selectedPage = requestedPage;
        compact = ui.stage().getWidth() < 1030;
        singleColumn = ui.stage().getWidth() - (compact ? 0 : 224) < 780;
        buildShell();
        shellBuilt = true;
        ui.stage().shortcut(Input.Keys.K, true, () -> {
            ui.stage().setKeyboardFocus(search);
            search.selectAll();
        });
        ui.stage().shortcut(Input.Keys.N, true, this::newProject);
        ui.stage().shortcut(Input.Keys.S, true, this::saveCode);
    }

    private static boolean isPage(String value) {
        return "Overview".equals(value) || "Components".equals(value) || "Code editor".equals(value)
            || "Layouts".equals(value) || "Canvas & graphs".equals(value) || "Charts".equals(value)
            || "Theme studio".equals(value) || "Getting started".equals(value)
            || "CodeEditor".equals(value) || "CanvasGraphs".equals(value) || "ThemeStudio".equals(value)
            || "GettingStarted".equals(value);
    }

    private static String normalizePage(String value) {
        if ("CodeEditor".equals(value)) return "Code editor";
        if ("CanvasGraphs".equals(value)) return "Canvas & graphs";
        if ("ThemeStudio".equals(value)) return "Theme studio";
        if ("GettingStarted".equals(value)) return "Getting started";
        return value;
    }

    private static boolean isGraphView(String value) {
        return "Node graph".equals(value) || "Flowchart".equals(value) || "Workflow".equals(value)
            || "Mind map".equals(value) || "Free canvas".equals(value);
    }

    private void buildShell() {
        if (building) return;
        building = true;
        try {
            if (phoneLayout != phone() && componentDemos != null) {
                // These factories have explicit phone/desktop construction branches.
                // Compact navigation and column changes can reuse the same previews.
                for (Demo demo : componentDemos) { demo.card = null; demo.preview = null; }
                if (filePickerPreview != null) { filePickerPreview.close(); filePickerPreview = null; }
            }
            phoneLayout = phone();
            clearChildren();
            if (!compact) add(sidebar()).width(224).growY();
            Table workspace = new Table();
            workspace.add(toolbar()).height(phone() ? 112 : 65).growX(); workspace.row();
            workspace.add(page).grow().minSize(0); workspace.row();
            workspace.add(statusbar()).height(29).growX();
            add(workspace).grow().minSize(0);
            rebuildPage();
        } finally { building = false; }
    }

    private Table sidebar() {
        Table rail = new Table() {
            @Override public void draw(Batch batch, float parentAlpha) {
                ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().surfaceAlt, parentAlpha);
                ui.renderer().line(batch, getX() + getWidth() - 1, getY(), getX() + getWidth() - 1,
                    getY() + getHeight(), 1, ui.theme().border, parentAlpha);
                super.draw(batch, parentAlpha);
            }
        };
        rail.top().pad(20, 14, 16, 14);
        Table brand = new Table();
        brand.add(new BrandMark()).size(34).padRight(11);
        Table brandText = new Table();
        brandText.add(new UiLabel(ui, "GdxUI", 19).medium()).left().growX(); brandText.row();
        brandText.add(muted("Application toolkit", 10)).left();
        brand.add(brandText).growX();
        rail.add(brand).growX().pad(1, 7, 27, 0); rail.row();
        rail.add(sectionLabel("WORKSPACE")).left().padLeft(12).padBottom(9); rail.row();
        addNavigation(rail, "Overview", UiIcon.GRID, "01");
        addNavigation(rail, "Components", UiIcon.COMPONENTS, null);
        addNavigation(rail, "Code editor", UiIcon.CODE, null);
        addNavigation(rail, "Layouts", UiIcon.LAYOUT, null);
        addNavigation(rail, "Canvas & graphs", UiIcon.GRID, null);
        addNavigation(rail, "Charts", UiIcon.GRID, null);
        for (String title : extensionPages.keySet()) addNavigation(rail, title, UiIcon.FILE, null);
        rail.add(new UiSeparator(ui)).growX().pad(19, 8, 19, 8); rail.row();
        rail.add(sectionLabel("CUSTOMIZE")).left().padLeft(12).padBottom(9); rail.row();
        addNavigation(rail, "Theme studio", UiIcon.PALETTE, null);
        addNavigation(rail, "Getting started", UiIcon.FILE, null);
        rail.add().growY(); rail.row();
        UiPanel version = new UiPanel(ui).radius(9); version.pad(14);
        Table versionTitle = new Table();
        versionTitle.add(new IconWidget(UiIcon.COMPONENTS, true)).size(16).padRight(7);
        versionTitle.add(new UiLabel(ui, "Built for real apps", 12).medium()).growX().left();
        version.add(versionTitle).growX(); version.row();
        version.add(muted("Small details. Better experiences.", 10)).left().padTop(7); version.row();
        version.add(new UiBadge(ui, "v1.5.0", UiBadge.Tone.ACCENT)).left().padTop(12);
        rail.add(version).growX().padBottom(17); rail.row();
        Table profile = new Table();
        profile.add(new Avatar()).size(30).padRight(10);
        Table identity = new Table();
        identity.add(new UiLabel(ui, "Local workspace", 12).medium()).left().growX(); identity.row();
        identity.add(muted("All changes are yours", 10)).left();
        profile.add(identity).growX();
        UiButton settings = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.SETTINGS);
        settings.onClick(this::showPreferences); profile.add(settings).size(30);
        ui.overlays().tooltip(settings, "Workspace preferences");
        rail.add(profile).growX().padLeft(5);
        return rail;
    }

    private void addNavigation(Table rail, String title, UiIcon icon, String suffix) {
        NavigationItem item = new NavigationItem(title, icon, suffix);
        item.setName("nav-" + title.toLowerCase(Locale.ROOT).replace(' ', '-'));
        rail.add(item).growX().height(39).padBottom(4); rail.row();
    }

    private Table toolbar() {
        Table bar = new Table() {
            @Override public void draw(Batch batch, float parentAlpha) {
                ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().surface, parentAlpha);
                ui.renderer().line(batch, getX(), getY(), getX() + getWidth(), getY(), 1, ui.theme().border, parentAlpha);
                super.draw(batch, parentAlpha);
            }
        };
        bar.pad(phone() ? 10 : 0, phone() ? 16 : compact ? 22 : 32, phone() ? 10 : 0, phone() ? 16 : 25);
        if (phone()) {
            List<String> options = new ArrayList<String>();
            java.util.Collections.addAll(options, "Components", "Overview", "Code editor", "Layouts", "Canvas & graphs", "Charts", "Theme studio", "Getting started");
            options.addAll(extensionPages.keySet());
            pageSelectorControl = new UiSelect(ui, options.toArray(new String[0]));
            pageSelectorControl.setName("gallery-page-selector");
            pageSelectorControl.setSelected(selectedPage);
            pageSelectorControl.onChange(value -> { if (!value.equals(selectedPage)) showPage(value); });
            Table navigation = new Table();
            navigation.add(pageSelectorControl).growX().minWidth(0).height(44).padRight(10);
            navigation.add(new UiButton(ui, "", UiButton.Variant.GHOST).icon(ui.theme().dark ? UiIcon.SUN : UiIcon.MOON)
                .accessibleName("Toggle light / dark theme").onClick(this::toggleTheme)).size(44).padRight(3);
            navigation.add(preferencesButton()).size(44);
            bar.add(navigation).growX(); bar.row();
            search = new UiTextField(ui, "Search components...").icon(UiIcon.SEARCH);
            search.setName("global-search"); search.setText(query);
            search.onChange(value -> {
                query = value;
                if (changingPage) return;
                selectedPage = "Components";
                syncPageSelector("Components");
                rebuildPage();
            });
            bar.add(search).growX().minWidth(0).height(40).padTop(6);
            return bar;
        }
        if (compact) {
            String[] pageOptions = {"Components", "Overview", "Code editor", "Layouts", "Canvas & graphs", "Charts", "Theme studio", "Getting started"};
            if (!extensionPages.isEmpty()) {
                List<String> options = new ArrayList<String>();
                java.util.Collections.addAll(options, pageOptions);
                options.addAll(extensionPages.keySet());
                pageOptions = options.toArray(new String[0]);
            }
            pageSelectorControl = new UiSelect(ui, pageOptions);
            pageSelectorControl.setName("gallery-page-selector");
            pageSelectorControl.setSelected(selectedPage);
            pageSelectorControl.onChange(value -> { if (!value.equals(selectedPage)) showPage(value); });
            bar.add(pageSelectorControl).width(165);
        } else {
            bar.add(new IconWidget(UiIcon.FOLDER, false)).size(15).padRight(10);
            bar.add(muted("Workspace", 12)).padRight(12);
            bar.add(new IconWidget(UiIcon.CHEVRON_RIGHT, false)).size(12).padRight(12);
            bar.add(new UiLabel(ui, "Component library", 12).medium());
        }
        bar.add().growX();
        search = new UiTextField(ui, "Search components...").icon(UiIcon.SEARCH);
        search.setName("global-search"); search.setText(query);
        search.onChange(value -> {
            query = value;
            if (changingPage) return;
            selectedPage = "Components";
            syncPageSelector("Components");
            rebuildPage();
        });
        bar.add(search).width(compact ? 200 : 238).height(33).padRight(12);
        UiButton theme = new UiButton(ui, "", UiButton.Variant.GHOST).icon(ui.theme().dark ? UiIcon.SUN : UiIcon.MOON);
        theme.setName("theme-toggle");
        theme.onClick(() -> { toggleTheme(); theme.icon(ui.theme().dark ? UiIcon.SUN : UiIcon.MOON); });
        ui.overlays().tooltip(theme, "Toggle light / dark theme");
        bar.add(theme).size(33).padRight(5);
        bar.add(preferencesButton()).size(33).padRight(5);
        UiButton bell = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.BELL);
        bell.onClick(() -> ui.overlays().toast("You're all caught up.", UiOverlays.Tone.INFO));
        ui.overlays().tooltip(bell, "Notifications"); bar.add(bell).size(33);
        return bar;
    }

    public void showPage(String title) {
        if (title == null || title.trim().isEmpty()) throw new IllegalArgumentException("Page title is required");
        if (!title.equals(selectedPage)) {
            pageHistory.addLast(selectedPage);
            if (pageHistory.size() > 32) pageHistory.removeFirst();
        }
        displayPage(title);
    }

    /** Returns to the page shown immediately before the current page. */
    public boolean navigateBack() {
        if (pageHistory.isEmpty()) return false;
        displayPage(pageHistory.removeLast());
        return true;
    }

    private void displayPage(String title) {
        if (search != null && !search.getText().isEmpty()) {
            changingPage = true;
            try { search.setText(""); }
            finally { changingPage = false; }
        }
        selectedPage = title; query = "";
        syncPageSelector(title);
        rebuildPage();
    }

    private void syncPageSelector(String title) {
        if (pageSelectorControl != null && title != null && !title.equals(pageSelectorControl.getSelected()))
            pageSelectorControl.setSelected(title);
    }

    private void rebuildPage() {
        page.clearChildren();
        activePreviews.clear(); currentScroll = null; lazyScanRequested = true;
        lazyMaxY = Float.NaN;
        componentSlots.clear();
        if (ui.stage().getKeyboardFocus() != search) ui.stage().setKeyboardFocus(null);
        Table body = new Table(); body.top().left().pad(ui.metrics().margin(compact ? 25 : 32));
        currentBody = body;
        if ("Code editor".equals(selectedPage)) buildEditor(body);
        else if ("Theme studio".equals(selectedPage)) buildThemeStudio(body);
        else if ("Getting started".equals(selectedPage)) buildGettingStarted(body);
        else if ("Layouts".equals(selectedPage)) buildLayouts(body);
        else if ("Canvas & graphs".equals(selectedPage)) buildGraphStudio(body);
        else if ("Charts".equals(selectedPage)) buildChartsStudio(body);
        else if (extensionPages.containsKey(selectedPage)) {
            pageHeading(body, selectedPage, "Live vector geometry and cached document layout.", ui.tr("demo.platformBackend"));
            body.add(extensionPages.get(selectedPage).get()).growX().minWidth(0);
        }
        else buildComponents(body);
        currentScroll = new UiScrollPane(ui, body); currentScroll.setName("page-scroll");
        page.add(currentScroll).grow().minSize(0); invalidateHierarchy();
    }

    private void pageHeading(Table body, String title, String description, String badge) {
        Table heading = new Table(), titles = new Table(), titleRow = new Table();
        com.badlogic.gdx.scenes.scene2d.ui.Cell<UiLabel> titleCell = titleRow.add(new UiLabel(ui, title, phone() ? 24 : 28).medium().wrap(phone())).minWidth(0).left().padRight(12);
        if (phone()) titleCell.growX();
        if (badge != null && !phone()) titleRow.add(new UiBadge(ui, badge));
        titleRow.add().growX();
        titles.add(titleRow).growX().left(); titles.row();
        titles.add(muted(description, 13).wrap(true)).growX().left().padTop(7);
        heading.add(titles).growX().minWidth(0).left();
        UiButton create = new UiButton(ui, "New project", UiButton.Variant.PRIMARY).icon(UiIcon.PLUS);
        create.setName("create-project"); create.onClick(this::newProject);
        if (phone()) { heading.row(); heading.add(create).left().height(44).padTop(14); }
        else heading.add(create).padLeft(15).top().padTop(4);
        body.add(heading).growX().minWidth(0).padBottom(25); body.row();
    }

    private void buildComponents(Table body) {
        boolean overview = "Overview".equals(selectedPage);
        pageHeading(body, overview ? "Your next great app starts here." : "Components",
            overview ? "A considered foundation for building beautiful applications with libGDX."
                : "Thoughtfully crafted controls. Familiar interactions. Entirely yours.", "UI kit");
        Table filterRow = new Table();
        UiTabs filters = new UiTabs(ui, "All components", "Inputs", "Feedback", "Data display");
        filters.setSelected(category); filters.onChange(value -> { category = value; rebuildPage(); });
        filterRow.add(filters).growX().minWidth(0).left();
        if (!phone()) {
            filterRow.add().growX();
            filterRow.add(new IconWidget(UiIcon.GRID, false)).size(14).padRight(7); filterRow.add(muted("Live previews", 11));
        }
        body.add(filterRow).growX().padBottom(23); body.row();
        Table grid = new Table();
        int columns = singleColumn ? 1 : 2;
        String normalizedQuery = query.toLowerCase(Locale.ROOT);
        List<Demo> matches = new ArrayList<Demo>();
        for (Demo demo : componentDemos()) {
            if (!matches(demo, normalizedQuery)) continue;
            matches.add(demo);
        }
        // Reserve the complete scroll range without building every card's text
        // and controls. Existing cards stay at their actual catalog positions,
        // so their actions keep running and findActor can still discover them.
        for (int index = 0; index < matches.size(); index++) {
            DemoCardSlot slot = new DemoCardSlot(matches.get(index));
            componentSlots.add(slot);
            if (index < columns || slot.demo.card != null) slot.ensureCreated();
            int column = index % columns;
            grid.add(slot).growX().minWidth(0).uniformX().top().padBottom(20)
                .padRight(columns == 2 && column == 0 ? 10 : 0)
                .padLeft(columns == 2 && column == 1 ? 10 : 0);
            if ((index + 1) % columns == 0) grid.row();
        }
        if (matches.size() % columns != 0) grid.add().growX().minWidth(0).uniformX();
        // Keep a directly searched sample available to keyboard navigation and
        // programmatic inspection immediately, even when it is the only result.
        if (matches.size() == 1) matches.get(0).preview.ensureCreated();
        if (matches.isEmpty() && !query.isEmpty()) {
            UiPanel empty = new UiPanel(ui); empty.add(new UiLabel(ui, "No components found", 17).medium()).pad(25); empty.row();
            empty.add(muted("Try a different search or component category.", 13)).padBottom(25); grid.add(empty).growX();
        }
        body.add(grid).growX().minWidth(0); body.row();
        Table footer = new Table();
        footer.add(new IconWidget(UiIcon.INFO, false)).size(14).padRight(7);
        footer.add(muted("Every preview is interactive. Use Tab to explore with your keyboard.", 11).wrap(true)).growX().minWidth(0).left();
        body.add(footer).growX().padBottom(5);
    }

    private List<Demo> componentDemos() {
        if (componentDemos != null) return componentDemos;
        List<Demo> demos = new ArrayList<Demo>();
        demos.add(new Demo("Buttons", "Actions with just the right amount of emphasis.", "Inputs", UiIcon.COMMAND, this::buttonsDemo, "new UiButton(ui, \"Create\", PRIMARY)"));
        demos.add(new Demo("Numeric inputs", "Precise, bounded values that stay easy to adjust.", "Inputs", UiIcon.SLIDERS, this::numberDemo, "new UiNumberField(ui, 0, 100, 1, 42)"));
        demos.add(new Demo("Form validation", "Responsive field labels, required values and inline validation.", "Inputs", UiIcon.TYPE, this::formDemo, "new UiForm(ui).addItem(new UiFormItem(ui, label, field))"));
        demos.add(new Demo("Range slider", "Select both endpoints with touch, pointer or keyboard.", "Inputs", UiIcon.SLIDERS, this::rangeSliderDemo, "new UiRangeSlider(ui, 0, 100, 5, 20, 80)"));
        demos.add(new Demo("Action dropdown", "A standard button with the shared keyboard-ready action menu.", "Inputs", UiIcon.CHEVRON_DOWN, this::dropdownDemo, "new UiDropdown(ui, title, MenuItem.action(label, action))"));
        demos.add(new Demo("Segmented control", "Choose one view with a compact, keyboard-friendly switcher.", "Inputs", UiIcon.LAYOUT, this::segmentedDemo, "new UiSegmentedControl(ui, \"Day\", \"Week\", \"Month\")"));
        demos.add(new Demo("Chips", "Filter, status and removable tags with clear interaction states.", "Inputs", UiIcon.CHECK, this::chipsDemo, "new UiChip(ui, \"Ready\").tone(SUCCESS).dismissible(...)"));
        demos.add(new Demo("Accordion", "Reveal grouped settings with a deliberate animated transition.", "Inputs", UiIcon.CHEVRON_DOWN, this::accordionDemo, "new UiAccordion(ui, title, content, true)"));
        demos.add(new Demo("Text inputs", "A comfortable place for every thought.", "Inputs", UiIcon.TYPE, this::inputsDemo, "new UiTextField(ui, \"Your project name\")"));
        demos.add(new Demo("Mobile & secure inputs", "Keyboard choices and password visibility for mobile editing.", "Inputs", UiIcon.TYPE,
            this::mobileInputsDemo, "new UiTextField(ui).password(true).keyboardType(NumberPad)"));
        demos.add(new Demo("Selection controls", "Small choices, clear feedback.", "Inputs", UiIcon.CHECK, this::selectionDemo, "new UiSwitch(ui, true).onChange(...)"));
        demos.add(new Demo("Sliders & progress", "Fine-tuned values. Smooth visual feedback.", "Feedback", UiIcon.SLIDERS, this::sliderDemo, "new UiSlider(ui, 0, 100, 1, 72)"));
        demos.add(new Demo("Menus & navigation", "Keep options organized and within reach.", "Inputs", UiIcon.LAYOUT, this::menusDemo, "new UiSelect(ui, \"Desktop\", \"Mobile\")"));
        demos.add(new Demo("Color picker", "Select a color with a touch-friendly HSV surface.", "Inputs", UiIcon.PALETTE, this::colorPickerDemo, "new UiColorPicker(ui, initialColor)"));
        demos.add(new Demo("File browser", "Browse files and directories through a platform adapter.", "Inputs", UiIcon.FOLDER, this::filePickerDemo, "new UiFilePicker(ui, fileSystem)"));
        demos.add(new Demo("Date & time", "Pick a date, time, or both with the calendar popover.", "Inputs", UiIcon.GRID, this::dateTimePickerDemo, "new UiDateTimePicker(ui).mode(DATE_TIME)"));
        demos.add(new Demo("Date & time · seconds", "Choose a timestamp with second-level precision.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.DATE_TIME, false, UiDateTimePicker.Precision.SECOND),
            "new UiDateTimePicker(ui).mode(DATE_TIME).precision(SECOND)"));
        demos.add(new Demo("Date range", "Choose and confirm a start and end date.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.DATE, true), "new UiDateTimePicker(ui).mode(DATE).rangeSelection(true)"));
        demos.add(new Demo("Date & time range", "Set both endpoints with the requested time precision.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.DATE_TIME, true), "new UiDateTimePicker(ui).mode(DATE_TIME).rangeSelection(true)"));
        demos.add(new Demo("Time", "Edit hours and minutes directly or with the steppers.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.TIME, false), "new UiDateTimePicker(ui).mode(TIME)"));
        demos.add(new Demo("Time · seconds", "Edit hours, minutes and seconds directly.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.TIME, false, UiDateTimePicker.Precision.SECOND),
            "new UiDateTimePicker(ui).mode(TIME).precision(SECOND)"));
        demos.add(new Demo("Time range", "Adjust start and end times independently.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.TIME, true), "new UiDateTimePicker(ui).mode(TIME).rangeSelection(true)"));
        demos.add(new Demo("Time range · seconds", "Set second-precision start and end times.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.TIME, true, UiDateTimePicker.Precision.SECOND),
            "new UiDateTimePicker(ui).mode(TIME).precision(SECOND).rangeSelection(true)"));
        demos.add(new Demo("Month", "Choose a month from the period grid.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.MONTH, false), "new UiDateTimePicker(ui).mode(MONTH)"));
        demos.add(new Demo("Month range", "Choose a start and end month.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.MONTH, true), "new UiDateTimePicker(ui).mode(MONTH).rangeSelection(true)"));
        demos.add(new Demo("Year", "Choose a year from the period grid.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.YEAR, false), "new UiDateTimePicker(ui).mode(YEAR)"));
        demos.add(new Demo("Year range", "Choose a start and end year.", "Inputs", UiIcon.GRID,
            () -> datePickerDemo(UiDateTimePicker.Mode.YEAR, true), "new UiDateTimePicker(ui).mode(YEAR).rangeSelection(true)"));
        demos.add(new Demo("Breadcrumbs", "Keep the current location clear in a deep workspace.", "Inputs", UiIcon.CHEVRON_RIGHT, this::breadcrumbDemo, "new UiBreadcrumb(ui, \"Workspace\", \"Projects\", \"GdxUI\")"));
        demos.add(new Demo("Pagination", "Move through larger result sets with a compact control.", "Data display", UiIcon.CHEVRON_RIGHT, this::paginationDemo, "new UiPagination(ui, 12)"));
        demos.add(new Demo("Feedback & status", "Make every action feel acknowledged.", "Feedback", UiIcon.BELL, this::feedbackDemo, "ui.overlays().toast(\"Changes saved\")"));
        demos.add(new Demo("Alerts", "Keep important messages visible and easy to understand.", "Feedback", UiIcon.INFO, this::alertsDemo, "new UiAlert(ui, \"Saved\", \"Your changes are ready.\")"));
        demos.add(new Demo("Steps", "Show where a multi-step task stands.", "Feedback", UiIcon.CHECK, this::stepsDemo, "new UiSteps(ui, \"Details\", \"Review\", \"Finish\").current(1)"));
        demos.add(new Demo("Rating", "Rate with half stars, preview and keyboard controls.", "Inputs", UiIcon.STAR, this::ratingDemo, "new UiRating(ui).halfSteps(true).value(3.5f)"));
        demos.add(new Demo("Carousel", "Swipe through custom content or use accessible page controls.", "Data display", UiIcon.CHEVRON_RIGHT, this::carouselDemo, "new UiCarousel(ui).addPage(content).loop(true)"));
        demos.add(new Demo("Responsive grid", "Columns adapt to width and preserve readable content.", "Data display", UiIcon.GRID, this::responsiveGridDemo, "new UiResponsiveGrid(ui).minColumnWidth(150).gap(12)"));
        demos.add(new Demo("Wrapping layout", "Actions and tags flow onto new lines at any text size.", "Data display", UiIcon.LAYOUT, this::wrappingDemo, "new UiWrapLayout(ui).gap(8).align(START)"));
        demos.add(new Demo("Flex layout", "Share row or column space with explicit growth weights.", "Data display", UiIcon.LAYOUT, this::flexLayoutDemo, "new UiFlexLayout(ui).gap(8).add(first, 1).add(second, 2)"));
        demos.add(new Demo("Stack layout", "Overlay aligned badges and actions on existing content.", "Data display", UiIcon.LAYOUT, this::stackLayoutDemo, "new UiStackLayout(ui).add(content).add(badge, Align.topRight)"));
        demos.add(new Demo("Aspect ratio", "Keep media and previews in proportion as the window changes.", "Data display", UiIcon.LAYOUT, this::aspectRatioDemo, "new UiAspectRatio(ui, preview, 16f / 9f)"));
        demos.add(new Demo("Tree select", "Choose a keyed hierarchy value, then confirm or cancel.", "Inputs", UiIcon.FOLDER, this::treeSelectDemo, "new UiTreeSelect(ui, root).onChange(node -> save(node.getKey()))"));
        demos.add(new Demo("Transfer", "Move selected items between independently scrolling lists.", "Inputs", UiIcon.CHEVRON_RIGHT, this::transferDemo, "new UiTransfer(ui).items(items).targetKeys(\"ui\")"));
        demos.add(new Demo("Timeline", "Give activity a clear chronological shape.", "Data display", UiIcon.REFRESH, this::timelineDemo, "new UiTimeline(ui).addEvent(time, title)"));
        demos.add(new Demo("Descriptions", "Readable key/value details that adapt to the available width.", "Data display", UiIcon.FILE, this::descriptionsDemo, "new UiDescriptions(ui).columns(2).put(key, value)"));
        demos.add(new Demo("Statistic", "Show a metric, units, trend and supporting context.", "Data display", UiIcon.GRID, this::statisticDemo, "new UiStatistic(ui, label, value).trend(change, UP)"));
        demos.add(new Demo("Result", "Explain an operation outcome and offer a useful next action.", "Feedback", UiIcon.CHECK, this::resultDemo, "new UiResult(ui, SUCCESS, title, description).addActionItem(button)"));
        demos.add(new Demo("Avatars", "Bring people and teams into the interface.", "Data display", UiIcon.COMPONENTS, this::avatarsDemo, "new UiAvatar(ui, \"AL\")"));
        demos.add(new Demo("Empty state", "Give a quiet screen a helpful next step.", "Data display", UiIcon.GRID, this::emptyDemo, "new UiEmpty(ui, title, description)"));
        demos.add(new Demo("Skeleton loading", "Suggest the shape of content while it loads.", "Data display", UiIcon.GRID, this::skeletonDemo, "new UiSkeleton(ui, UiSkeleton.Shape.TEXT)"));
        demos.add(new Demo("Multiline editor", "Comfortable editing for notes and configuration.", "Inputs", UiIcon.TYPE, this::textAreaDemo, "new UiTextArea(ui).wrap(true).autoIndent(true)"));
        demos.add(new Demo("Tree navigation", "An interactive hierarchy for projects and content.", "Data display", UiIcon.FOLDER, this::treeDemo, "new UiTreeView(ui).add(root)"));
        demos.add(new Demo("Data table", "Sort and select rows in a dense, readable layout.", "Data display", UiIcon.GRID, this::dataTableComponentDemo, "new UiDataTable(ui)"));
        demos.add(new Demo("Tag input", "Enter removable tags while keeping the draft editable.", "Inputs", UiIcon.TYPE, this::tagInputDemo, "new UiTagInput(ui).tags(\"Desktop\", \"Mobile\").maxTags(8)"));
        demos.add(new Demo("Checkbox group", "Manage several keyed choices as a single cancellable value.", "Inputs", UiIcon.CHECK, this::checkboxGroupDemo, "new UiCheckboxGroup(ui).addOption(\"desktop\", \"Desktop\", true)"));
        demos.add(new Demo("Radio group", "Keep one keyed choice with native keyboard navigation.", "Inputs", UiIcon.CHECK, this::radioGroupDemo, "new UiRadioGroup(ui).addOption(\"stable\", \"Stable\").setSelectedKey(\"stable\")"));
        demos.add(new Demo("Card", "Compose a heading, actions, content and footer on one surface.", "Data display", UiIcon.FILE, this::cardDemo, "new UiCard(ui, title).description(copy).body(content).footer(actions)"));
        demos.add(new Demo("Collapse group", "Coordinate multiple disclosure panels with stable keys.", "Data display", UiIcon.CHEVRON_DOWN, this::collapseDemo, "new UiCollapse(ui).multiple(false).addPane(key, title, content, true)"));
        demos.add(new Demo("Border layout", "Reserve edge regions before assigning the center workspace.", "Data display", UiIcon.LAYOUT, this::borderLayoutDemo, "new UiBorderLayout(ui).top(toolbar).left(sidebar).center(content)"));
        demos.add(new Demo("Spanning grid", "Place content in fixed columns with explicit column spans.", "Data display", UiIcon.GRID, this::spanningGridDemo, "new UiGridLayout(ui).columns(3).add(header, 3).add(first).add(second, 2)"));
        demos.add(new Demo("Masonry layout", "Arrange cards of different heights into responsive columns.", "Data display", UiIcon.LAYOUT, this::masonryDemo, "new UiMasonryLayout(ui).minColumnWidth(140).maxColumns(3).add(card)"));
        demos.add(new Demo("Search field", "Edit a query, clear it or submit it through one consistent control.", "Inputs", UiIcon.SEARCH, this::searchFieldDemo, "new UiSearchField(ui).onSearch(query -> search(query))"));
        demos.add(new Demo("Avatar group", "Show a compact team with a count of additional members.", "Data display", UiIcon.COMPONENTS, this::avatarGroupDemo, "new UiAvatarGroup(ui).maxVisible(3).add(new UiAvatar(ui, name))"));
        demos.add(new Demo("State view", "Keep content while switching between loading, empty and error states.", "Feedback", UiIcon.REFRESH, this::stateViewDemo, "new UiStateView(ui, content).state(UiStateView.State.LOADING)"));
        demos.add(new Demo("Anchor layout", "Position overlays with proportional anchors and explicit edge offsets.", "Data display", UiIcon.LAYOUT, this::anchorLayoutDemo, "new UiAnchorLayout(ui).add(content).anchors(content, 0, 0, 1, 1)"));
        demos.add(new Demo("Constrained box", "Bound readable content width and align it within the available area.", "Data display", UiIcon.LAYOUT, this::constrainedBoxDemo, "new UiConstrainedBox(ui).maxWidth(280).actor(content)"));
        demos.add(new Demo("Deck layout", "Retain several pages while only the selected page draws and receives input.", "Data display", UiIcon.LAYOUT, this::deckLayoutDemo, "new UiDeckLayout(ui).add(\"details\", details).add(\"activity\", activity)"));
        demos.add(new Demo("Password field", "Edit a masked value with a standard visibility button and automatic privacy reset.", "Inputs", UiIcon.TYPE, this::passwordFieldDemo, "new UiPasswordField(ui).onChange(value -> validate(value))"));
        demos.add(new Demo("Virtual list", "Browse thousands of records with a bounded pool of reusable row actors.", "Data display", UiIcon.FILE, this::virtualListDemo, "new UiVirtualList<Integer>(ui, 38, factory, binder).items(records)"));
        demos.add(new Demo("Responsive layout", "Choose a retained page from explicit width breakpoints.", "Data display", UiIcon.LAYOUT, this::responsiveLayoutDemo, "new UiResponsiveLayout(ui).add(\"compact\", 0, compact).add(\"wide\", 420, wide)"));
        demos.add(new Demo("Uniform grid", "Give inventory slots and keypad actions equal row and column sizes.", "Data display", UiIcon.GRID, this::uniformGridDemo, "new UiUniformGrid(ui, 3).gap(8).add(first).add(second)"));
        demos.add(new Demo("Command palette", "Find and execute keyed commands with cached filtering and pooled results.", "Inputs", UiIcon.SEARCH, this::commandPaletteDemo, "new UiCommandPalette(ui).commands(commands).onExecute(command -> update())"));
        demos.add(new Demo("Cascader", "Preview a hierarchy by level, then explicitly confirm the chosen value.", "Inputs", UiIcon.FOLDER, this::cascaderDemo, "new UiCascader(ui, roots).onChange(node -> update(node))"));
        demos.add(new Demo("Button bar", "Keep actions on one line when they fit and stack them at narrow widths.", "Data display", UiIcon.LAYOUT, this::buttonBarDemo, "new UiButtonBar(ui).equalWidth(true).add(cancel).add(save)"));
        demos.add(new Demo("Radial layout", "Position retained shortcut actors around a circle or an arc.", "Data display", UiIcon.LAYOUT, this::radialLayoutDemo, "new UiRadialLayout(ui).startAngle(90).sweepAngle(360).add(action)"));
        demos.add(new Demo("Multiple select", "Search and preview several choices before explicitly confirming the selection.", "Inputs", UiIcon.CHECK, this::multiSelectDemo, "new UiMultiSelect(ui, options).onChange(keys -> update(keys))"));
        demos.add(new Demo("Virtual grid", "Browse thousands of responsive resource cards using a bounded pool of actors.", "Data display", UiIcon.GRID, this::virtualGridDemo, "new UiVirtualGrid<Integer>(ui, 60, factory, binder).autoColumns(120).items(records)"));
        demos.add(new Demo("Multiple split panes", "Resize adjacent retained panes along either axis.", "Data display", UiIcon.LAYOUT, this::multiSplitDemo, "new UiMultiSplitPane(ui).add(files, 1).add(editor, 3).add(details, 1)"));
        demos.add(new Demo("Weighted grid", "Combine row and column spans with weighted track expansion.", "Data display", UiIcon.GRID, this::weightedGridDemo, "new UiWeightedGrid(ui, 2, 3).add(header, 0, 0, 2, 1).add(main, 0, 1, 1, 2)"));
        demos.add(new Demo("Calendar", "Select a day from an embedded month view with retained standard buttons.", "Inputs", UiIcon.GRID, this::calendarDemo, "new UiCalendar(ui).month(2026, 12).onChange(date -> update(date))"));
        demos.add(new Demo("Date range picker", "Preview inclusive start and end dates before explicitly confirming.", "Inputs", UiIcon.GRID, this::dateRangeDemo, "new UiDateRangePicker(ui).value(start, end).onChange(range -> update(range))"));
        demos.add(new Demo("Dock layout", "Consume edge regions in actor order and fill the remaining workspace.", "Data display", UiIcon.LAYOUT, this::dockLayoutDemo, "new UiDockLayout(ui).add(tools, UiDockLayout.Edge.TOP).add(content)"));
        demos.add(new Demo("Scale box", "Fit a retained design canvas with clipping and correct transformed input.", "Data display", UiIcon.LAYOUT, this::scaleBoxDemo, "new UiScaleBox(ui, canvas).contentSize(400, 220).mode(UiScaleBox.Mode.FIT)"));
        componentDemos = demos;
        return demos;
    }

    private boolean matches(Demo demo, String normalizedQuery) {
        if (!"All components".equals(category) && !demo.category.equals(category)) return false;
        if (normalizedQuery.isEmpty()) return true;
        String key = extendedDemoKey(demo.title);
        String title = key == null ? "" : ui.tr(key + ".title"), description = key == null ? "" : ui.tr(key + ".description");
        if (demo.searchText == null || !title.equals(demo.searchTitle) || !description.equals(demo.searchDescription)) {
            demo.searchTitle = title; demo.searchDescription = description;
            demo.searchText = (demo.title + " " + demo.description + " " + demo.code + " " + title + " " + description).toLowerCase(Locale.ROOT);
        }
        return demo.searchText.contains(normalizedQuery);
    }
    private String extendedDemoKey(String title) {
        if ("Rating".equals(title)) return "demo.rating";
        if ("Carousel".equals(title)) return "demo.carousel";
        if ("Responsive grid".equals(title)) return "demo.grid";
        if ("Wrapping layout".equals(title)) return "demo.wrap";
        if ("Form validation".equals(title)) return "demo.form";
        if ("Range slider".equals(title)) return "demo.range";
        if ("Action dropdown".equals(title)) return "demo.dropdown";
        if ("Descriptions".equals(title)) return "demo.descriptions";
        if ("Statistic".equals(title)) return "demo.statistic";
        if ("Result".equals(title)) return "demo.result";
        if ("Flex layout".equals(title)) return "demo.flex";
        if ("Stack layout".equals(title)) return "demo.stack";
        if ("Aspect ratio".equals(title)) return "demo.aspect";
        if ("Tree select".equals(title)) return "demo.treeSelect";
        if ("Transfer".equals(title)) return "demo.transfer";
        if ("Tag input".equals(title)) return "demo.tagInput";
        if ("Checkbox group".equals(title)) return "demo.checkboxGroup";
        if ("Radio group".equals(title)) return "demo.radioGroup";
        if ("Card".equals(title)) return "demo.card";
        if ("Collapse group".equals(title)) return "demo.collapse";
        if ("Border layout".equals(title)) return "demo.border";
        if ("Spanning grid".equals(title)) return "demo.spanningGrid";
        if ("Masonry layout".equals(title)) return "demo.masonry";
        if ("Search field".equals(title)) return "demo.searchField";
        if ("Avatar group".equals(title)) return "demo.avatarGroup";
        if ("State view".equals(title)) return "demo.stateView";
        if ("Anchor layout".equals(title)) return "demo.anchor";
        if ("Constrained box".equals(title)) return "demo.constrained";
        if ("Deck layout".equals(title)) return "demo.deck";
        if ("Password field".equals(title)) return "demo.passwordField";
        if ("Virtual list".equals(title)) return "demo.virtualList";
        if ("Responsive layout".equals(title)) return "demo.responsiveLayout";
        if ("Uniform grid".equals(title)) return "demo.uniformGrid";
        if ("Command palette".equals(title)) return "demo.commandPalette";
        if ("Cascader".equals(title)) return "demo.cascader";
        if ("Button bar".equals(title)) return "demo.buttonBar";
        if ("Radial layout".equals(title)) return "demo.radialLayout";
        if ("Multiple select".equals(title)) return "demo.multiSelect";
        if ("Virtual grid".equals(title)) return "demo.virtualGrid";
        if ("Multiple split panes".equals(title)) return "demo.multiSplit";
        if ("Weighted grid".equals(title)) return "demo.weightedGrid";
        if ("Calendar".equals(title)) return "demo.calendar";
        if ("Date range picker".equals(title)) return "demo.dateRange";
        if ("Dock layout".equals(title)) return "demo.dock";
        if ("Scale box".equals(title)) return "demo.scaleBox";
        return null;
    }
    private Table demoCard(Demo demo) {
        if (demo.card != null) {
            refreshRetainedCard(demo.card);
            activePreviews.add(demo.preview);
            return demo.card;
        }
        UiPanel card = new UiPanel(ui).radius(11); card.pad(0);
        Table heading = new Table();
        heading.add(new IconWidget(demo.icon, false)).size(16).padRight(9);
        UiLabel title = new UiLabel(ui, demo.title, 14).medium();
        if ("Mobile & secure inputs".equals(demo.title)) title.localize("demo.input.mobileTitle");
        String extendedKey = extendedDemoKey(demo.title);
        if (extendedKey != null) title.localize(extendedKey + ".title").wrap(true);
        heading.add(title).growX().minWidth(0).left();
        heading.add(new UiBadge(ui, "LIVE", UiBadge.Tone.SUCCESS));
        card.add(heading).growX().minWidth(0).pad(19, 20, 0, 20); card.row();
        UiLabel description = muted(demo.description, 11).wrap(true);
        if ("Mobile & secure inputs".equals(demo.title)) description.localize("demo.input.mobileDescription");
        if (extendedKey != null) description.localize(extendedKey + ".description");
        card.add(description).growX().minWidth(0).left().pad(7, 20, 16, 20); card.row();
        float previewHeight = previewHeight(demo);
        boolean naturalHeight = naturalPreviewHeight(demo);
        PreviewSlot preview = new PreviewSlot(demo, naturalHeight ? Math.max(previewHeight, 260) : previewHeight);
        demo.preview = preview;
        activePreviews.add(preview);
        if (naturalHeight) card.add(preview).growX().minWidth(0).pad(0, 20, 15, 20);
        else card.add(preview).height(previewHeight).growX().minWidth(0).pad(0, 20, 15, 20);
        card.row();
        card.add(new CodeStrip(demo.code)).height(39).growX();
        demo.card = card;
        return card;
    }

    private float previewHeight(Demo demo) {
        float previewHeight = phone() ? 204 : 132;
        if ("Empty state".equals(demo.title)) previewHeight = Math.max(previewHeight, 220 * ui.fonts().getScaleMultiplier());
        else if ("Alerts".equals(demo.title)) previewHeight = Math.max(previewHeight, 190 * ui.fonts().getScaleMultiplier());
        else if ("Timeline".equals(demo.title)) previewHeight = Math.max(previewHeight, 160);
        else if ("Data table".equals(demo.title)) previewHeight = Math.max(previewHeight, 170);
        else if ("Text inputs".equals(demo.title)) previewHeight = Math.max(previewHeight, 270 * ui.fonts().getScaleMultiplier());
        else if ("Mobile & secure inputs".equals(demo.title)) previewHeight = Math.max(previewHeight, 470 * ui.fonts().getScaleMultiplier());
        else if ("Multiline editor".equals(demo.title)) previewHeight = Math.max(previewHeight, 340 * ui.fonts().getScaleMultiplier());
        else if ("Tree navigation".equals(demo.title)) previewHeight = Math.max(previewHeight, 420 * ui.fonts().getScaleMultiplier());
        else if ("Carousel".equals(demo.title)) previewHeight = Math.max(280, 220 * ui.fonts().getScaleMultiplier());
        return previewHeight;
    }

    private static boolean naturalPreviewHeight(Demo demo) {
        return "Responsive grid".equals(demo.title) || "Wrapping layout".equals(demo.title)
            || "Form validation".equals(demo.title) || "Range slider".equals(demo.title)
            || "Action dropdown".equals(demo.title) || "Descriptions".equals(demo.title)
            || "Statistic".equals(demo.title) || "Result".equals(demo.title)
            || "Flex layout".equals(demo.title) || "Stack layout".equals(demo.title)
            || "Aspect ratio".equals(demo.title) || "Tree select".equals(demo.title) || "Transfer".equals(demo.title)
            || "Tag input".equals(demo.title) || "Checkbox group".equals(demo.title) || "Radio group".equals(demo.title)
            || "Card".equals(demo.title) || "Collapse group".equals(demo.title) || "Border layout".equals(demo.title)
            || "Spanning grid".equals(demo.title) || "Masonry layout".equals(demo.title)
            || "Search field".equals(demo.title) || "Avatar group".equals(demo.title) || "State view".equals(demo.title)
            || "Anchor layout".equals(demo.title) || "Constrained box".equals(demo.title) || "Deck layout".equals(demo.title)
            || "Password field".equals(demo.title) || "Virtual list".equals(demo.title)
            || "Responsive layout".equals(demo.title) || "Uniform grid".equals(demo.title)
            || "Command palette".equals(demo.title) || "Cascader".equals(demo.title)
            || "Button bar".equals(demo.title) || "Radial layout".equals(demo.title)
            || "Multiple select".equals(demo.title) || "Virtual grid".equals(demo.title)
            || "Multiple split panes".equals(demo.title) || "Weighted grid".equals(demo.title)
            || "Calendar".equals(demo.title) || "Date range picker".equals(demo.title)
            || "Dock layout".equals(demo.title) || "Scale box".equals(demo.title);
    }

    private static void refreshRetainedCard(Actor actor) {
        // A filtered-out card may have missed the Stage's metrics invalidation.
        if (actor instanceof UiPanel) ((UiPanel)actor).refreshMetrics();
        if (actor instanceof Layout) ((Layout)actor).invalidate();
        if (actor instanceof Group) for (Actor child : ((Group)actor).getChildren()) refreshRetainedCard(child);
    }

    private Table buttonsDemo() {
        Table demo = new Table(), first = new Table(), second = new Table(); demo.left();
        first.add(new UiButton(ui, "Primary", UiButton.Variant.PRIMARY).onClick(() -> ui.overlays().toast("Primary action completed"))).padRight(9);
        if (phone()) first.row();
        first.add(new UiButton(ui, "Secondary").onClick(() -> ui.overlays().toast("Secondary action completed", UiOverlays.Tone.INFO))).padRight(7);
        if (phone()) first.row();
        first.add(new UiButton(ui, "Ghost", UiButton.Variant.GHOST).onClick(() -> ui.overlays().toast("A quiet little action", UiOverlays.Tone.INFO)));
        demo.add(first).left(); demo.row();
        second.add(new UiButton(ui, "Add item").icon(UiIcon.PLUS).onClick(() -> ui.overlays().toast("Item added"))).padRight(9);
        if (phone()) second.row();
        second.add(new UiButton(ui, "Danger", UiButton.Variant.DANGER).icon(UiIcon.CLOSE)
            .onClick(() -> ui.overlays().confirm("Remove this item?", "This action cannot be undone.", "Remove", () -> ui.overlays().toast("Item removed", UiOverlays.Tone.INFO)))).padRight(9);
        if (phone()) second.row();
        UiButton disabled = new UiButton(ui, "Disabled"); disabled.setDisabled(true); second.add(disabled).padRight(9);
        second.add(new UiButton(ui, "").icon(UiIcon.MORE).onClick(this::showPreferences)).size(36);
        if (phone()) { demo.clearChildren(); demo.add(first).top().padRight(12); demo.add(second).top(); }
        else demo.add(second).left().padTop(13);
        return demo;
    }

    private Table tagInputDemo() {
        UiTagInput tags = new UiTagInput(ui, ui.tr("demo.tagInput.placeholder")).tags("Desktop", "Mobile").maxTags(8);
        tags.setName("demo-tag-input");
        Table demo = localizedDemo(() -> tags.placeholder(ui.tr("demo.tagInput.placeholder")));
        demo.add(tags).growX(); demo.row();
        demo.add(muted("", 11).localize("demo.tagInput.help").wrap(true)).growX().left().padTop(10);
        return demo;
    }

    private Table checkboxGroupDemo() {
        UiCheckboxGroup group = new UiCheckboxGroup(ui).addOption("desktop", "Desktop", true)
            .addOption("android", "Android", true).addOption("ios", "iOS").addOption("web", "Web");
        group.optionDisabled("web", true); group.setName("demo-checkbox-group");
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(group).growX(); demo.row();
        demo.add(muted("", 11).localize("demo.checkboxGroup.help").wrap(true)).growX().left().padTop(10);
        return demo;
    }

    private Table radioGroupDemo() {
        UiRadioGroup group = new UiRadioGroup(ui).addOption("stable", ui.tr("demo.radioGroup.stable"))
            .addOption("preview", ui.tr("demo.radioGroup.preview")).addOption("nightly", ui.tr("demo.radioGroup.nightly"));
        group.setSelectedKey("stable"); group.setName("demo-radio-group");
        Table demo = localizedDemo(() -> {
            group.optionLabel("stable", ui.tr("demo.radioGroup.stable"));
            group.optionLabel("preview", ui.tr("demo.radioGroup.preview"));
            group.optionLabel("nightly", ui.tr("demo.radioGroup.nightly"));
        });
        demo.add(group).growX(); demo.row();
        demo.add(muted("", 11).localize("demo.radioGroup.help").wrap(true)).growX().left().padTop(10);
        return demo;
    }

    private Table cardDemo() {
        UiLabel copy = new UiLabel(ui, "", 13).wrap(true).localize("demo.card.copy");
        UiButton more = new UiButton(ui, "", UiButton.Variant.GHOST).localize("demo.card.more")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.card.copy")));
        UiWrapLayout actions = new UiWrapLayout(ui).gap(8)
            .add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.card.open")
                .onClick(() -> ui.overlays().toast(ui.tr("demo.card.opened"))))
            .add(new UiButton(ui, "").localize("demo.card.save")
                .onClick(() -> ui.overlays().toast(ui.tr("demo.card.saved"))));
        UiCard card = new UiCard(ui, ui.tr("demo.card.heading")).description(ui.tr("demo.card.subtitle"))
            .extra(more).body(copy).footer(actions);
        card.setName("demo-card");
        Table demo = localizedDemo(() -> card.title(ui.tr("demo.card.heading")).description(ui.tr("demo.card.subtitle")));
        demo.add(card).growX(); return demo;
    }

    private Table collapseDemo() {
        UiCollapse collapse = new UiCollapse(ui).multiple(false)
            .addPane("features", ui.tr("demo.collapse.features"), new UiLabel(ui, "", 13).wrap(true).localize("demo.collapse.featuresCopy"), true)
            .addPane("keyboard", ui.tr("demo.collapse.keyboard"), new UiLabel(ui, "", 13).wrap(true).localize("demo.collapse.keyboardCopy"));
        collapse.setName("demo-collapse");
        Table demo = localizedDemo(() -> {
            collapse.paneTitle("features", ui.tr("demo.collapse.features"));
            collapse.paneTitle("keyboard", ui.tr("demo.collapse.keyboard"));
        });
        demo.add(collapse).growX(); return demo;
    }

    private UiPanel layoutTile(String key, float padding) {
        UiPanel tile = new UiPanel(ui).pad(padding);
        tile.add(new UiLabel(ui, "", 12).wrap(true).localize(key)).growX().minWidth(0).left();
        return tile;
    }

    private Table borderLayoutDemo() {
        UiPanel rail = new UiPanel(ui).pad(6);
        rail.add(new UiLabel(ui, "", 12).wrap(true).localize("demo.border.left")).width(38).minWidth(0);
        UiBorderLayout layout = new UiBorderLayout(ui).gap(6)
            .top(layoutTile("demo.border.top", 8)).bottom(layoutTile("demo.border.bottom", 8))
            .left(rail).center(layoutTile("demo.border.center", 8));
        layout.setName("demo-border-layout");
        Table demo = new Table(); demo.add(layout).growX().minWidth(0).height(200); return demo;
    }

    private Table spanningGridDemo() {
        UiGridLayout layout = new UiGridLayout(ui).columns(3).gap(8)
            .add(layoutTile("demo.spanningGrid.full", 10), 3)
            .add(layoutTile("demo.spanningGrid.single", 8))
            .add(layoutTile("demo.spanningGrid.double", 8), 2);
        layout.setName("demo-spanning-grid");
        Table demo = new Table(); demo.add(layout).growX().minWidth(0); return demo;
    }

    private Table masonryDemo() {
        UiMasonryLayout layout = new UiMasonryLayout(ui).minColumnWidth(140).maxColumns(3).gap(10)
            .add(layoutTile("demo.masonry.first", 12)).add(layoutTile("demo.masonry.second", 12))
            .add(layoutTile("demo.masonry.third", 12)).add(layoutTile("demo.masonry.fourth", 12));
        layout.setName("demo-masonry-layout");
        Table demo = new Table(); demo.add(layout).growX().minWidth(0); return demo;
    }

    private Table searchFieldDemo() {
        UiLabel result = muted(ui.tr("demo.searchField.help"), 11).wrap(true);
        UiSearchField field = new UiSearchField(ui, ui.tr("demo.searchField.placeholder"))
            .searchText(ui.tr("input.search")).onSearch(value -> result.setText(ui.tr("demo.searchField.result", value)));
        field.setName("demo-search-field");
        Table demo = localizedDemo(() -> {
            field.placeholder(ui.tr("demo.searchField.placeholder")).searchText(ui.tr("input.search"));
            result.setText(ui.tr("demo.searchField.help"));
        });
        demo.defaults().minWidth(0); demo.add(field).growX(); demo.row();
        demo.add(result).growX().left().padTop(10); return demo;
    }

    private Table avatarGroupDemo() {
        UiAvatarGroup group = new UiAvatarGroup(ui).maxVisible(3).size(40).overlap(10)
            .add(new UiAvatar(ui, "Lin Chen").status(UiAvatar.Status.ONLINE))
            .add(new UiAvatar(ui, "Maya Patel").tone(UiAvatar.Tone.SUCCESS))
            .add(new UiAvatar(ui, "Sam Lee").tone(UiAvatar.Tone.WARNING))
            .add(new UiAvatar(ui, "Alex Kim")).add(new UiAvatar(ui, "Robin Wu"));
        group.onOverflow(count -> ui.overlays().toast(ui.tr("demo.avatarGroup.more", count)));
        group.setName("demo-avatar-group");
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(group).left(); demo.row();
        demo.add(muted("", 11).localize("demo.avatarGroup.help").wrap(true)).growX().left().padTop(12);
        return demo;
    }

    private Table stateViewDemo() {
        UiLabel copy = new UiLabel(ui, "", 13).wrap(true).localize("demo.stateView.body");
        Table content = new Table(); content.add(copy).growX().minWidth(0);
        UiStateView view = new UiStateView(ui, content);
        view.setName("demo-state-view"); view.onRetry(() -> view.setState(UiStateView.State.CONTENT));
        UiWrapLayout actions = new UiWrapLayout(ui).gap(6);
        for (UiStateView.State state : UiStateView.State.values()) {
            String key = "demo.stateView." + state.name().toLowerCase(Locale.ROOT);
            actions.add(new UiButton(ui, "", UiButton.Variant.SECONDARY).localize(key).onClick(() -> view.setState(state)));
        }
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(actions).growX(); demo.row(); demo.add(view).growX().padTop(10);
        return demo;
    }

    private Table anchorLayoutDemo() {
        UiPanel background = layoutTile("demo.anchor.content", 12);
        UiBadge left = new UiBadge(ui, "TOP", UiBadge.Tone.ACCENT);
        UiBadge right = new UiBadge(ui, "LIVE", UiBadge.Tone.SUCCESS);
        UiAnchorLayout layout = new UiAnchorLayout(ui).pad(8).add(background).anchors(background, 0, 0, 1, 1)
            .add(left).anchors(left, 0, 1, 0, 1).align(left, Align.topLeft)
            .add(right).anchors(right, 1, 1, 1, 1).align(right, Align.topRight);
        layout.setName("demo-anchor-layout");
        Table demo = new Table(); demo.add(layout).growX().minWidth(0).height(160); return demo;
    }

    private Table constrainedBoxDemo() {
        UiConstrainedBox box = new UiConstrainedBox(ui).maxWidth(280).pad(8)
            .actor(layoutTile("demo.constrained.content", 12));
        box.setName("demo-constrained-box");
        // The outer cell expands; the box's own maximum keeps the copy readable.
        Table demo = new Table(); demo.add(box).growX().minWidth(0); return demo;
    }

    private Table deckLayoutDemo() {
        UiTextField draft = new UiTextField(ui, ui.tr("demo.deck.placeholder"));
        draft.setName("demo-deck-draft");
        Table editorPage = new Table(); editorPage.add(draft).growX().minWidth(0);
        Table preview = new Table();
        preview.add(new UiLabel(ui, "", 13).wrap(true).localize("demo.deck.preview")).growX().minWidth(0);
        UiDeckLayout deck = new UiDeckLayout(ui).pad(10).add("draft", editorPage)
            .add("preview", preview);
        deck.setName("demo-deck-layout");
        UiWrapLayout actions = new UiWrapLayout(ui).gap(8)
            .add(new UiButton(ui, "").localize("demo.deck.draft").onClick(() -> deck.show("draft")))
            .add(new UiButton(ui, "").localize("demo.deck.previewButton").onClick(() -> deck.show("preview")));
        Table demo = localizedDemo(() -> draft.placeholder(ui.tr("demo.deck.placeholder")));
        demo.defaults().minWidth(0); demo.add(actions).growX(); demo.row();
        demo.add(deck).growX().padTop(10); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.deck.help")).growX().left().padTop(10); return demo;
    }

    private Table passwordFieldDemo() {
        UiPasswordField field = new UiPasswordField(ui, ui.tr("demo.passwordField.placeholder"))
            .text("Demo-password-123").onSubmit(() -> ui.overlays().toast(ui.tr("demo.passwordField.submitted")));
        field.setName("demo-password-field");
        Table demo = localizedDemo(() -> field.placeholder(ui.tr("demo.passwordField.placeholder")));
        demo.defaults().minWidth(0); demo.add(field).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.passwordField.help")).growX().left().padTop(10);
        return demo;
    }

    private Table virtualListDemo() {
        List<Integer> records = new ArrayList<Integer>(10000);
        for (int index = 1; index <= 10000; index++) records.add(index);
        UiVirtualList<Integer> list = new UiVirtualList<Integer>(ui, 38,
            () -> new UiButton(ui, "", UiButton.Variant.GHOST), (actor, index) -> {
                UiButton row = (UiButton)actor;
                row.setText(ui.tr("demo.virtualList.item", index));
                row.onClick(() -> ui.overlays().toast(ui.tr("demo.virtualList.selected", index)));
            }).items(records);
        list.setName("demo-virtual-list");
        UiLabel status = muted("", 11).wrap(true);
        Table demo = new Table() {
            private int rowCount = -1;
            private Locale locale;
            @Override public void act(float delta) {
                super.act(delta);
                Locale next = ui.localization().getLocale();
                if (rowCount != list.getInstantiatedRowCount() || !next.equals(locale)) {
                    rowCount = list.getInstantiatedRowCount(); locale = next;
                    status.setText(ui.tr("demo.virtualList.status", records.size(), rowCount));
                }
            }
        };
        UiWrapLayout actions = new UiWrapLayout(ui).gap(6)
            .add(new UiButton(ui, "").localize("demo.virtualList.first").onClick(() -> list.scrollToIndex(0)))
            .add(new UiButton(ui, "").localize("demo.virtualList.middle").onClick(() -> list.scrollToIndex(4999)))
            .add(new UiButton(ui, "").localize("demo.virtualList.last").onClick(() -> list.scrollToIndex(9999)));
        demo.defaults().minWidth(0); demo.add(actions).growX(); demo.row();
        demo.add(list).growX().height(220 * Math.max(1, ui.fonts().getScaleMultiplier())).padTop(8); demo.row();
        demo.add(status).growX().left().padTop(8);
        // Refresh pooled captions once per language switch, preserving scroll position.
        Table localized = localizedDemo(list::refresh);
        localized.add(demo).growX().minWidth(0); return localized;
    }

    private Table responsiveLayoutDemo() {
        UiTextField compactDraft = new UiTextField(ui, ui.tr("demo.responsiveLayout.placeholder"));
        compactDraft.setName("demo-responsive-compact-draft");
        UiTextField wideDraft = new UiTextField(ui, ui.tr("demo.responsiveLayout.placeholder"));
        wideDraft.setName("demo-responsive-wide-draft");
        Table compactPage = new Table(); compactPage.defaults().minWidth(0);
        compactPage.add(muted("", 12).wrap(true).localize("demo.responsiveLayout.compact")).growX().left(); compactPage.row();
        compactPage.add(compactDraft).growX().padTop(8);
        Table editor = new Table(); editor.add(wideDraft).growX().minWidth(0);
        UiBorderLayout widePage = new UiBorderLayout(ui).gap(10)
            .left(layoutTile("demo.responsiveLayout.wide", 8)).center(editor);
        UiResponsiveLayout layout = new UiResponsiveLayout(ui)
            .add("compact", 0, compactPage).add("wide", 420, widePage);
        layout.setName("demo-responsive-layout");
        Table demo = localizedDemo(() -> {
            compactDraft.placeholder(ui.tr("demo.responsiveLayout.placeholder"));
            wideDraft.placeholder(ui.tr("demo.responsiveLayout.placeholder"));
        });
        demo.defaults().minWidth(0); demo.add(layout).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.responsiveLayout.help")).growX().left().padTop(10);
        return demo;
    }

    private Table uniformGridDemo() {
        UiUniformGrid grid = new UiUniformGrid(ui, 3).gap(8);
        grid.setName("demo-uniform-grid");
        for (int value = 1; value <= 6; value++) {
            final int slot = value;
            grid.add(new UiButton(ui, String.format(Locale.ROOT, "%02d", slot), UiButton.Variant.SECONDARY)
                .onClick(() -> ui.overlays().toast(ui.tr("demo.uniformGrid.selected", slot))));
        }
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(grid).growX().height(128 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.uniformGrid.help")).growX().left().padTop(10);
        return demo;
    }

    private Table multiSelectDemo() {
        UiMultiSelect select = new UiMultiSelect(ui,
            new UiMultiSelect.Option("windows", "Windows"), new UiMultiSelect.Option("linux", "Linux"),
            new UiMultiSelect.Option("macos", "macOS"), new UiMultiSelect.Option("android", "Android"),
            new UiMultiSelect.Option("ios", "iOS"), new UiMultiSelect.Option("web", "Web", true))
            .selectedKeys("windows").onChange(keys -> ui.overlays().toast(ui.tr("demo.multiSelect.changed", String.join(", ", keys))));
        select.setName("demo-multi-select");
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(select).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.multiSelect.help")).growX().left().padTop(10); return demo;
    }

    private Table virtualGridDemo() {
        final UiVirtualGrid<Integer> grid = new UiVirtualGrid<Integer>(ui, 60,
            () -> new UiButton(ui, "", UiButton.Variant.SECONDARY), (actor, value) -> {
                UiButton button = (UiButton)actor;
                button.setText(ui.tr("demo.virtualGrid.item", value));
                button.onClick(() -> ui.overlays().toast(ui.tr("demo.virtualGrid.selected", value)));
            }).autoColumns(120).gap(8);
        grid.setName("demo-virtual-grid");
        List<Integer> records = new ArrayList<Integer>(10000); for (int i = 0; i < 10000; i++) records.add(i);
        grid.items(records);
        UiLabel status = muted("", 11).wrap(true);
        Table demo = new Table() {
            private String locale;
            private int columns = -1, retained = -1;
            @Override public void act(float delta) {
                super.act(delta);
                String language = ui.localization().getLocale().toLanguageTag();
                if (!language.equals(locale)) { locale = language; grid.refresh(); columns = -1; }
                int currentColumns = grid.getColumnCount(), currentRetained = grid.getInstantiatedCellCount();
                if (columns != currentColumns || retained != currentRetained) {
                    columns = currentColumns; retained = currentRetained;
                    status.setText(ui.tr("demo.virtualGrid.status", grid.getItemCount(), columns, retained));
                }
            }
        };
        demo.defaults().minWidth(0); demo.add(grid).growX().height(220 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        UiButtonBar actions = new UiButtonBar(ui).equalWidth(true);
        actions.add(new UiButton(ui, "").localize("demo.virtualList.first").onClick(() -> grid.scrollToIndex(0)))
            .add(new UiButton(ui, "").localize("demo.virtualList.middle").onClick(() -> grid.scrollToIndex(5000, true)))
            .add(new UiButton(ui, "").localize("demo.virtualList.last").onClick(() -> grid.scrollToIndex(9999)));
        demo.add(actions).growX().padTop(10); demo.row(); demo.add(status).growX().left().padTop(8); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.virtualGrid.help")).growX().left().padTop(8); return demo;
    }

    private Table multiSplitDemo() {
        UiButton files = new UiButton(ui, "", UiButton.Variant.SECONDARY).localize("demo.multiSplit.first")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.multiSplit.first")));
        UiTextField editor = new UiTextField(ui).placeholder(ui.tr("demo.multiSplit.editor"));
        Table editorPane = new Table(); editorPane.add(editor).growX().minWidth(0);
        UiButton details = new UiButton(ui, "", UiButton.Variant.SECONDARY).localize("demo.multiSplit.last")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.multiSplit.last")));
        UiMultiSplitPane split = new UiMultiSplitPane(ui).dividerSize(10).add(files, 1).add(editorPane, 3).add(details, 1)
            .minimum(files, 32).minimum(editorPane, 36).minimum(details, 32);
        split.setName("demo-multi-split");
        Table demo = localizedDemo(() -> editor.placeholder(ui.tr("demo.multiSplit.editor"))); demo.defaults().minWidth(0);
        demo.add(split).growX().height(180 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(new UiButton(ui, "").localize("demo.multiSplit.orientation").onClick(() -> split.orientation(
            split.getOrientation() == UiMultiSplitPane.Orientation.HORIZONTAL ? UiMultiSplitPane.Orientation.VERTICAL : UiMultiSplitPane.Orientation.HORIZONTAL)))
            .growX().padTop(10); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.multiSplit.help")).growX().left().padTop(10); return demo;
    }

    private Table weightedGridDemo() {
        UiWeightedGrid grid = new UiWeightedGrid(ui, 2, 3).gap(8).columnWeight(0, 2).rowWeight(0, 0).rowWeight(1, 1).rowWeight(2, 1);
        grid.setName("demo-weighted-grid");
        grid.add(weightedGridAction("demo.weightedGrid.header"), 0, 0, 2, 1)
            .add(weightedGridAction("demo.weightedGrid.main"), 0, 1, 1, 2)
            .add(weightedGridAction("demo.weightedGrid.top"), 1, 1).add(weightedGridAction("demo.weightedGrid.bottom"), 1, 2);
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(grid).growX().height(208 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.weightedGrid.help")).growX().left().padTop(10); return demo;
    }
    private UiButton weightedGridAction(String key) {
        return new UiButton(ui, "", UiButton.Variant.SECONDARY).localize(key)
            .onClick(() -> ui.overlays().toast(ui.tr("demo.weightedGrid.selected", ui.tr(key))));
    }

    private Table calendarDemo() {
        UiCalendar calendar = new UiCalendar(ui, new UiDateTime(2026, 12, 6, 0, 0))
            .selectedRange(new UiDateTime(2026, 12, 8, 0, 0), new UiDateTime(2026, 12, 14, 0, 0));
        calendar.setName("demo-calendar");
        calendar.onChange(date -> ui.overlays().toast(ui.tr("demo.calendar.selected", date)));
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(calendar).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.calendar.help")).growX().left().padTop(10); return demo;
    }

    private Table dateRangeDemo() {
        UiDateRangePicker picker = new UiDateRangePicker(ui)
            .value(new UiDateTime(2026, 12, 8, 0, 0), new UiDateTime(2026, 12, 14, 0, 0));
        picker.setName("demo-date-range-picker");
        picker.onChange(value -> ui.overlays().toast(ui.tr("demo.dateRange.selected", value)));
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(picker).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.dateRange.help")).growX().left().padTop(10); return demo;
    }

    private Table dockLayoutDemo() {
        UiDockLayout dock = new UiDockLayout(ui).gap(6); dock.setName("demo-dock-layout");
        UiButton tools = new UiButton(ui, "").localize("demo.dock.tools"), status = new UiButton(ui, "", UiButton.Variant.GHOST).localize("demo.dock.status");
        UiButton files = new UiButton(ui, "").fontSize(12).contentPadding(4).localize("demo.dock.side");
        UiTextArea editor = new UiTextArea(ui).wrap(true); editor.setText(ui.tr("demo.dock.editor"));
        Table body = new Table(); body.add(editor).grow().minSize(0);
        dock.add(tools, UiDockLayout.Edge.TOP).add(status, UiDockLayout.Edge.BOTTOM)
            .add(new UiConstrainedBox(ui, files).width(56), UiDockLayout.Edge.LEFT).add(body);
        tools.onClick(() -> ui.overlays().toast(ui.tr("demo.dock.tools")));
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(dock).growX().height(260 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.dock.help")).growX().left().padTop(10); return demo;
    }

    private Table scaleBoxDemo() {
        UiPanel canvas = new UiPanel(ui).pad(16); canvas.add(new UiLabel(ui, "400 × 220", 22).medium()).growX().center(); canvas.row();
        canvas.add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.scaleBox.action")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.scaleBox.clicked")))).padTop(18);
        UiScaleBox scale = new UiScaleBox(ui, canvas).contentSize(400, 220).pad(4); scale.setName("demo-scale-box");
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(new UiButton(ui, "").localize("demo.scaleBox.mode").onClick(() -> scale.mode(scale.getMode() == UiScaleBox.Mode.FIT ? UiScaleBox.Mode.FILL : UiScaleBox.Mode.FIT))).growX(); demo.row();
        demo.add(scale).growX().height(200).padTop(8); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.scaleBox.help")).growX().left().padTop(10); return demo;
    }

    private Table commandPaletteDemo() {
        UiCommandPalette palette = new UiCommandPalette(ui);
        palette.setName("demo-command-palette");
        Table demo = localizedDemo(() -> palette.commands(galleryCommands()));
        palette.commands(galleryCommands());
        demo.defaults().minWidth(0);
        demo.add(palette).growX().height(250 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.commandPalette.help")).growX().left().padTop(10);
        return demo;
    }

    private List<UiCommandPalette.Command> galleryCommands() {
        List<UiCommandPalette.Command> commands = new ArrayList<UiCommandPalette.Command>();
        commands.add(UiCommandPalette.Command.action("new", ui.tr("demo.commandPalette.new"),
            () -> ui.overlays().toast(ui.tr("demo.commandPalette.new"))).group(ui.tr("demo.commandPalette.project")).keywords("new", "create", "新建"));
        commands.add(UiCommandPalette.Command.action("save", ui.tr("demo.commandPalette.save"),
            () -> ui.overlays().toast(ui.tr("demo.commandPalette.save"))).group(ui.tr("demo.commandPalette.project")).keywords("save", "保存"));
        commands.add(UiCommandPalette.Command.action("theme", ui.tr("demo.commandPalette.theme"),
            () -> { ui.setTheme(ui.theme().dark ? UiTheme.light() : UiTheme.dark()); savePreferences(); })
            .group(ui.tr("demo.commandPalette.view")).keywords("theme", "dark", "主题"));
        commands.add(UiCommandPalette.Command.action("locked", ui.tr("demo.commandPalette.locked"), () -> {})
            .group(ui.tr("demo.commandPalette.project")).disabled(true));
        return commands;
    }

    private UiCascader.Node[] galleryCascaderNodes() {
        return new UiCascader.Node[]{
            new UiCascader.Node("desktop", ui.tr("demo.cascader.desktop"),
                new UiCascader.Node("windows", "Windows"), new UiCascader.Node("linux", "Linux"), new UiCascader.Node("macos", "macOS")),
            new UiCascader.Node("mobile", ui.tr("demo.cascader.mobile"),
                new UiCascader.Node("android", "Android"), new UiCascader.Node("ios", "iOS"))};
    }

    private Table cascaderDemo() {
        UiCascader cascader = new UiCascader(ui, galleryCascaderNodes())
            .onChange(node -> ui.overlays().toast(node == null ? ui.tr("demo.cascader.cleared") : node.getLabel()));
        cascader.setName("demo-cascader");
        Table demo = localizedDemo(() -> cascader.items(galleryCascaderNodes()));
        demo.defaults().minWidth(0); demo.add(cascader).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.cascader.help")).growX().left().padTop(10);
        return demo;
    }

    private Table buttonBarDemo() {
        UiButtonBar bar = new UiButtonBar(ui).equalWidth(true).gap(8);
        bar.setName("demo-button-bar");
        bar.add(new UiButton(ui, "", UiButton.Variant.GHOST).localize("demo.buttonBar.cancel")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.buttonBar.cancel"))));
        bar.add(new UiButton(ui, "", UiButton.Variant.SECONDARY).localize("demo.buttonBar.draft")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.buttonBar.draft"))));
        bar.add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.buttonBar.publish")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.buttonBar.publish"))));
        Table demo = new Table(); demo.defaults().minWidth(0); demo.add(bar).growX(); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.buttonBar.help")).growX().left().padTop(10);
        return demo;
    }

    private Table radialLayoutDemo() {
        UiRadialLayout radial = new UiRadialLayout(ui).startAngle(90).pad(8);
        radial.setName("demo-radial-layout");
        UiIcon[] icons = {UiIcon.PLUS, UiIcon.SEARCH, UiIcon.FOLDER, UiIcon.CHECK};
        for (UiIcon icon : icons) radial.add(new UiButton(ui, "", UiButton.Variant.SECONDARY).icon(icon)
            .onClick(() -> ui.overlays().toast(ui.tr("demo.radialLayout.selected"))));
        Table demo = new Table(); demo.defaults().minWidth(0);
        demo.add(radial).growX().height(200 * Math.max(1, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(muted("", 11).wrap(true).localize("demo.radialLayout.help")).growX().left().padTop(10);
        return demo;
    }

    private Table flexLayoutDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiFlexLayout flex = new UiFlexLayout(ui).gap(8).align(UiFlexLayout.Align.STRETCH);
        flex.setName("demo-flex-layout");
        flex.add(new UiButton(ui, "").localize("demo.flex.first").onClick(() -> ui.overlays().toast(ui.tr("demo.flex.first"))), 1);
        flex.add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.flex.second")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.flex.second"))), 2);
        demo.add(flex).growX().height(44);
        return demo;
    }

    private Table stackLayoutDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiPanel base = new UiPanel(ui); base.pad(18);
        base.add(new UiLabel(ui, "", 14).wrap(true).localize("demo.stack.content")).grow().minWidth(0);
        UiButton action = new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.stack.action");
        action.onClick(() -> ui.overlays().toast(ui.tr("demo.stack.clicked")));
        UiStackLayout stack = new UiStackLayout(ui).add(base).add(action, Align.bottomRight);
        stack.setName("demo-stack-layout");
        demo.add(stack).growX().height(150);
        return demo;
    }

    private Table aspectRatioDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiPanel preview = new UiPanel(ui); preview.pad(12);
        preview.add(new UiLabel(ui, "16 : 9", 24).medium()).grow();
        UiAspectRatio ratio = new UiAspectRatio(ui, preview, 16f / 9f);
        ratio.setName("demo-aspect-ratio");
        demo.add(ratio).growX().height(phone() ? 170 : 190);
        return demo;
    }

    private UiTreeSelect.Node[] treeSelectNodes() {
        return new UiTreeSelect.Node[]{new UiTreeSelect.Node("project", ui.tr("demo.treeSelect.project"), UiIcon.FOLDER,
            new UiTreeSelect.Node("ui", ui.tr("demo.treeSelect.ui")),
            new UiTreeSelect.Node("platform", ui.tr("demo.treeSelect.platform"), UiIcon.FOLDER,
                new UiTreeSelect.Node("desktop", ui.tr("demo.treeSelect.desktop")),
                new UiTreeSelect.Node("android", "Android")))};
    }

    private Table treeSelectDemo() {
        UiTreeSelect select = new UiTreeSelect(ui, treeSelectNodes()).localize("demo.treeSelect.placeholder");
        select.setName("demo-tree-select");
        select.onChange(node -> ui.overlays().toast(node == null ? ui.tr("demo.treeSelect.placeholder") : node.getLabel()));
        Table demo = localizedDemo(() -> select.items(treeSelectNodes())); demo.defaults().minWidth(0);
        demo.add(select).growX();
        return demo;
    }

    private UiTransfer.Item[] transferItems() {
        return new UiTransfer.Item[]{new UiTransfer.Item("ui", ui.tr("demo.treeSelect.ui")),
            new UiTransfer.Item("desktop", ui.tr("demo.treeSelect.desktop")), new UiTransfer.Item("android", "Android"),
            new UiTransfer.Item("ios", "iOS"), new UiTransfer.Item("editor", ui.tr("demo.transfer.editor")),
            new UiTransfer.Item("locked", ui.tr("demo.transfer.locked"), true)};
    }

    private Table transferDemo() {
        UiTransfer transfer = new UiTransfer(ui).items(transferItems()).targetKeys("ui").listHeight(150).localizeEmpty("transfer.empty");
        transfer.setName("demo-transfer");
        transfer.getTitleLabel(UiTransfer.Side.SOURCE).localize("transfer.source");
        transfer.getTitleLabel(UiTransfer.Side.TARGET).localize("transfer.target");
        transfer.getAddButton().localize("transfer.add"); transfer.getRemoveButton().localize("transfer.remove");
        for (UiTransfer.Side side : UiTransfer.Side.values()) {
            transfer.getSelectAllButton(side).localize("transfer.selectAll"); transfer.getClearSelectionButton(side).localize("transfer.clear");
        }
        Table demo = localizedDemo(() -> transfer.items(transferItems())); demo.defaults().minWidth(0);
        demo.add(transfer).growX();
        return demo;
    }

    private Table formDemo() {
        UiTextField name = new UiTextField(ui, ui.tr("demo.form.placeholder"));
        name.setName("business-form-name");
        UiTextField email = new UiTextField(ui, "name@example.com");
        email.setName("business-form-email");
        UiForm form = new UiForm(ui).gap(12);
        UiFormItem nameItem = new UiFormItem(ui, "", name).localizeLabel("demo.form.name").required(true)
            .requiredMessage(ui.tr("demo.form.required")).help(ui.tr("demo.form.nameHelp"));
        UiFormItem emailItem = new UiFormItem(ui, "", email).localizeLabel("demo.form.email").required(true)
            .requiredMessage(ui.tr("demo.form.required"))
            .validator(value -> value.indexOf('@') > 0 && value.indexOf('.', value.indexOf('@')) > value.indexOf('@') + 1
                ? null : ui.tr("demo.form.invalidEmail"));
        form.addItem(nameItem).addItem(emailItem);
        Table demo = localizedDemo(() -> {
            name.placeholder(ui.tr("demo.form.placeholder"));
            nameItem.help(ui.tr("demo.form.nameHelp")).requiredMessage(ui.tr("demo.form.required"));
            emailItem.requiredMessage(ui.tr("demo.form.required"));
            if (nameItem.hasValidated()) nameItem.validateValue();
            if (emailItem.hasValidated()) emailItem.validateValue();
        });
        UiWrapLayout actions = new UiWrapLayout(ui).gap(8);
        actions.add(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.form.submit").onClick(() -> {
            if (form.validateForm()) ui.overlays().toast(ui.tr("demo.form.accepted"));
        }));
        actions.add(new UiButton(ui, "").localize("demo.form.clearErrors").onClick(form::resetValidation));
        demo.add(form).growX(); demo.row();
        demo.add(actions).growX().padTop(14);
        return demo;
    }

    private Table rangeSliderDemo() {
        UiLabel value = new UiLabel(ui, ui.tr("demo.range.value", 20, 80), 15).medium().wrap(true);
        UiRangeSlider range = new UiRangeSlider(ui, 0, 100, 5, 20, 80);
        Table demo = localizedDemo(() -> value.setText(ui.tr("demo.range.value", (int)range.getLowerValue(), (int)range.getUpperValue())));
        range.setName("business-range-slider");
        range.accessibleName(ui.tr("demo.range.title"));
        range.onChange((lower, upper) -> value.setText(ui.tr("demo.range.value", lower.intValue(), upper.intValue())));
        demo.add(value).growX().left(); demo.row();
        demo.add(range).growX().height(44).padTop(8); demo.row();
        demo.add(muted("", 11).localize("demo.range.help").wrap(true)).growX().padTop(8);
        return demo;
    }

    private Table dropdownDemo() {
        boolean[] enabled = {true};
        UiDropdown dropdown = new UiDropdown(ui, "", projectActions(enabled)).localize("demo.dropdown.actions");
        Table demo = localizedDemo(() -> dropdown.items(projectActions(enabled)));
        dropdown.setName("business-action-dropdown");
        demo.add(dropdown).left().maxWidth(240).growX(); demo.row();
        demo.add(muted("", 11).localize("demo.dropdown.help").wrap(true)).growX().padTop(12);
        return demo;
    }

    private UiOverlays.MenuItem[] projectActions(boolean[] enabled) {
        return new UiOverlays.MenuItem[] {
            UiOverlays.MenuItem.action(ui.tr("demo.dropdown.export"), () -> ui.overlays().toast(ui.tr("demo.dropdown.exported"))).icon(UiIcon.FILE),
            UiOverlays.MenuItem.toggle(ui.tr("demo.dropdown.notifications"), enabled[0], value -> {
                enabled[0] = value;
                ui.overlays().toast(ui.tr(value ? "demo.dropdown.enabled" : "demo.dropdown.muted"));
            }),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.action(ui.tr("demo.dropdown.unavailable"), () -> {}).disabled(true)
        };
    }

    private Table descriptionsDemo() {
        UiDescriptions details = new UiDescriptions(ui).columns(2).minColumnWidth(230);
        details.setName("business-descriptions");
        boolean[] updated = {false};
        Runnable refresh = () -> details.clearEntries().put(ui.tr("demo.details.project"), "GdxUI")
            .put(ui.tr("demo.details.platform"), "libGDX")
            .put(ui.tr("demo.details.status"), ui.tr(updated[0] ? "demo.details.updated" : "demo.details.ready"))
            .put(ui.tr("demo.details.note"), ui.tr("demo.details.noteValue"));
        refresh.run();
        Table demo = localizedDemo(refresh);
        demo.add(details).growX(); demo.row();
        demo.add(new UiButton(ui, "").localize("demo.details.update").onClick(() -> {
            updated[0] = true;
            details.setValue(ui.tr("demo.details.status"), ui.tr("demo.details.updated"));
        })).left().padTop(14);
        return demo;
    }

    private Table statisticDemo() {
        UiStatistic statistic = new UiStatistic(ui, ui.tr("demo.statistic.label"), "12,480")
            .suffix(ui.tr("demo.statistic.unit")).trend("+12.8%", UiStatistic.Trend.UP)
            .description(ui.tr("demo.statistic.context"));
        statistic.setName("business-statistic");
        Table demo = localizedDemo(() -> statistic.label(ui.tr("demo.statistic.label"))
            .suffix(ui.tr("demo.statistic.unit")).description(ui.tr("demo.statistic.context")));
        demo.add(statistic).growX();
        return demo;
    }

    private Table resultDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiResult result = new UiResult(ui, UiResult.Status.SUCCESS, "", "").localize("demo.result.heading", "demo.result.copy");
        result.setName("business-result");
        result.addActionItem(new UiButton(ui, "", UiButton.Variant.PRIMARY).localize("demo.result.continue")
            .onClick(() -> ui.overlays().toast(ui.tr("demo.result.opened"))))
            .addActionItem(new UiButton(ui, "").localize("demo.result.retry").onClick(() -> {
                result.status(UiResult.Status.INFO).localize("demo.result.review", "demo.result.copy");
            }));
        demo.add(result).growX();
        return demo;
    }

    /** Refreshes sample-owned copy without rebuilding controls or losing entered values. */
    private Table localizedDemo(final Runnable refresh) {
        Table demo = new Table() {
            private Locale locale = ui.localization().getLocale();
            @Override public void act(float delta) {
                Locale current = ui.localization().getLocale();
                if (!locale.equals(current)) { locale = current; refresh.run(); }
                super.act(delta);
            }
        };
        demo.defaults().minWidth(0);
        return demo;
    }

    private Table ratingDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0); demo.left();
        UiRating rating = new UiRating(ui).halfSteps(true).value(3.5f);
        RatingValue value = new RatingValue(rating);
        rating.setName("demo-rating"); rating.accessibleName(ui.tr("demo.rating.title"));
        rating.onChange(next -> value.refresh());
        demo.add(rating).growX().height(rating.getPrefHeight()); demo.row();
        demo.add(value).growX().left().padTop(8); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.rating.help").wrap(true)).growX().left().padTop(8);
        return demo;
    }
    private Table carouselDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiCarousel carousel = new UiCarousel(ui).loop(true); carousel.setName("demo-carousel");
        for (int i = 1; i <= 3; i++) carousel.addPage(layoutTile("demo.carousel.slide" + i, "demo.carousel.detail" + i));
        demo.add(carousel).grow().minWidth(0).minHeight(240);
        return demo;
    }
    private UiPanel layoutTile(String title, String description) {
        UiPanel tile = new UiPanel(ui).radius(9); tile.pad(14); tile.defaults().minWidth(0);
        tile.add(new UiLabel(ui, "", 14).medium().localize(title).wrap(true)).growX().left(); tile.row();
        tile.add(new UiLabel(ui, "", 11).localize(description).wrap(true)).growX().left().padTop(ui.metrics().gap(7));
        return tile;
    }
    private Table responsiveGridDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiResponsiveGrid grid = new UiResponsiveGrid(ui).minColumnWidth(150).maxColumns(3).gap(12);
        grid.setName("demo-responsive-grid");
        for (int i = 1; i <= 4; i++) grid.add(layoutTile("demo.grid.item" + i, "demo.grid.detail" + i));
        demo.add(grid).growX().minWidth(0); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.grid.help").wrap(true)).growX().left().padTop(12);
        return demo;
    }
    private Table wrappingDemo() {
        Table demo = new Table(); demo.defaults().minWidth(0);
        UiWrapLayout wrap = new UiWrapLayout(ui).gap(8); wrap.setName("demo-wrap-layout");
        for (String key : new String[]{"demo.wrap.review", "demo.wrap.export", "demo.wrap.publish", "demo.wrap.archive"}) {
            UiButton button = new UiButton(ui, "").localize(key);
            button.onClick(() -> ui.overlays().toast(ui.tr("demo.wrap.action", ui.tr(key)), UiOverlays.Tone.INFO));
            wrap.add(button);
        }
        demo.add(wrap).growX().minWidth(0); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.wrap.help").wrap(true)).growX().left().padTop(12);
        return demo;
    }
    private Table inputsDemo() {
        Table demo = new Table(); demo.top().left(); demo.defaults().minWidth(0);
        demo.add(new UiLabel(ui, "", 11).medium().localize("demo.input.projectName")).left().growX().padBottom(7); demo.row();
        UiTextField name = new UiTextField(ui, ui.tr("demo.input.namePlaceholder")); name.setName("project-name"); name.setText(projectName);
        name.onChange(value -> projectName = value); demo.add(name).growX().height(44); demo.row();
        UiTextField find = new UiTextField(ui, ui.tr("demo.input.searchPlaceholder")).icon(UiIcon.SEARCH); find.setName("demo-search");
        demo.add(find).growX().height(44).padTop(12); demo.row();
        demo.add(touchModeRow("demo-input-touch-mode", value -> {
            name.interactionMode(value ? UiTextField.InteractionMode.TOUCH : UiTextField.InteractionMode.AUTO);
            find.interactionMode(value ? UiTextField.InteractionMode.TOUCH : UiTextField.InteractionMode.AUTO);
        })).growX().padTop(10); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.input.gestureHelp").wrap(true)).growX().left().padTop(4);
        return demo;
    }
    private Table numberDemo() {
        Table demo = new Table();
        Table labelRow = new Table();
        labelRow.add(new UiLabel(ui, "Items per page", 12).medium()).growX().left();
        labelRow.add(muted("1–100", 11));
        demo.add(labelRow).growX().padBottom(9); demo.row();
        UiNumberField number = new UiNumberField(ui, 1, 100, 1, 25);
        number.setName("demo-number-field");
        demo.add(number).growX().minWidth(0).height(phone() ? 44 : 36);
        return demo;
    }
    private Table mobileInputsDemo() {
        Table demo = new Table(); demo.top().left(); demo.defaults().minWidth(0);
        demo.add(new UiLabel(ui, "", 11).medium().localize("demo.input.email")).growX().left().padBottom(7); demo.row();
        UiTextField email = new UiTextField(ui, ui.tr("demo.input.emailPlaceholder"))
            .keyboardType(Input.OnscreenKeyboardType.Email).autocorrect(false);
        email.setName("demo-email-field");
        demo.add(email).growX().height(Math.max(44, email.getPrefHeight())); demo.row();

        demo.add(new UiLabel(ui, "", 11).medium().localize("demo.input.pin")).growX().left().padTop(12).padBottom(7); demo.row();
        UiTextField pin = new UiTextField(ui, ui.tr("demo.input.pinPlaceholder"))
            .password(true).keyboardType(Input.OnscreenKeyboardType.NumberPad).maxLength(6)
            .inputFilter(value -> value.matches("[0-9]*"));
        pin.setName("demo-pin-field");
        demo.add(pin).growX().height(Math.max(44, pin.getPrefHeight())); demo.row();

        UiTextField password = new UiTextField(ui, ui.tr("demo.input.passwordPlaceholder"))
            .password(true).autocorrect(false).text("GdxUI·演示2026");
        password.setName("demo-password-field");
        UiButton reveal = new UiButton(ui, "", UiButton.Variant.GHOST).localize("demo.input.showPassword");
        reveal.setName("demo-password-visibility");
        // An accessory action must preserve the editor's keyboard focus and selection.
        reveal.setFocusable(false);
        reveal.onClick(() -> {
            boolean visible = !password.isPasswordVisible();
            password.passwordVisible(visible);
            reveal.localize(visible ? "demo.input.hidePassword" : "demo.input.showPassword");
            reveal.selected(visible);
        });
        Table passwordHeading = new Table(); passwordHeading.defaults().minWidth(0);
        passwordHeading.add(new UiLabel(ui, "", 11).medium().localize("demo.input.password")).growX().left();
        passwordHeading.add(reveal).height(44).padLeft(8);
        demo.add(passwordHeading).growX().padTop(5); demo.row();
        demo.add(password).growX().height(Math.max(44, password.getPrefHeight())); demo.row();

        demo.add(touchModeRow("demo-mobile-input-touch-mode", value -> {
            UiTextField.InteractionMode mode = value ? UiTextField.InteractionMode.TOUCH : UiTextField.InteractionMode.AUTO;
            email.interactionMode(mode); pin.interactionMode(mode); password.interactionMode(mode);
        })).growX().padTop(10); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.input.secureHelp").wrap(true)).growX().left().padTop(4); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.input.keyboardHelp").wrap(true)).growX().left().padTop(8);
        return demo;
    }
    private Table selectionDemo() {
        Table demo = new Table();
        UiCheckbox checkbox = new UiCheckbox(ui, "Keep me signed in", checked); checkbox.setName("demo-checkbox"); checkbox.onChange(value -> checked = value);
        demo.add(checkbox).left().growX(); demo.row();
        Table switchRow = new Table(); UiSwitch toggle = new UiSwitch(ui, notifications); toggle.setName("demo-switch"); toggle.onChange(value -> notifications = value);
        switchRow.add(toggle).padRight(11); switchRow.add(new UiLabel(ui, "Enable notifications", 12)).growX().left();
        demo.add(switchRow).growX().left().padTop(13); demo.row();
        Table radios = new Table(); UiRadioButton.Group group = new UiRadioButton.Group();
        UiRadioButton desktop = new UiRadioButton(ui, "Desktop", group); desktop.setChecked(true);
        radios.add(desktop).padRight(20); radios.add(new UiRadioButton(ui, "Mobile", group)); radios.add().growX();
        demo.add(radios).growX().left().padTop(13); return demo;
    }
    private Table segmentedDemo() {
        Table demo = new Table();
        demo.add(new UiLabel(ui, "Project timeline", 11).medium()).growX().left().padBottom(10); demo.row();
        UiSegmentedControl views = new UiSegmentedControl(ui, "Day", "Week", "Month");
        views.onChange(index -> ui.overlays().toast(views.getItem(index) + " view selected", UiOverlays.Tone.INFO));
        demo.add(views).growX().minWidth(0).height(phone() ? 44 : 40);
        return demo;
    }
    private Table chipsDemo() {
        Table demo = new Table(), row = new Table();
        row.left();
        row.add(new UiChip(ui, "All").selected(true)).padRight(8);
        row.add(new UiChip(ui, "Design", UiIcon.PALETTE).tone(UiChip.Tone.ACCENT)).padRight(8);
        row.add(new UiChip(ui, "Ready", UiIcon.CHECK).tone(UiChip.Tone.SUCCESS)).padRight(8);
        row.add(new UiChip(ui, "Draft").tone(UiChip.Tone.WARNING).dismissible(
            () -> ui.overlays().toast("Draft filter removed", UiOverlays.Tone.INFO)));
        demo.add(new UiLabel(ui, "Active filters", 11).medium()).growX().left().padBottom(11); demo.row();
        demo.add(row).growX().left().top();
        return demo;
    }
    private Table accordionDemo() {
        Table content = new Table();
        content.add(new UiLabel(ui, "Notifications and keyboard shortcuts are grouped here.", 11).wrap(true))
            .growX().left().pad(10, 12, 12, 12);
        UiAccordion accordion = new UiAccordion(ui, "Advanced preferences", content, true);
        Table demo = new Table();
        demo.add(accordion).growX().minWidth(0).height(phone() ? 112 : 108);
        return demo;
    }
    private Table sliderDemo() {
        Table demo = new Table(), valueRow = new Table();
        valueRow.add(new UiLabel(ui, "Volume", 12).medium()).growX().left();
        UiLabel value = new UiLabel(ui, Math.round(volume) + "%", 12).medium().color(ui.theme().accent); valueRow.add(value);
        demo.add(valueRow).growX().padBottom(9); demo.row();
        UiSlider slider = new UiSlider(ui, 0, 100, 1, volume); slider.setName("demo-slider"); demo.add(slider).growX().height(25); demo.row();
        Table progressTitle = new Table(); progressTitle.add(muted("Uploading assets", 11)).growX().left();
        UiLabel progressText = muted(Math.round(volume) + " / 100", 11); progressTitle.add(progressText);
        demo.add(progressTitle).growX().padTop(19).padBottom(11); demo.row();
        UiProgressBar progress = new UiProgressBar(ui, volume / 100); demo.add(progress).growX().height(6);
        slider.onChange(number -> { volume = number; value.setText(Math.round(number) + "%"); progress.setValue(number / 100); progressText.setText(Math.round(number) + " / 100"); });
        return demo;
    }
    private Table menusDemo() {
        Table demo = new Table(), heading = new Table();
        heading.add(new UiLabel(ui, "Framework", 11).medium()).growX().left(); heading.add(muted("Select an option", 10));
        demo.add(heading).growX().padBottom(7); demo.row();
        UiSelect select = new UiSelect(ui, "libGDX 1.14", "libGDX 1.13", "Custom backend");
        select.setName("demo-select"); select.setSelected(framework); select.onChange(value -> framework = value);
        demo.add(select).growX().minWidth(0).height(phone() ? 44 : 35); demo.row();
        UiTabs tabs = new UiTabs(ui, "Design", "Preview", "Code"); tabs.onChange(value -> ui.overlays().toast(value + " tab selected", UiOverlays.Tone.INFO));
        demo.add(tabs).growX().minWidth(0).left().padTop(17); return demo;
    }
    private Table colorPickerDemo() {
        Table demo = new Table();
        demo.add(new UiLabel(ui, "Accent color", 11).medium()).growX().left().padBottom(7); demo.row();
        UiColorPicker picker = new UiColorPicker(ui, ui.theme().accent);
        picker.onChange(color -> ui.setTheme(ui.theme().withAccent(color)));
        demo.add(picker).growX().minWidth(0).left().height(phone() ? 44 : 35); demo.row();
        demo.add(muted("Open to adjust hue, saturation and brightness.", 10)).left().padTop(8);
        return demo;
    }
    private Table filePickerDemo() {
        Table demo = new Table();
        demo.add(new UiLabel(ui, "Project location", 11).medium()).growX().left().padBottom(7); demo.row();
        UiFilePicker picker = new UiFilePicker(ui).readExecutor(fileReadExecutor);
        filePickerPreview = picker;
        picker.setName("demo-file-picker");
        demo.add(picker).growX().minWidth(0).height(phone() ? 44 : 35); demo.row();
        demo.add(muted("Choose a file or switch to directory mode.", 10)).left().padTop(8);
        return demo;
    }
    private Table dateTimePickerDemo() {
        return datePickerDemo(UiDateTimePicker.Mode.DATE_TIME, false);
    }
    private Table datePickerDemo(UiDateTimePicker.Mode mode, boolean range) {
        return datePickerDemo(mode, range, UiDateTimePicker.Precision.MINUTE);
    }
    private Table datePickerDemo(UiDateTimePicker.Mode mode, boolean range, UiDateTimePicker.Precision precision) {
        Table demo = new Table();
        String label = mode == UiDateTimePicker.Mode.DATE ? "Date" : mode == UiDateTimePicker.Mode.TIME ? "Time"
            : mode == UiDateTimePicker.Mode.MONTH ? "Month" : mode == UiDateTimePicker.Mode.YEAR ? "Year" : "Schedule";
        if (range) label += " range";
        demo.add(new UiLabel(ui, label, 11).medium()).growX().left().padBottom(7); demo.row();
        UiDateTimePicker picker = new UiDateTimePicker(ui).mode(mode).precision(precision).rangeSelection(range);
        picker.setName("demo-date-time-picker-" + mode.name().toLowerCase(java.util.Locale.ROOT) + (range ? "-range" : ""));
        demo.add(picker).growX().minWidth(0).left().height(phone() ? 44 : 35); demo.row();
        demo.add(muted(range ? "Choose both endpoints, then confirm. Use the footer to edit each endpoint." :
            "Use the calendar or period grid; keyboard arrows and Escape are supported.", 10)).left().padTop(8);
        return demo;
    }
    private Table feedbackDemo() {
        Table demo = new Table(), badges = new Table(), actions = new Table();
        badges.left();
        badges.add(new UiBadge(ui, "Default")).left().padRight(8).padBottom(phone() ? 8 : 0);
        badges.add(new UiBadge(ui, "Success", UiBadge.Tone.SUCCESS)).left().padRight(8).padBottom(phone() ? 8 : 0);
        if (phone()) badges.row();
        badges.add(new UiBadge(ui, "In progress", UiBadge.Tone.ACCENT)).left().padRight(8).padBottom(phone() ? 8 : 0);
        badges.add(new UiBadge(ui, "Warning", UiBadge.Tone.WARNING)).left().padBottom(phone() ? 8 : 0);
        if (phone()) badges.row();
        badges.add(new UiBadge(ui, "Action needed", UiBadge.Tone.DANGER)).left().padLeft(phone() ? 0 : 8);
        demo.add(badges).left(); demo.row();
        UiButton toast = new UiButton(ui, "Show toast").icon(UiIcon.BELL); toast.setName("show-toast"); toast.onClick(() -> ui.overlays().toast("Your changes have been saved."));
        actions.add(toast).padRight(9);
        UiButton dialog = new UiButton(ui, "Open dialog").icon(UiIcon.EXTERNAL); dialog.setName("show-dialog");
        dialog.onClick(() -> ui.overlays().confirm("Publish your project?", "Your workspace is ready. Let's make something great.", "Publish project", () -> ui.overlays().toast("Project published successfully")));
        if (phone()) actions.row();
        actions.add(dialog).left().padTop(phone() ? 8 : 0); demo.add(actions).left().padTop(phone() ? 8 : 21); return demo;
    }

    private Table breadcrumbDemo() {
        Table demo = new Table();
        demo.add(new UiBreadcrumb(ui, "Workspace", "Projects", "GdxUI")
            .onNavigate(path -> ui.overlays().toast("Opened " + path, UiOverlays.Tone.INFO)))
            .growX().minWidth(0).left();
        return demo;
    }

    private Table paginationDemo() {
        Table demo = new Table();
        demo.add(new UiPagination(ui, 12).onChange(page ->
            ui.overlays().toast("Page " + page, UiOverlays.Tone.INFO))).left();
        return demo;
    }

    private Table alertsDemo() {
        Table demo = new Table();
        demo.add(new UiAlert(ui, "", "", UiAlert.Tone.SUCCESS).localize("demo.alert.savedTitle", "demo.alert.savedDescription")
            .dismissible(() -> ui.overlays().toast(ui.tr("demo.alert.dismissed"), UiOverlays.Tone.INFO)))
            .growX().minWidth(0).padBottom(10); demo.row();
        demo.add(new UiAlert(ui, "", "", UiAlert.Tone.WARNING).localize("demo.alert.reviewTitle", "demo.alert.reviewDescription"))
            .growX().minWidth(0);
        return demo;
    }

    private Table stepsDemo() {
        Table demo = new Table();
        demo.add(new UiSteps(ui, "Details", "Review", "Finish").current(1)).growX().minWidth(0);
        return demo;
    }

    private Table timelineDemo() {
        Table demo = new Table();
        UiTimeline timeline = new UiTimeline(ui)
            .addEvent("10:42 AM", "Design review completed", "The team approved the updated workspace.", UiBadge.Tone.SUCCESS)
            .addEvent("9:18 AM", "New version published", "Version 1.5.0 is ready to share.", UiBadge.Tone.ACCENT);
        demo.add(timeline).growX().minWidth(0);
        return demo;
    }

    private Table avatarsDemo() {
        Table demo = new Table();
        demo.left().top();
        demo.add(new UiAvatar(ui, "Alex Lee").status(UiAvatar.Status.ONLINE)).size(40).padRight(10);
        demo.add(new UiAvatar(ui, "MK").tone(UiAvatar.Tone.SUCCESS)).size(40).padRight(10);
        demo.add(UiAvatar.text(ui, "+3").tone(UiAvatar.Tone.NEUTRAL)).size(40);
        return demo;
    }

    private Table emptyDemo() {
        Table demo = new Table();
        UiEmpty empty = new UiEmpty(ui).localize("demo.empty.title", "demo.empty.description")
            .icon(UiIcon.FOLDER).action(ui.tr("demo.empty.create"), () -> ui.overlays().toast(ui.tr("demo.empty.created")));
        for (Actor child : empty.getChildren()) if (child instanceof UiButton) ((UiButton)child).localize("demo.empty.create");
        demo.add(empty).growX().minWidth(0);
        return demo;
    }

    private Table skeletonDemo() {
        Table demo = new Table();
        demo.left().top();
        demo.add(new UiSkeleton(ui, UiSkeleton.Shape.CIRCLE)).size(40).padRight(12);
        demo.add(new UiSkeleton(ui, UiSkeleton.Shape.TEXT)).height(52).growX().minWidth(0);
        return demo;
    }

    private Table textAreaDemo() {
        Table demo = new Table(); demo.top().left(); demo.defaults().minWidth(0);
        UiTextArea text = new UiTextArea(ui, ui.tr("demo.input.notePlaceholder")).wrap(true).autoIndent(true);
        text.setName("demo-text-area");
        text.setText(ui.tr("demo.input.noteSample"));
        demo.add(text).growX().height(190 * Math.min(1.35f, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(touchModeRow("demo-text-area-touch-mode", value -> text.interactionMode(
            value ? UiTextArea.InteractionMode.TOUCH : UiTextArea.InteractionMode.AUTO))).growX().padTop(8); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.input.multilineHelp").wrap(true)).growX().left().padTop(4);
        return demo;
    }

    private Table touchModeRow(String actorName, Consumer<Boolean> changed) {
        Table row = new Table(); row.left();
        UiSwitch toggle = new UiSwitch(ui, false); toggle.setName(actorName);
        toggle.accessibleName(ui.tr("demo.simulateTouch")); toggle.onChange(changed);
        row.add(toggle).size(48, 44).padRight(8);
        row.add(new UiLabel(ui, "", 12).localize("demo.simulateTouch").wrap(true)).growX().minWidth(0).left();
        return row;
    }

    private Table treeDemo() {
        Table demo = new Table(); demo.top().left(); demo.defaults().minWidth(0);
        UiTreeView tree = new UiTreeView(ui);
        tree.setName("demo-tree-view");
        UiTreeView.Node root = new UiTreeView.Node("my-application", UiIcon.FOLDER, "my-application");
        UiTreeView.Node source = new UiTreeView.Node("src", UiIcon.FOLDER, "src");
        source.add(new UiTreeView.Node("Main.java", UiIcon.CODE, "src/Main.java"));
        source.add(new UiTreeView.Node("AppScreen.java", UiIcon.CODE, "src/AppScreen.java"));
        for (String file : new String[] {"Workspace.java", "Settings.java", "EditorScreen.java", "ProjectModel.java", "Theme.java", "SearchService.java"})
            source.add(new UiTreeView.Node(file, UiIcon.CODE, "src/" + file));
        root.add(source);
        root.add(new UiTreeView.Node("README.md", UiIcon.FILE, "README.md"));
        tree.add(root); root.setExpanded(true); source.setExpanded(true);
        final boolean[] pinned = {false};
        tree.onContextMenu((node, point) -> ui.overlays().contextMenu(point.x, point.y,
            UiOverlays.MenuItem.action(ui.tr("demo.tree.open"), () -> { showPage("Code editor"); ui.overlays().toast(ui.tr("demo.tree.opened", node.getLabel()), UiOverlays.Tone.INFO); }).icon(UiIcon.FILE),
            UiOverlays.MenuItem.separator(),
            UiOverlays.MenuItem.toggle(ui.tr("demo.tree.pin"), pinned[0], value -> { pinned[0] = value; ui.overlays().toast(ui.tr(value ? "demo.tree.pinned" : "demo.tree.unpinned"), UiOverlays.Tone.INFO); }),
            UiOverlays.MenuItem.action(ui.tr("demo.tree.copyPath"), () -> {
                Gdx.app.getClipboard().setContents(String.valueOf(node.getValue()));
                ui.overlays().toast(ui.tr("demo.tree.pathCopied"), UiOverlays.Tone.INFO);
            }).shortcut("Ctrl+C")));
        demo.add(tree).growX().height(240 * Math.min(1.35f, ui.fonts().getScaleMultiplier())); demo.row();
        demo.add(touchModeRow("demo-tree-touch-mode", value -> tree.interactionMode(
            value ? UiTreeView.InteractionMode.TOUCH : UiTreeView.InteractionMode.AUTO))).growX().padTop(8); demo.row();
        Table actions = new Table();
        UiButton expand = new UiButton(ui, "").localize("demo.tree.expandAll").onClick(tree::expandAll); expand.setName("demo-tree-expand-all");
        UiButton collapse = new UiButton(ui, "").localize("demo.tree.collapseAll").onClick(tree::collapseAll); collapse.setName("demo-tree-collapse-all");
        actions.add(expand).growX().minWidth(0).height(44).padRight(8);
        actions.add(collapse).growX().minWidth(0).height(44);
        demo.add(actions).growX().padTop(4); demo.row();
        demo.add(new UiLabel(ui, "", 11).localize("demo.tree.gestureHelp").wrap(true)).growX().left().padTop(8);
        return demo;
    }

    private Table dataDemo() {
        UiPanel panel = new UiPanel(ui).radius(11); panel.pad(20);
        Table heading = new Table(); heading.add(new IconWidget(UiIcon.GRID, false)).size(16).padRight(9);
        heading.add(new UiLabel(ui, "Data table", 14).medium()).growX().left();
        if (!phone()) heading.add(muted("Click a column to sort", 11));
        panel.add(heading).growX().padBottom(17); panel.row();
        UiDataTable table = new UiDataTable(ui, "Component", "Category", "Keyboard", "Status").weights(3, 2, 2, 1); table.setName("demo-data-table");
        table.setRows(new String[][] { { "Button", "Actions", "Enter / Space", "Ready" }, { "Text field", "Inputs", "Full editing", "Ready" },
            { "Code editor", "Workspace", "IDE shortcuts", "Ready" }, { "Dialog", "Feedback", "Esc / Tab", "Ready" } });
        table.onSelection(row -> ui.overlays().toast(row[0] + " selected", UiOverlays.Tone.INFO)); panel.add(table).growX().minWidth(0); return panel;
    }

    private Table dataTableComponentDemo() {
        Table demo = new Table();
        UiDataTable table = new UiDataTable(ui, "Component", "Category", "Status").weights(3, 2, 1);
        table.setName("demo-data-table");
        table.setRows(new String[][] {
            { "Breadcrumb", "Navigation", "Ready" },
            { "Pagination", "Navigation", "Ready" },
            { "Timeline", "Display", "New" }
        });
        table.onSelection(row -> ui.overlays().toast(row[0] + " selected", UiOverlays.Tone.INFO));
        demo.add(table).growX().minWidth(0);
        return demo;
    }

    private void buildEditor(Table body) {
        pageHeading(body, "Code editor", "A real editing workspace, powered by gdx-code-editor.", "Java");
        if (editor == null) {
            editor = new UiCodeEditor(ui); editor.setName("code-editor"); editor.setFileName("HelloApplication.java");
            editor.onSave(this::saveCode);
            editor.setText(Gdx.app.getPreferences("GdxUI.workspace").getString("editor", "package demo;\n\nimport com.lzt841.gdxui.*;\nimport com.lzt841.gdxui.widget.*;\n\n/** Build something that feels right. */\npublic class HelloApplication extends UiApplication {\n\n    @Override\n    protected void build(UiContext ui, UiStage stage) {\n        UiPanel window = new UiPanel(ui);\n        window.setFillParent(true);\n\n        UiButton button = new UiButton(ui, \"Hello, world!\");\n        button.onClick(() -> ui.overlays().toast(\"Welcome to GdxUI\"));\n        window.add(button).pad(32);\n\n        stage.addActor(window);\n    }\n}\n"));
        }
        editor.toFront();
        editor.refreshTheme(); body.add(editor).growX().minWidth(0).height(Math.max(380, Math.min(560, ui.stage().getHeight() - 240))); body.row();
        body.add(muted("Ctrl+F find   /   Ctrl+Z undo   /   Tab indent   /   Ctrl+Tab move focus   /   Ctrl+S save", 11).wrap(true)).growX().minWidth(0).left().padTop(16);
    }
    private void saveCode() {
        if (editor == null) return;
        Gdx.app.getPreferences("GdxUI.workspace").putString("editor", editor.getText()).flush(); editor.markSaved(); ui.overlays().toast("Code saved to local workspace");
    }
    private void buildThemeStudio(Table body) {
        pageHeading(body, "Theme studio", "One visual language, tuned to your application.", "Live theme");
        UiPanel appearance = new UiPanel(ui); appearance.pad(24);
        appearance.add(new UiLabel(ui, "Appearance", 18).medium()).left().growX(); appearance.row();
        appearance.add(muted("Choose the atmosphere for your workspace.", 12).wrap(true)).growX().minWidth(0).left().padTop(7).padBottom(20); appearance.row();
        UiTabs themes = new UiTabs(ui, "Light", "Dark"); themes.setSelected(ui.theme().dark ? "Dark" : "Light"); themes.onChange(value -> setDark("Dark".equals(value)));
        appearance.add(themes).left(); appearance.row();
        appearance.add(new UiSeparator(ui)).growX().padTop(23).padBottom(23); appearance.row();
        appearance.add(new UiLabel(ui, "Accent color", 13).medium()).left(); appearance.row();
        Table swatches = new Table();
        int swatchIndex = 0;
        for (String hex : new String[] { "7863E8", "477DEA", "138D80", "DD6A3D", "CF5D91" }) {
            if (phone() && swatchIndex == 4) swatches.row();
            swatches.add(new Swatch(Color.valueOf(hex))).size(phone() ? 44 : 35).padRight(phone() ? 8 : 13).padBottom(phone() ? 8 : 0);
            swatchIndex++;
        }
        appearance.add(swatches).left().padTop(14); appearance.row();
        appearance.add(new UiSeparator(ui)).growX().padTop(23).padBottom(23); appearance.row();
        Table motion = new Table(); motion.add(new UiLabel(ui, "Reduce motion", 13).medium()).growX().left();
        UiSwitch reduced = new UiSwitch(ui, ui.isReducedMotion()); reduced.onChange(value -> { ui.setReducedMotion(value); savePreferences(); }); motion.add(reduced);
        appearance.add(motion).growX(); body.add(appearance).growX().minWidth(0).padBottom(22); body.row();
        body.add(demoCard(new Demo("Preview", "Your theme is applied to every component immediately.", "Inputs", UiIcon.PALETTE, this::buttonsDemo, "ui.setTheme(UiTheme.dark())"))).growX().minWidth(0);
    }
    private void buildLayouts(Table body) {
        pageHeading(body, "Layouts", "Flexible surfaces for tools, dashboards and workspaces.", "Resizable");
        body.add(demoCard(new Demo("Multiple split panes", "", "Data display", UiIcon.LAYOUT, this::multiSplitDemo,
            "new UiMultiSplitPane(ui).add(files, 1).add(editor, 3).add(details, 1)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Weighted grid", "", "Data display", UiIcon.GRID, this::weightedGridDemo,
            "new UiWeightedGrid(ui, 2, 3).add(header, 0, 0, 2, 1).add(main, 0, 1, 1, 2)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Dock layout", "", "Data display", UiIcon.LAYOUT, this::dockLayoutDemo,
            "new UiDockLayout(ui).add(tools, UiDockLayout.Edge.TOP).add(content)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Scale box", "", "Data display", UiIcon.LAYOUT, this::scaleBoxDemo,
            "new UiScaleBox(ui, canvas).contentSize(400, 220)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Button bar", "", "Data display", UiIcon.LAYOUT, this::buttonBarDemo,
            "new UiButtonBar(ui).equalWidth(true).add(cancel).add(save)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Radial layout", "", "Data display", UiIcon.LAYOUT, this::radialLayoutDemo,
            "new UiRadialLayout(ui).startAngle(90).add(action)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Responsive layout", "", "Data display", UiIcon.LAYOUT, this::responsiveLayoutDemo,
            "new UiResponsiveLayout(ui).add(\"compact\", 0, compact).add(\"wide\", 420, wide)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Uniform grid", "", "Data display", UiIcon.GRID, this::uniformGridDemo,
            "new UiUniformGrid(ui, 3).gap(8).add(first).add(second)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Anchor layout", "", "Data display", UiIcon.LAYOUT, this::anchorLayoutDemo,
            "new UiAnchorLayout(ui).add(content).anchors(content, 0, 0, 1, 1)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Constrained box", "", "Data display", UiIcon.LAYOUT, this::constrainedBoxDemo,
            "new UiConstrainedBox(ui).maxWidth(280).actor(content)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Deck layout", "", "Data display", UiIcon.LAYOUT, this::deckLayoutDemo,
            "new UiDeckLayout(ui).add(\"draft\", draft).add(\"preview\", preview)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Border layout", "", "Data display", UiIcon.LAYOUT, this::borderLayoutDemo,
            "new UiBorderLayout(ui).top(toolbar).left(sidebar).center(content)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Spanning grid", "", "Data display", UiIcon.GRID, this::spanningGridDemo,
            "new UiGridLayout(ui).columns(3).add(header, 3).add(first).add(second, 2)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Masonry layout", "", "Data display", UiIcon.LAYOUT, this::masonryDemo,
            "new UiMasonryLayout(ui).minColumnWidth(140).maxColumns(3).add(card)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Responsive grid", "", "Data display", UiIcon.GRID, this::responsiveGridDemo,
            "new UiResponsiveGrid(ui).minColumnWidth(150).maxColumns(3).gap(12)"))).growX().minWidth(0).padBottom(20); body.row();
        body.add(demoCard(new Demo("Wrapping layout", "", "Data display", UiIcon.LAYOUT, this::wrappingDemo,
            "new UiWrapLayout(ui).gap(8).align(SPACE_BETWEEN)"))).growX().minWidth(0).padBottom(20); body.row();
        UiPanel navigator = new UiPanel(ui); navigator.pad(18);
        navigator.add(new UiLabel(ui, "EXPLORER", 10).medium()).left().growX().padBottom(16); navigator.row();
        for (String item : new String[] { "src", "  Main.java", "  AppConfig.java", "assets", "  fonts", "  icons" }) {
            Table row = new Table(); row.add(new IconWidget(item.endsWith("java") ? UiIcon.FILE : UiIcon.FOLDER, false)).size(14).padRight(8);
            row.add(new UiLabel(ui, item, 12)).growX().left(); navigator.add(row).growX().padBottom(15); navigator.row();
        }
        navigator.add().growY();
        UiPanel content = new UiPanel(ui); content.pad(24);
        content.add(new UiLabel(ui, "A little room to build.", 23).medium().wrap(true)).left().growX().minWidth(0); content.row();
        content.add(muted("Drag the divider to resize the workspace panes.\nLayouts use logical pixels and resize with your window.", 13).wrap(true)).growX().left().padTop(12).padBottom(26); content.row();
        content.add(buttonsDemo()).left(); content.row(); content.add().growY();
        if (phone()) {
            body.add(navigator).height(260).growX().minWidth(0); body.row();
            body.add(content).height(340).growX().minWidth(0).padTop(16); body.row();
        } else {
            body.add(new UiSplitPane(ui, navigator, content).ratio(.27f).minimumPaneWidth(170)).height(370).growX().minWidth(0); body.row();
        }
        body.add(dataDemo()).growX().minWidth(0).padTop(24);
    }

    private void buildGraphStudio(Table body) {
        if (phone()) {
            // The editor surface is the primary content on a small screen.
            // Keep the gallery's unrelated project action out of this workspace.
            body.add(new UiLabel(ui, "Canvas & graphs", 23).medium()).growX().left().padBottom(6); body.row();
            body.add(muted("Edit with a double tap or the touch command menu.", 12).wrap(true))
                .growX().minWidth(0).left().padBottom(14); body.row();
        } else {
            pageHeading(body, "Canvas & graphs", "Zoomable workspaces for node-based tools, diagrams and freeform UI.", "Touch + mouse");
        }
        UiTabs modes = new UiTabs(ui, "Node graph", "Flowchart", "Workflow", "Mind map", "Free canvas");
        modes.setName("demo-graph-mode");
        modes.setSelected(graphView);
        modes.onChange(value -> { graphView = value; rebuildPage(); });
        body.add(modes).growX().minWidth(0).left().padBottom(18); body.row();

        if ("Workflow".equals(graphView)) {
            buildWorkflowStudio(body);
        } else if ("Flowchart".equals(graphView)) {
            UiFlowChart flow = new UiFlowChart(ui);
            flow.setName("demo-flowchart");
            UiNodeGraph.Node start = flow.addStep("start", "Start", UiFlowChart.Kind.START_END);
            UiNodeGraph.Node input = flow.addStep("input", "Read request", UiFlowChart.Kind.INPUT_OUTPUT);
            UiNodeGraph.Node validate = flow.addStep("validate", "Valid input?", UiFlowChart.Kind.DECISION);
            UiNodeGraph.Node process = flow.addStep("process", "Process request", UiFlowChart.Kind.PROCESS);
            UiNodeGraph.Node finish = flow.addStep("finish", "Return response", UiFlowChart.Kind.INPUT_OUTPUT);
            UiNodeGraph.Node failed = flow.addStep("failed", "Show validation error", UiFlowChart.Kind.PROCESS);
            flow.connectSteps(start, input, "begin");
            flow.connectSteps(input, validate, "");
            flow.connectSteps(validate, process, "yes");
            flow.connectSteps(validate, failed, "no");
            flow.connectSteps(process, finish, "");
            flow.setName("demo-flowchart");
            Table flowTools = new Table();
            UiButton arrange = new UiButton(ui, "Arrange", UiButton.Variant.SECONDARY).onClick(flow::arrangeFlow);
            UiButton undo = new UiButton(ui, "Undo", UiButton.Variant.GHOST).onClick(flow::undo);
            UiButton redo = new UiButton(ui, "Redo", UiButton.Variant.GHOST).onClick(flow::redo);
            UiButton fit = new UiButton(ui, "Fit view", UiButton.Variant.SECONDARY).onClick(flow::fitToContent);
            if (phone()) {
                flowTools.add(arrange).growX().height(44).padRight(6);
                flowTools.add(undo).width(64).height(44).padRight(6);
                flowTools.add(redo).width(64).height(44).padRight(6);
                flowTools.add(fit).width(82).height(44);
            } else {
                flowTools.add(muted("Layout and history", 11)).growX().left();
                flowTools.add(arrange).width(92).height(36).padRight(6);
                flowTools.add(undo).width(64).height(36).padRight(6);
                flowTools.add(redo).width(64).height(36).padRight(6);
                flowTools.add(fit).width(88).height(36);
            }
            body.add(flowTools).growX().padBottom(10); body.row();
            graphDetailTools(body, graphEditTools(flow), canvasOptions(flow));
            body.add(flow).growX().height(470).minWidth(0); body.row();
            body.add(muted(ui.tr("graph.flowHelp"), 11).wrap(true)).growX().minWidth(0).left().padTop(12);
        } else if ("Mind map".equals(graphView)) {
            UiMindMap mindMap = new UiMindMap(ui);
            mindMap.setName("demo-mind-map");
            UiMindMap.MindNode root = mindMap.addRoot("product", "Product vision");
            root.note = "A shared direction";
            UiMindMap.MindNode experience = mindMap.addChild(root, "experience", "User experience");
            UiMindMap.MindNode platform = mindMap.addChild(root, "platform", "Platform quality");
            mindMap.addChild(experience, "accessibility", "Accessible controls").note = "Touch and mouse";
            mindMap.addChild(experience, "localization", "Localization").note = "Regional content";
            mindMap.addChild(platform, "rendering", "Crisp rendering").note = "Fast and readable";
            mindMap.addChild(platform, "workflow", "Workflow tools").note = "Undo and redo";
            mindMap.fitToContent();

            Table mindMapTools = new Table();
            if (!phone()) mindMapTools.add(muted("Select · drag · Tab adds a child · Enter adds a sibling", 11).wrap(true))
                .left().growX().minWidth(0).padRight(12);
            UiSelect layout = new UiSelect(ui, "Left to right", "Top to bottom");
            layout.setName("demo-mind-map-layout");
            layout.setSelected("Left to right");
            layout.onChange(value -> mindMap.arrange("Top to bottom".equals(value)
                ? UiMindMap.Layout.TOP_TO_BOTTOM : UiMindMap.Layout.LEFT_TO_RIGHT));
            UiSelect spacing = new UiSelect(ui, "Roomy tree", "Compact tree");
            spacing.setName("demo-mind-map-spacing");
            spacing.setSelected("Roomy tree");
            spacing.onChange(value -> {
                if ("Compact tree".equals(value)) mindMap.layoutSpacing(220, 20, 48).nodeSize(220, 184, 64);
                else mindMap.layoutSpacing(300, 28, 76).nodeSize(240, 200, 72);
            });
            mindMapTools.add(layout).prefWidth(phone() ? 126 : 150).maxWidth(phone() ? 126 : 150)
                .minWidth(0).growX().height(phone() ? 44 : 36).padRight(6);
            mindMapTools.add(spacing).prefWidth(phone() ? 126 : 142).maxWidth(phone() ? 126 : 142)
                .minWidth(0).growX().height(phone() ? 44 : 36).padRight(6);
            if (!phone()) {
                mindMapTools.add(new UiButton(ui, "Undo", UiButton.Variant.SECONDARY).onClick(mindMap::undo))
                    .width(66).height(36).padRight(6);
                mindMapTools.add(new UiButton(ui, "Redo", UiButton.Variant.SECONDARY).onClick(mindMap::redo))
                    .width(66).height(36).padRight(6);
            }
            mindMapTools.add(new UiButton(ui, "Fit view", UiButton.Variant.SECONDARY).onClick(mindMap::fitToContent))
                .width(phone() ? 74 : 82).height(phone() ? 44 : 36);
            body.add(mindMapTools).growX().padBottom(10); body.row();
            Table mindMapEditing = editActions(
                new String[]{ui.tr("graph.addRoot"), ui.tr("graph.addChild"), ui.tr("graph.addSibling"), ui.tr("graph.editNode"), ui.tr("graph.delete")},
                new Runnable[]{() -> mindMap.createRoot(mindMap.worldX(mindMap.getWidth() * .5f), mindMap.worldY(mindMap.getHeight() * .5f)),
                    mindMap::createChild, mindMap::createSibling, mindMap::editSelection, mindMap::removeSelection});
            Table mindMapStructure = editActions(
                new String[]{ui.tr("graph.promote"), ui.tr("graph.indent"), ui.tr("graph.moveUp"), ui.tr("graph.moveDown"), ui.tr("graph.makeRoot")},
                new Runnable[]{mindMap::promoteSelection, mindMap::indentSelection, mindMap::moveSelectionEarlier,
                    mindMap::moveSelectionLater, mindMap::makeSelectionRoots});
            if (phone()) {
                Table history = new Table();
                history.add(new UiButton(ui, "Undo", UiButton.Variant.SECONDARY).onClick(mindMap::undo)).width(74).height(44).padRight(8);
                history.add(new UiButton(ui, "Redo", UiButton.Variant.SECONDARY).onClick(mindMap::redo)).width(74).height(44);
                graphDetailTools(body, mindMapEditing, mindMapStructure, canvasOptions(mindMap), history);
            } else graphDetailTools(body, mindMapEditing, mindMapStructure, canvasOptions(mindMap));
            body.add(mindMap).growX().height(470).minWidth(0); body.row();
            body.add(muted(ui.tr("graph.mindMapHelp"), 11).wrap(true)).growX().minWidth(0).left().padTop(12);
        } else if ("Free canvas".equals(graphView)) {
            // Keep the canvas example editable instead of painting immutable
            // demonstration cards that look interactive but cannot be changed.
            UiNodeGraph canvas = new UiNodeGraph(ui);
            canvas.addNode("note", "Start here", "Double-click to edit this card", 30, 45).size(190, 92);
            canvas.addNode("shape", "Editable canvas", "Move, resize, duplicate", 275, 45).size(190, 92).color(ui.theme().success);
            canvas.addNode("decision", "Decision", "", 520, 45).shape(UiNodeGraph.Shape.DECISION).size(150, 92);
            canvas.setName("demo-free-canvas");
            canvas.fitToContent();
            graphDetailTools(body, graphEditTools(canvas), canvasOptions(canvas));
            body.add(canvas).growX().height(470).minWidth(0); body.row();
            body.add(muted("Create, rename, duplicate, resize and delete shapes. Drag empty space to select; Space/middle-drag pans. On touch, long-press for commands and pinch to zoom.", 11).wrap(true)).growX().minWidth(0).left().padTop(12);
        } else {
            UiNodeGraph graph = new UiNodeGraph(ui);
            graph.setName("demo-node-graph");
            UiNodeGraph.Node source = graph.addNode("source", "Input", "Receive events", 0, 100).color(Color.valueOf("477DEA"));
            source.size(156, 72);
            UiNodeGraph.Node transform = graph.addNode("transform", "Transform", "Normalize data", 170, 100).size(156, 72);
            UiNodeGraph.Node output = graph.addNode("output", "Output", "Publish result", 340, 100).size(156, 72).color(Color.valueOf("138D80"));
            UiNodeGraph.Node cache = graph.addNode("cache", "Cache", "Reuse recent values", 170, -35).size(156, 72).color(Color.valueOf("DD8A37"));
            graph.connect(source, transform, "new event");
            graph.connect(transform, output, "ready");
            graph.connect(source, cache, "optional");
            graph.connect(cache, output, "cached");
            graph.fitToContent();
            Table graphTools = new Table();
            if (!phone()) graphTools.add(muted("Drag nodes · click to connect", 11).wrap(true))
                .left().growX().minWidth(0).padRight(12);
            if (!phone()) graphTools.add(new UiLabel(ui, "Connect", 11).medium()).padLeft(16).padRight(7);
            UiSwitch connect = new UiSwitch(ui, false);
            connect.onChange(graph::connectMode);
            UiButton arrange = new UiButton(ui, "Arrange", UiButton.Variant.SECONDARY).onClick(graph::arrangeGrid);
            UiButton undo = new UiButton(ui, "Undo", UiButton.Variant.GHOST).onClick(graph::undo);
            UiButton redo = new UiButton(ui, "Redo", UiButton.Variant.GHOST).onClick(graph::redo);
            UiButton fit = new UiButton(ui, "Fit view", UiButton.Variant.SECONDARY).onClick(graph::fitToContent);
            if (phone()) {
                graphTools.add(new UiLabel(ui, "Connect", 11).medium()).padRight(5);
                graphTools.add(connect).size(44, 44).padRight(8);
                graphTools.add(fit).width(82).height(44).padRight(5);
                graphTools.add(arrange).width(86).height(44);
                graphTools.row();
                graphTools.add(undo).width(74).height(42).padRight(6).padTop(5);
                graphTools.add(redo).width(74).height(42).padTop(5);
            } else {
                graphTools.add(connect).size(38, 24).padRight(12);
                graphTools.add(arrange).width(92).height(36).padRight(6);
                graphTools.add(undo).width(64).height(36).padRight(6);
                graphTools.add(redo).width(64).height(36).padRight(6);
                graphTools.add(fit).width(88).height(36);
            }
            body.add(graphTools).growX().padBottom(10); body.row();
            graphDetailTools(body, graphEditTools(graph), canvasOptions(graph));
            body.add(graph).growX().height(470).minWidth(0); body.row();
            body.add(muted(ui.tr("graph.pathHelp"), 11).wrap(true)).growX().minWidth(0).left().padTop(12);
        }
    }

    /** A complete, runnable workflow sample that demonstrates validation, execution and history. */
    private void buildWorkflowStudio(Table body) {
        UiWorkflow workflow = new UiWorkflow(ui);
        workflow.setName("demo-workflow");
        UiWorkflow.Step start = workflow.addStep("start", "Receive request", UiWorkflow.StepType.START, 0, 92);
        UiWorkflow.Step validate = workflow.addStep("validate", "Validate", UiWorkflow.StepType.DECISION, 190, 92);
        UiWorkflow.Step publish = workflow.addStep("publish", "Publish", UiWorkflow.StepType.TASK, 410, 150);
        UiWorkflow.Step reject = workflow.addStep("reject", "Reject", UiWorkflow.StepType.TASK, 410, 25);
        UiWorkflow.Step finish = workflow.addStep("finish", "Complete", UiWorkflow.StepType.END, 635, 92);
        workflow.connect(start, validate, "");
        workflow.connect(validate, publish, "valid");
        workflow.connect(validate, reject, "invalid");
        workflow.connect(publish, finish, "");
        workflow.connect(reject, finish, "");
        workflow.fitToContent();

        final UiLabel status = muted("Ready to validate", 11);
        UiSelect spacing = new UiSelect(ui, "Balanced layout", "Compact layout");
        spacing.setName("demo-workflow-spacing");
        spacing.setSelected("Balanced layout");
        spacing.onChange(value -> workflow.layoutSpacing(
            "Compact layout".equals(value) ? 72 : 104,
            "Compact layout".equals(value) ? 28 : 44));
        Table tools = new Table();
        if (!phone()) tools.add(muted("Edit nodes · connect ports · run the sample", 11).wrap(true))
            .left().growX().minWidth(0).padRight(12);
        UiButton validateButton = new UiButton(ui, "Validate", UiButton.Variant.SECONDARY).icon(UiIcon.CHECK);
        validateButton.onClick(() -> {
            java.util.List<String> errors = workflow.validateWorkflow();
            status.setText(errors.isEmpty() ? "Workflow is valid" : errors.get(0));
            ui.requestRendering();
        });
        UiButton run = new UiButton(ui, "Run valid path", UiButton.Variant.PRIMARY).icon(UiIcon.PLAY);
        run.onClick(() -> {
            if (!workflow.startRun()) { status.setText("Fix validation errors before running"); return; }
            workflow.complete(start, "");
            workflow.complete(validate, "valid");
            workflow.complete(publish, "");
            workflow.complete(finish, "");
            status.setText("Valid outcome submitted · execution state is shown on the canvas");
            ui.requestRendering();
        });
        UiButton reset = new UiButton(ui, "Reset run", UiButton.Variant.SECONDARY).icon(UiIcon.REFRESH);
        reset.onClick(() -> { workflow.resetRun(); status.setText("Run state reset"); ui.requestRendering(); });
        if (!phone()) {
            tools.add(validateButton).width(98).height(36).padRight(7);
            tools.add(run).width(124).height(36).padRight(7);
            tools.add(reset).width(106).height(36).padRight(7);
            tools.add(new UiButton(ui, "Undo", UiButton.Variant.GHOST).onClick(workflow::undo)).width(62).height(36).padRight(4);
            tools.add(new UiButton(ui, "Redo", UiButton.Variant.GHOST).onClick(workflow::redo)).width(62).height(36);
        } else {
            Table actions = new Table();
            actions.add(validateButton).growX().height(44).padRight(6);
            actions.add(run).growX().height(44).padRight(6);
            actions.add(reset).growX().height(44);
            tools.add(actions).growX(); tools.row();
            Table history = new Table();
            history.add(new UiButton(ui, "Undo", UiButton.Variant.GHOST).onClick(workflow::undo)).width(72).height(42).padRight(6);
            history.add(new UiButton(ui, "Redo", UiButton.Variant.GHOST).onClick(workflow::redo)).width(72).height(42);
            tools.add(history).left().padTop(5);
        }
        body.add(tools).growX().padBottom(8); body.row();
        Table workflowEditing = editActions(
            new String[]{ui.tr("graph.addTask"), ui.tr("graph.addDecision"), ui.tr("graph.editNode"), ui.tr("graph.connect"), ui.tr("graph.delete")},
            new Runnable[]{() -> workflow.createStep(UiWorkflow.StepType.TASK, workflow.worldX(workflow.getWidth() * .5f), workflow.worldY(workflow.getHeight() * .5f)),
                () -> workflow.createStep(UiWorkflow.StepType.DECISION, workflow.worldX(workflow.getWidth() * .5f), workflow.worldY(workflow.getHeight() * .5f)),
                workflow::editSelection, workflow::connectSelection, workflow::removeSelection});
        Table settings = new Table();
        settings.add(new UiLabel(ui, "Auto-layout", 11).medium()).padRight(8);
        settings.add(spacing).width(phone() ? 142 : 160).height(phone() ? 44 : 36).padRight(10);
        graphDetailTools(body, workflowEditing, settings, canvasOptions(workflow));
        body.add(status).growX().minWidth(0).left().padBottom(10); body.row();
        body.add(workflow).growX().height(phone() ? 390 : 470).minWidth(0); body.row();
        body.add(muted("Touch or mouse: drag steps, pan empty space, pinch or Ctrl/Cmd + wheel to zoom. Run the valid branch to preview execution state; Undo and Redo track graph edits.", 11)
            .wrap(true)).growX().minWidth(0).left().padTop(10);
    }

    /** Expose every edit command without pushing the mobile canvas below the fold. */
    private void graphDetailTools(Table body, Actor... sections) {
        if (phone()) {
            Table details = new Table(); details.pad(8);
            for (Actor section : sections) {
                details.add(section).growX().minWidth(0).left().padBottom(8); details.row();
            }
            UiAccordion tools = new UiAccordion(ui, ui.tr("graph.tools"), details, false);
            tools.setName("demo-graph-tools");
            body.add(tools).growX().minWidth(0).padBottom(10); body.row();
        } else {
            for (Actor section : sections) {
                body.add(section).growX().minWidth(0).left().padBottom(8); body.row();
            }
        }
    }

    private Table canvasOptions(final UiCanvas canvas) {
        Table options = new Table();
        float height = phone() ? 44 : 34;
        options.add(new UiLabel(ui, "View", 11).medium()).padRight(8);
        options.add(new UiButton(ui, "", UiButton.Variant.SECONDARY).icon(UiIcon.MINUS).accessibleName("Zoom out")
            .onClick(canvas::zoomOut)).size(height).padRight(4);
        options.add(new UiButton(ui, "", UiButton.Variant.SECONDARY).icon(UiIcon.PLUS).accessibleName("Zoom in")
            .onClick(canvas::zoomIn)).size(height).padRight(10);
        options.add(new UiLabel(ui, "Grid", 11).medium()).padRight(6);
        UiSwitch grid = new UiSwitch(ui, canvas.isGridVisible());
        grid.accessibleName("Show canvas grid");
        grid.onChange(canvas::gridVisible);
        options.add(grid).size(phone() ? 44 : 38, height);
        if (canvas instanceof UiNodeGraph || canvas instanceof UiWorkflow || canvas instanceof UiMindMap) {
            if (phone()) options.row();
            options.add(new UiLabel(ui, ui.tr("graph.boxSelect"), 11)).colspan(phone() ? 3 : 1)
                .left().padLeft(phone() ? 0 : 10).padRight(5);
            UiSwitch boxSelect = new UiSwitch(ui, false);
            boxSelect.onChange(value -> {
                if (canvas instanceof UiNodeGraph) ((UiNodeGraph)canvas).frameSelectionMode(value);
                else if (canvas instanceof UiWorkflow) ((UiWorkflow)canvas).frameSelectionMode(value);
                else ((UiMindMap)canvas).frameSelectionMode(value);
            });
            options.add(boxSelect).colspan(phone() ? 2 : 1).left().size(phone() ? 44 : 38, height);
        }
        options.add().growX();
        return options;
    }

    private Table graphEditTools(UiNodeGraph graph) {
        return editActions(new String[]{ui.tr("graph.addNode"), ui.tr("graph.editNode"), ui.tr("graph.duplicate"), ui.tr("graph.delete"), ui.tr("graph.resetPath")},
            new Runnable[]{() -> graph.addNodeAt(graph.worldX(graph.getWidth() * .5f), graph.worldY(graph.getHeight() * .5f)),
                graph::editSelection, graph::duplicateSelection, graph::removeSelection, graph::resetSelectedEdgePath});
    }

    private Table editActions(String[] labels, Runnable[] actions) {
        Table tools = new Table();
        int columns = phone() ? 2 : labels.length;
        for (int i = 0; i < labels.length; i++) {
            if (i > 0 && i % columns == 0) tools.row();
            tools.add(new UiButton(ui, labels[i], UiButton.Variant.SECONDARY).onClick(actions[i]))
                .growX().minWidth(0).height(phone() ? 44 : 36).padRight(6).padBottom(5);
        }
        return tools;
    }

    private void buildChartsStudio(Table body) {
        pageHeading(body, "Charts", "Fast, theme-aware chart views for dashboards and analytics.", "13 chart types");
        final ChartView chart = new ChartView(ui);
        final String[] types = { "Line", "Area", "Bar", "Stacked bar", "Pie", "Donut", "Scatter", "Radar", "Gauge", "Funnel", "Heatmap", "Candlestick", "Box plot" };
        UiSelect type = new UiSelect(ui, types);
        type.setName("demo-chart-type");
        type.setSelected("Line");
        type.onChange(label -> setSampleChart(chart, chartType(label)));
        Table toolbar = new Table();
        toolbar.add(new UiLabel(ui, "Chart type", 12).medium()).left().padRight(10);
        toolbar.add(type).width(phone() ? 170 : 190).height(phone() ? 44 : 36).left();
        if (!phone()) {
            toolbar.add().growX();
            toolbar.add(muted("Hover or touch data to inspect values", 11));
        }
        body.add(toolbar).growX().padBottom(15); body.row();
        final int[] revision = {0};
        body.add(editActions(new String[]{"Update data", "Replay animation"}, new Runnable[]{() -> {
            revision[0]++;
            updateChartData(chart, revision[0]);
        }, chart::replayAnimation})).growX().minWidth(0).left().padBottom(8); body.row();
        setSampleChart(chart, ChartType.LINE);
        body.add(chart).growX().height(430).minWidth(0); body.row();
        body.add(muted("The chart layer covers common dashboard chart families and keeps rendering inside the shared Scene2D batch.", 11).wrap(true)).growX().minWidth(0).left().padTop(12);
    }

    private void updateChartData(ChartView chart, int revision) {
        for (com.lzt841.gdxui.chart.ChartSeries item : chart.getSeries()) {
            for (int row = 0; row < item.size(); row++) {
                float factor = 1 + .18f * (float)Math.sin(revision * 1.7 + row * .9);
                int dimensions = item.dimensions(row);
                for (int dimension = 0; dimension < dimensions; dimension++) {
                    // Preserve structural coordinates, bounds and sorted OHLC
                    // or boxplot tuples while changing actual magnitudes.
                    if (chart.getType() == ChartType.HEATMAP && dimension < 2
                        || chart.getType() == ChartType.GAUGE && dimension > 0) continue;
                    float value = item.value(row, dimension) * factor;
                    if (chart.getType() == ChartType.GAUGE) value = Math.max(0, Math.min(100, value));
                    item.setValue(row, dimension, value);
                }
            }
        }
    }

    private ChartType chartType(String label) {
        if ("Area".equals(label)) return ChartType.AREA;
        if ("Bar".equals(label)) return ChartType.BAR;
        if ("Stacked bar".equals(label)) return ChartType.STACKED_BAR;
        if ("Pie".equals(label)) return ChartType.PIE;
        if ("Donut".equals(label)) return ChartType.DONUT;
        if ("Scatter".equals(label)) return ChartType.SCATTER;
        if ("Radar".equals(label)) return ChartType.RADAR;
        if ("Gauge".equals(label)) return ChartType.GAUGE;
        if ("Funnel".equals(label)) return ChartType.FUNNEL;
        if ("Heatmap".equals(label)) return ChartType.HEATMAP;
        if ("Candlestick".equals(label)) return ChartType.CANDLESTICK;
        if ("Box plot".equals(label)) return ChartType.BOXPLOT;
        return ChartType.LINE;
    }

    private void setSampleChart(ChartView chart, ChartType type) {
        chart.clearSeries().type(type).stacked(false).legendVisible(true).gridVisible(true).valuesVisible(false)
            .categories("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun");
        if (type == ChartType.SCATTER) {
            chart.title("Response time vs. concurrent sessions");
            chart.addSeries("Region A", new float[][] { { 20, 72 }, { 40, 88 }, { 50, 95 }, { 70, 123 }, { 90, 148 }, { 110, 172 } });
            chart.addSeries("Region B", new float[][] { { 10, 69 }, { 30, 81 }, { 60, 98 }, { 80, 114 }, { 100, 145 }, { 120, 169 } });
        } else if (type == ChartType.RADAR) {
            chart.title("Product experience score (0 - 100)");
            chart.categories("Quality", "Speed", "Value", "Support", "Ease");
            chart.addSeries("Current", new float[][] { { 82, 66, 74, 58, 91 } });
            chart.addSeries("Target", new float[][] { { 68, 85, 62, 82, 70 } }).color(Color.valueOf("23A477"));
        } else if (type == ChartType.GAUGE) {
            chart.title("Release readiness (%)").legendVisible(false);
            chart.addSeries("Readiness", new float[][] { { 72, 0, 100 } });
        } else if (type == ChartType.FUNNEL) {
            chart.title("Checkout conversion · people").categories("Visited", "Product viewed", "Added to cart", "Checkout", "Purchased")
                .legendVisible(false);
            chart.addSeries("People", 12000, 8900, 5600, 3200, 2400);
        } else if (type == ChartType.PIE || type == ChartType.DONUT) {
            chart.title(type == ChartType.PIE ? "Acquisition channels · share of sessions" : "Acquisition channels · session mix")
                .categories("Organic", "Direct", "Referral", "Social").valuesVisible(true);
            chart.addSeries("Sessions", 42, 28, 18, 12);
        } else if (type == ChartType.HEATMAP) {
            chart.title("Sessions by weekday and time block").valuesVisible(true);
            chart.categories("Mon", "Tue", "Wed", "Thu", "Fri").rowCategories("Morning", "Afternoon", "Evening");
            chart.addSeries("Sessions", new float[][] {
                { 0, 0, 18 }, { 1, 0, 27 }, { 2, 0, 36 }, { 3, 0, 21 }, { 4, 0, 42 },
                { 0, 1, 28 }, { 1, 1, 41 }, { 2, 1, 52 }, { 3, 1, 34 }, { 4, 1, 60 },
                { 0, 2, 14 }, { 1, 2, 33 }, { 2, 2, 47 }, { 3, 2, 26 }, { 4, 2, 54 }
            });
        } else if (type == ChartType.CANDLESTICK) {
            chart.title("Daily market price · open / close / low / high");
            chart.addSeries("Market", new float[][] {
                { 42, 49, 38, 53 }, { 49, 46, 43, 55 }, { 46, 57, 44, 61 },
                { 57, 54, 50, 60 }, { 54, 66, 52, 71 }, { 66, 63, 60, 69 }, { 63, 74, 61, 78 }
            });
        } else if (type == ChartType.BOXPLOT) {
            chart.title("Request latency by service · milliseconds").categories("Auth", "Search", "Catalog", "Orders", "Billing");
            chart.addSeries("Spread", new float[][] {
                { 4, 8, 12, 18, 22 }, { 6, 11, 14, 19, 24 }, { 3, 9, 13, 20, 26 },
                { 5, 12, 17, 22, 28 }, { 7, 10, 15, 21, 25 }
            });
        } else if (type == ChartType.STACKED_BAR) {
            chart.title("Requests by platform · thousands");
            chart.addSeries("Desktop", 12, 19, 14, 24, 21, 29, 26);
            chart.addSeries("Mobile", 8, 12, 11, 17, 18, 21, 19).color(Color.valueOf("23A477"));
            chart.addSeries("Tablet", 3, 4, 3, 5, 4, 6, 5).color(Color.valueOf("2587C8"));
        } else if (type == ChartType.BAR) {
            chart.title("New signups · current vs. previous week").valuesVisible(true);
            chart.addSeries("This week", 12, 19, 14, 24, 21, 29, 26);
            chart.addSeries("Last week", 8, 12, 11, 17, 18, 21, 19).color(Color.valueOf("23A477"));
        } else if (type == ChartType.AREA) {
            chart.title("Network traffic · MB per hour").categories("06:00", "09:00", "12:00", "15:00", "18:00", "21:00", "00:00");
            chart.addSeries("Download", 12, 19, 14, 24, 21, 29, 26);
            chart.addSeries("Upload", 8, 12, 11, 17, 18, 21, 19).color(Color.valueOf("23A477"));
        } else {
            chart.title("Active users · current vs. previous week");
            chart.addSeries("This week", 12, 19, 14, 24, 21, 29, 26);
            chart.addSeries("Last week", 8, 12, 11, 17, 18, 21, 19).color(Color.valueOf("23A477"));
        }
    }
    private void buildGettingStarted(Table body) {
        pageHeading(body, "Getting started", "A small API. A complete application foundation.", "Java 8+");
        UiPanel guide = new UiPanel(ui); guide.pad(25);
        guide.add(new UiLabel(ui, "1. Create your application", 18).medium()).left().growX(); guide.row();
        guide.add(muted("Extend UiApplication. It owns the stage, input routing and resource lifecycle.", 13).wrap(true)).growX().left().padTop(10).padBottom(23); guide.row();
        guide.add(new UiLabel(ui, "2. Compose your interface", 18).medium()).left().growX(); guide.row();
        guide.add(muted("Use familiar Table layouts with custom GdxUI controls. No Skin JSON is required.", 13).wrap(true)).growX().left().padTop(10).padBottom(23); guide.row();
        guide.add(new UiLabel(ui, "3. Make it yours", 18).medium()).left().growX(); guide.row();
        guide.add(muted("Choose a light or dark theme, supply your own fonts, and connect application actions.", 13).wrap(true)).growX().left().padTop(10).padBottom(23); guide.row();
        guide.add(new UiButton(ui, "Explore the editor", UiButton.Variant.PRIMARY).icon(UiIcon.ARROW_RIGHT).onClick(() -> showPage("Code editor"))).left();
        body.add(guide).growX().minWidth(0).padBottom(24); body.row();
        UiPanel shortcuts = new UiPanel(ui); shortcuts.pad(24);
        shortcuts.add(new UiLabel(ui, "Keyboard shortcuts", 16).medium()).left().growX(); shortcuts.row();
        shortcuts.add(muted("Tab / Shift+Tab     Move between controls\nEnter / Space        Activate the focused control\nCtrl / Cmd + K      Search components\nCtrl / Cmd + N      New project\nEscape                  Close the top popup or dialog", 13)).left().padTop(15);
        body.add(shortcuts).growX();
    }

    private void newProject() {
        Table form = new Table(); form.add(new UiLabel(ui, "Project name", 12).medium()).left().growX().padBottom(8); form.row();
        UiTextField name = new UiTextField(ui, "My application"); name.setText(projectName); name.setName("new-project-name");
        form.add(name).growX().height(37);
        ui.overlays().dialog("Create a new project", "A fresh workspace for your next idea.", form, "Create project", () -> {
            projectName = name.getText().trim().isEmpty() ? "Untitled project" : name.getText().trim(); ui.overlays().toast("Created \"" + projectName + "\"");
        });
        ui.stage().setKeyboardFocus(name); name.selectAll();
    }
    private UiButton preferencesButton() {
        UiButton button = new UiButton(ui, "", UiButton.Variant.GHOST).icon(UiIcon.SETTINGS);
        button.accessibleName(ui.tr("settings.title"));
        button.onClick(this::showPreferences);
        ui.overlays().tooltip(button, ui.tr("settings.title"));
        return button;
    }

    /** Opens the live workspace preferences panel used by the showcase and embedders. */
    public void showPreferences() {
        Table content = new Table(); content.defaults().growX().minWidth(0);
        Table appearance = new Table(); appearance.defaults().minWidth(0);
        appearance.add(new UiLabel(ui, "", 13).medium().localize("settings.appearance")).growX().left();
        UiSwitch dark = new UiSwitch(ui, ui.theme().dark); dark.accessibleName("Use dark appearance");
        dark.onChange(value -> { setDark(value); savePreferences(); });
        appearance.add(dark); content.add(appearance).growX(); content.row();

        addMetricSlider(content, "settings.uiScale", .65f, 2.5f, .05f, ui.metrics().getUiScale(),
            value -> ui.metrics().setUiScale(value), null);
        addMetricSlider(content, "settings.fontScale", .75f, 2f, .05f, ui.metrics().getFontScale(),
            value -> ui.metrics().setFontScale(value), null);
        addMetricSlider(content, "settings.paddingScale", .5f, 2.5f, .05f, ui.metrics().getPaddingScale(),
            value -> {
                ui.metrics().setPaddingScale(value);
                if (spacingPreview != null) spacingPreview.pad(14);
            }, null);
        addMetricSlider(content, "settings.marginScale", .5f, 2.5f, .05f, ui.metrics().getMarginScale(),
            value -> {
                ui.metrics().setMarginScale(value);
                if (currentBody != null) currentBody.pad(ui.metrics().margin(compact ? 25 : 32));
                if (spacingPreview != null && spacingPreview.getParent() instanceof Table)
                    ((Table) spacingPreview.getParent()).pad(ui.metrics().margin(8));
            }, null);
        addMetricSlider(content, "settings.gapScale", .5f, 2.5f, .05f, ui.metrics().getSpacingScale(),
            value -> ui.metrics().setSpacingScale(value), null);

        Table languageRow = new Table(); languageRow.defaults().minWidth(0);
        languageRow.add(new UiLabel(ui, "", 12).localize("settings.language")).growX().left().padRight(12);
        UiSelect language = new UiSelect(ui, "English", "简体中文");
        language.setName("preferences-language");
        language.setSelected("zh".equals(ui.localization().getLocale().getLanguage()) ? "简体中文" : "English");
        language.onChange(value -> {
            ui.setLocale("简体中文".equals(value) ? "zh-CN" : "en");
            savePreferences();
        });
        languageRow.add(language).width(142).height(38);
        content.add(languageRow).growX().padTop(8); content.row();

        Table previewMargin = new Table(); previewMargin.defaults().minWidth(0); previewMargin.pad(ui.metrics().margin(8));
        UiPanel preview = new UiPanel(ui); preview.pad(14);
        preview.add(new UiLabel(ui, "Typography and layout preview", 12).medium().wrap(true)).growX().minWidth(0);
        previewMargin.add(preview).growX().minWidth(0);
        spacingPreview = preview;
        content.add(previewMargin).growX().padTop(10);

        String description = phone() ? "" : ui.tr("settings.description") + "\n" + ui.tr("settings.metricsHint");
        ui.overlays().dialog(ui.tr("settings.title"), description, content, ui.tr("settings.done"), null);
    }

    private void addMetricSlider(Table content, String labelKey, float min, float max, float step,
                                 float initial, Consumer<Float> apply, Consumer<Float> afterChange) {
        Table title = new Table();
        title.defaults().minWidth(0);
        UiLabel label = new UiLabel(ui, "", 12).localize(labelKey);
        UiLabel value = new UiLabel(ui, percent(initial), 11).color(ui.theme().muted);
        title.add(label).growX().left(); title.add(value).right();
        content.add(title).growX().padTop(8); content.row();
        UiSlider slider = new UiSlider(ui, min, max, step, initial);
        slider.setName("preferences-" + labelKey.substring(labelKey.lastIndexOf('.') + 1));
        slider.accessibleName(ui.tr(labelKey));
        slider.onChange(next -> {
            value.setText(percent(next));
            apply.accept(next);
            if (afterChange != null) afterChange.accept(next);
            savePreferences();
        });
        content.add(slider).growX().height(44).padBottom(3); content.row();
    }

    private static String percent(float value) { return Math.round(value * 100) + "%"; }

    private void restorePreferences() {
        if (Gdx.app == null) return;
        com.badlogic.gdx.Preferences preferences = Gdx.app.getPreferences("GdxUI");
        ui.metrics().setUiScale(preferences.getFloat("uiScale", 1f));
        ui.metrics().setFontScale(preferences.getFloat("fontScale", 1f));
        ui.metrics().setPaddingScale(preferences.getFloat("paddingScale", 1f));
        ui.metrics().setMarginScale(preferences.getFloat("marginScale", 1f));
        ui.metrics().setSpacingScale(preferences.getFloat("spacingScale", 1f));
        ui.setLocale(preferences.getString("language", "en"));
        ui.setReducedMotion(preferences.getBoolean("reducedMotion", false));
        if (preferences.getBoolean("dark", false))
            ui.setTheme(UiTheme.dark().withAccent(ui.theme().accent));
    }

    public void toggleTheme() { setDark(!ui.theme().dark); }
    private void setDark(boolean dark) {
        ui.setTheme(dark ? UiTheme.dark().withAccent(ui.theme().accent) : UiTheme.light().withAccent(ui.theme().accent));
        if (editor != null) editor.refreshTheme(); savePreferences();
    }
    private void savePreferences() {
        if (Gdx.app == null) return;
        Gdx.app.getPreferences("GdxUI")
            .putBoolean("dark", ui.theme().dark)
            .putBoolean("reducedMotion", ui.isReducedMotion())
            .putFloat("uiScale", ui.metrics().getUiScale())
            .putFloat("fontScale", ui.metrics().getFontScale())
            .putFloat("paddingScale", ui.metrics().getPaddingScale())
            .putFloat("marginScale", ui.metrics().getMarginScale())
            .putFloat("spacingScale", ui.metrics().getSpacingScale())
            .putString("language", ui.localization().getLocale().toLanguageTag())
            .flush();
    }

    private Table statusbar() {
        Table bar = new Table() {
            @Override public void draw(Batch batch, float parentAlpha) {
                ui.renderer().rect(batch, getX(), getY(), getWidth(), getHeight(), ui.theme().surface, parentAlpha);
                ui.renderer().line(batch, getX(), getY() + getHeight(), getX() + getWidth(), getY() + getHeight(), 1, ui.theme().border, parentAlpha);
                super.draw(batch, parentAlpha);
            }
        };
        bar.pad(0, phone() ? 16 : 24, 0, phone() ? 16 : 24); bar.add(new StatusDot()).size(6).padRight(7); bar.add(muted("All systems ready", 10)); bar.add().growX();
        bar.add(muted(phone() ? "GdxUI 1.5.0" : "libGDX 1.14    /    GdxUI 1.5.0", 10)); return bar;
    }
    private UiLabel muted(String text, float size) { return new UiLabel(ui, text, size).color(ui.theme().muted); }
    private boolean phone() { return ui.stage().getWidth() > 0 && ui.stage().getWidth() < 640; }
    private UiLabel sectionLabel(String text) { return muted(text, 9).medium(); }
    @Override public void act(float delta) {
        boolean nextCompact = ui.stage().getWidth() < 1030, nextSingle = ui.stage().getWidth() - (nextCompact ? 0 : 224) < 780;
        if (nextCompact != compact || phoneLayout != phone()) { compact = nextCompact; singleColumn = nextSingle; buildShell(); }
        else if (singleColumn != nextSingle) { singleColumn = nextSingle; rebuildPage(); }
        super.act(delta);
        createVisiblePreviews();
    }
    public String getSelectedPage() { return selectedPage; }
    public UiCodeEditor getCodeEditor() { return editor; }
    @Override public void dispose() {
        if (filePickerPreview != null) { filePickerPreview.close(); filePickerPreview = null; }
        if (editor != null) editor.dispose();
        activePreviews.clear(); componentSlots.clear(); componentDemos = null;
    }

    private void createVisiblePreviews() {
        if (getStage() == null || currentScroll == null) return;
        for (Actor ancestor = this; ancestor != null; ancestor = ancestor.getParent()) if (!ancestor.isVisible()) return;
        validate(); currentScroll.validate();
        float maxY = currentScroll.getMaxY();
        // Font delivery and retained natural-height content can reflow between
        // frames too. Follow the old bottom only while neither the requested
        // nor visual position has moved away from it through user scrolling.
        float previousBottom = Math.min(lazyMaxY, maxY);
        if (lazyMaxY > 0 && lazyScrollY >= lazyMaxY - .5f
            && currentScroll.getScrollY() >= previousBottom - .5f
            && currentScroll.getVisualScrollY() >= previousBottom - .5f) {
            currentScroll.setScrollY(maxY); currentScroll.updateVisualScroll();
        }
        float scrollX = currentScroll.getVisualScrollX(), scrollY = currentScroll.getVisualScrollY();
        float width = currentScroll.getWidth(), height = currentScroll.getHeight(), contentHeight = currentBody.getHeight();
        if (!lazyScanRequested && scrollX == lazyScrollX && scrollY == lazyScrollY && width == lazyWidth && height == lazyHeight && contentHeight == lazyContentHeight) return;
        lazyScrollX = scrollX; lazyScrollY = scrollY; lazyWidth = width; lazyHeight = height; lazyContentHeight = contentHeight; lazyScanRequested = false;
        boolean atBottom = maxY > 0 && scrollY >= maxY - .5f && currentScroll.getScrollY() >= maxY - .5f;
        int cards = 0;
        for (DemoCardSlot slot : componentSlots) {
            if (slot.getChildren().size > 0 || !nearViewport(slot, width, height)) continue;
            slot.ensureCreated();
            lazyScanRequested = true;
            if (++cards == COMPONENT_CARD_BATCH_SIZE) break;
        }
        if (cards > 0) {
            currentScroll.validate();
            if (atBottom) { currentScroll.setScrollY(currentScroll.getMaxY()); currentScroll.updateVisualScroll(); }
        }
        int created = 0;
        // Only delay previews that have never been built. Existing previews keep
        // their normal Scene2D act/actions, including while scrolled off screen.
        for (PreviewSlot preview : activePreviews) {
            if (preview.content != null || preview.getStage() != getStage()) continue;
            if (!nearViewport(preview, width, height)) continue;
            preview.ensureCreated();
            lazyScanRequested = true;
            if (++created == 2) break;
        }
        if (created > 0 && atBottom) {
            currentScroll.validate(); currentScroll.setScrollY(currentScroll.getMaxY()); currentScroll.updateVisualScroll();
        }
        lazyMaxY = currentScroll.getMaxY(); lazyScrollY = currentScroll.getVisualScrollY();
    }

    private boolean nearViewport(Actor actor, float width, float height) {
        actor.localToAscendantCoordinates(currentScroll, previewPosition.set(0, 0));
        return previewPosition.y + actor.getHeight() >= -48 && previewPosition.y <= height + 48
            && previewPosition.x + actor.getWidth() >= -48 && previewPosition.x <= width + 48;
    }

    private final class DemoCardSlot extends Table {
        final Demo demo;
        DemoCardSlot(Demo demo) {
            this.demo = demo;
            setTouchable(Touchable.childrenOnly);
        }
        void ensureCreated() {
            if (getChildren().size > 0) return;
            add(demoCard(demo)).growX().minWidth(0);
            invalidateHierarchy(); ui.requestRendering();
        }
        @Override public void layout() { super.layout(); lazyScanRequested = true; }
        @Override public float getPrefHeight() {
            if (getChildren().size > 0) return super.getPrefHeight();
            float preview = previewHeight(demo);
            return (naturalPreviewHeight(demo) ? Math.max(preview, 260) : preview) + 132 * ui.fonts().getScaleMultiplier();
        }
        @Override public float getPrefWidth() { return getChildren().size == 0 ? 0 : super.getPrefWidth(); }
    }

    private final class PreviewSlot extends Table {
        final Demo demo;
        final float placeholderHeight;
        Table content;
        PreviewSlot(Demo demo, float placeholderHeight) {
            this.demo = demo; this.placeholderHeight = placeholderHeight;
            setTouchable(Touchable.childrenOnly);
        }
        void ensureCreated() {
            if (content != null) return;
            Table created = demo.factory.create();
            if (created == null) throw new IllegalStateException("Demo returned no preview: " + demo.title);
            content = created; add(content).grow().minWidth(0); previewBuildCount++;
            invalidateHierarchy(); ui.requestRendering();
        }
        @Override public float getPrefHeight() { return content == null ? placeholderHeight : super.getPrefHeight(); }
        @Override public float getPrefWidth() { return content == null ? 0 : super.getPrefWidth(); }
    }

    private final class RatingValue extends UiLabel {
        final UiRating rating;
        private float previousValue = Float.NaN;
        private int previousStars = -1;
        private Locale previousLocale;
        private String previousTemplate;
        RatingValue(UiRating rating) { super(ComponentGallery.this.ui, "", 12); this.rating = rating; wrap(true); refresh(); }
        void refresh() {
            float nextValue = rating.getValue(); int nextStars = rating.getStarCount();
            Locale locale = ui.localization().getLocale(); String template = ui.tr("rating.value");
            if (nextValue == previousValue && nextStars == previousStars && locale.equals(previousLocale) && template.equals(previousTemplate)) return;
            previousValue = nextValue; previousStars = nextStars; previousLocale = locale; previousTemplate = template;
            setText(ui.tr("rating.value", nextValue, nextStars)); ratingFormatCount++;
        }
        @Override public void act(float delta) { refresh(); super.act(delta); }
    }

    private final class NavigationItem extends UiControl {
        final String title, suffix; final UiIcon icon;
        NavigationItem(String title, UiIcon icon, String suffix) { super(ComponentGallery.this.ui); this.title = title; this.icon = icon; this.suffix = suffix; onClick(() -> showPage(title)); }
        @Override public void draw(Batch batch, float parentAlpha) {
            boolean selected = title.equals(selectedPage); float alpha = parentAlpha * getColor().a;
            if (selected || isHovered()) ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 7, selected ? ui.theme().accentSoft : ui.theme().hover, alpha);
            Color color = selected ? ui.theme().accent : ui.theme().muted;
            ui.renderer().icon(batch, icon, getX() + 12, getY() + 11, 17, color, alpha);
            ui.fonts().drawMedium(batch, title, getX() + 40, getY() + 26, 12, selected ? ui.theme().accent : ui.theme().text, alpha);
            if (suffix != null) ui.fonts().draw(batch, suffix, getX() + getWidth() - 27, getY() + 25, 10, color, alpha * .8f);
            drawFocus(batch, alpha, 7);
        }
    }
    private final class CodeStrip extends UiControl {
        final String code;
        final int[] boundaries;
        private String fitted;
        private float fittedWidth = Float.NaN;
        private long fittedGeneration = Long.MIN_VALUE;
        private boolean fittedMonoReady;
        CodeStrip(String code) { super(ComponentGallery.this.ui); this.code = code; boundaries = UiTextBoundary.boundaries(code); onClick(() -> { Gdx.app.getClipboard().setContents(code); ui.overlays().toast("Code copied to clipboard"); }); }
        private String fittedCode() {
            float width = Math.max(0, getWidth() - 65);
            long generation = ui.fonts().textGeneration(code);
            boolean monoReady = ui.fonts().isMonoFontReady();
            if (!monoReady) ui.fonts().requestMonoFont();
            if (fitted != null && fittedWidth == width && fittedGeneration == generation && fittedMonoReady == monoReady) return fitted;
            codeFitBuildCount++; fittedWidth = width; fittedGeneration = generation; fittedMonoReady = monoReady;
            if (codeWidth(code, monoReady) <= width) return fitted = code;
            String suffix = "...";
            if (codeWidth(suffix, monoReady) > width) return fitted = "";
            int low = 0, high = boundaries.length - 1;
            while (low < high) {
                int middle = (low + high + 1) >>> 1;
                String candidate = code.substring(0, boundaries[middle]) + suffix;
                if (codeWidth(candidate, monoReady) <= width) low = middle;
                else high = middle - 1;
            }
            return fitted = code.substring(0, boundaries[low]) + suffix;
        }
        private float codeWidth(String value, boolean monoReady) {
            return monoReady ? ui.fonts().monoWidth(null, value, 10) : ui.fonts().width(null, value, 10);
        }
        @Override public void draw(Batch batch, float parentAlpha) {
            float alpha = parentAlpha * getColor().a;
            ui.renderer().roundRect(batch, getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 1, 10, ui.theme().surfaceAlt, alpha);
            ui.renderer().rect(batch, getX() + 1, getY() + 15, getWidth() - 2, getHeight() - 15, ui.theme().surfaceAlt, alpha);
            ui.renderer().line(batch, getX(), getY() + getHeight(), getX() + getWidth(), getY() + getHeight(), 1, ui.theme().border, alpha * .7f);
            String visible = fittedCode();
            if (ui.fonts().isMonoFontReady()) ui.fonts().drawMono(batch, visible, getX() + 19, getY() + 24, 10, ui.theme().muted, alpha);
            else ui.fonts().draw(batch, visible, getX() + 19, getY() + 24, 10, ui.theme().muted, alpha);
            ui.renderer().icon(batch, UiIcon.COPY, getX() + getWidth() - 32, getY() + 13, 13, isHovered() ? ui.theme().accent : ui.theme().subtle, alpha);
            drawFocus(batch, alpha, 8);
        }
    }
    private final class BrandMark extends Actor {
        @Override public void draw(Batch batch, float parentAlpha) {
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 9, ui.theme().accent, parentAlpha);
            ui.renderer().icon(batch, UiIcon.COMPONENTS, getX() + 8, getY() + 8, 18, Color.WHITE, parentAlpha);
        }
    }
    private final class Avatar extends Actor {
        @Override public void draw(Batch batch, float parentAlpha) {
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 15, ui.theme().accentSoft, parentAlpha);
            ui.fonts().drawMedium(batch, "L", getX() + 10, getY() + 22, 13, ui.theme().accent, parentAlpha);
        }
    }
    private final class IconWidget extends Actor {
        final UiIcon icon; final boolean accent;
        IconWidget(UiIcon icon, boolean accent) { this.icon = icon; this.accent = accent; setTouchable(Touchable.disabled); }
        @Override public void draw(Batch batch, float parentAlpha) { ui.renderer().icon(batch, icon, getX(), getY(), Math.min(getWidth(), getHeight()), accent ? ui.theme().accent : ui.theme().muted, parentAlpha); }
    }
    private final class StatusDot extends Actor {
        @Override public void draw(Batch batch, float parentAlpha) { ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 3, ui.theme().success, parentAlpha); }
    }
    private final class Swatch extends UiControl {
        final Color color;
        Swatch(Color color) { super(ComponentGallery.this.ui); this.color = color; onClick(() -> { ui.setTheme(ui.theme().withAccent(color)); if (editor != null) editor.refreshTheme(); }); }
        @Override public void draw(Batch batch, float parentAlpha) {
            ui.renderer().roundRect(batch, getX(), getY(), getWidth(), getHeight(), 17.5f, color, parentAlpha);
            if (Math.abs(ui.theme().accent.r - color.r) < .01f && Math.abs(ui.theme().accent.g - color.g) < .01f)
                ui.renderer().icon(batch, UiIcon.CHECK, getX() + 9, getY() + 9, 17, Color.WHITE, parentAlpha);
            drawFocus(batch, parentAlpha, 18);
        }
    }
    private interface DemoFactory { Table create(); }
    private static final class Demo {
        final String title, description, category, code; final UiIcon icon; final DemoFactory factory;
        Table card;
        PreviewSlot preview;
        String searchText, searchTitle, searchDescription;
        Demo(String title, String description, String category, UiIcon icon, DemoFactory factory, String code) {
            this.title = title; this.description = description; this.category = category; this.icon = icon; this.factory = factory; this.code = code;
        }
    }
}
