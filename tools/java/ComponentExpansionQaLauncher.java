import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.layout.*;
import com.lzt841.gdxui.widget.*;
import com.lzt841.ui.demo.ComponentGallery;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Actual rendering and Stage input checks for the unreleased component expansion. */
public final class ComponentExpansionQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("capture\twidth\theight\n");
    private int current, frames, phase, changes;
    private boolean finished;
    private Table root, content;
    private ComponentGallery gallery;
    private Actor subject;
    private String subjectName;
    private UiTagInput tags;
    private UiCheckboxGroup checkboxes;
    private UiRadioGroup radios;
    private UiCollapse collapse;
    private UiTextField collapseField;
    private UiBorderLayout border;
    private UiGridLayout grid;
    private UiMasonryLayout masonry;
    private UiAnchorLayout anchors;
    private UiConstrainedBox constrained;
    private UiDeckLayout deck;
    private UiSearchField searchField;
    private UiAvatarGroup avatarGroup;
    private UiStateView stateView;
    private UiTextField deckField;
    private UiPasswordField passwordField;
    private UiButton passwordOutside;
    private UiVirtualList<Integer> virtualList;
    private UiResponsiveLayout responsive;
    private UiUniformGrid uniform;
    private UiCommandPalette commandPalette;
    private UiCascader cascader;
    private UiButtonBar buttonBar;
    private UiRadialLayout radial;
    private UiVirtualGrid<Integer> virtualGrid;
    private UiMultiSelect multiSelect;
    private UiMultiSplitPane multiSplit;
    private UiWeightedGrid weightedGrid;
    private UiCalendar calendar;
    private UiDateRangePicker dateRange;
    private UiDockLayout dock;
    private UiScaleBox scaleBox;
    private UiButton scaleAction;
    private float[] savedSizes;
    private Actor focusVetoOwner;
    private com.badlogic.gdx.scenes.scene2d.utils.FocusListener focusVeto;
    private UiTextField responsiveDraft;
    private int searches;
    private String searched;
    private static final class Step {
        final String name;
        final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) {
            this.name = name; this.setup = setup; this.action = action; this.verify = verify;
        }
    }
    private ComponentExpansionQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI component expansion QA"); config.setWindowedMode(width, height);
        config.setInitialVisible(false); config.setDecorated(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new ComponentExpansionQaLauncher(width, height, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.fonts().maxGlyphsPerUpdate = 256;
        final String[][] samples = {{"UiTagInput", "demo-tag-input"}, {"UiCheckboxGroup", "demo-checkbox-group"},
            {"UiRadioGroup", "demo-radio-group"}, {"UiCard", "demo-card"}, {"UiCollapse", "demo-collapse"},
            {"UiBorderLayout", "demo-border-layout"}, {"UiGridLayout", "demo-spanning-grid"}, {"UiMasonryLayout", "demo-masonry-layout"},
            {"UiSearchField", "demo-search-field"}, {"UiAvatarGroup", "demo-avatar-group"}, {"UiStateView", "demo-state-view"},
            {"UiAnchorLayout", "demo-anchor-layout"}, {"UiConstrainedBox", "demo-constrained-box"}, {"UiDeckLayout", "demo-deck-layout"},
            {"UiPasswordField", "demo-password-field"}, {"UiVirtualList", "demo-virtual-list"},
            {"UiResponsiveLayout", "demo-responsive-layout"}, {"UiUniformGrid", "demo-uniform-grid"},
            {"UiCommandPalette", "demo-command-palette"}, {"UiCascader", "demo-cascader"},
            {"UiButtonBar", "demo-button-bar"}, {"UiRadialLayout", "demo-radial-layout"},
            {"UiVirtualGrid", "demo-virtual-grid"}, {"UiMultiSelect", "demo-multi-select"},
            {"UiMultiSplitPane", "demo-multi-split"}, {"UiWeightedGrid", "demo-weighted-grid"},
            {"UiCalendar", "demo-calendar"}, {"UiDateRangePicker", "demo-date-range-picker"},
            {"UiDockLayout", "demo-dock-layout"}, {"UiScaleBox", "demo-scale-box"}};
        for (final boolean dark : new boolean[]{false, true}) {
            final String prefix = dark ? "dark/" : "light/";
            for (final float font : new float[]{1, 1.6f}) {
                for (final String[] sample : samples) add(prefix + sample[0] + "-font" + (int)(font * 100),
                    () -> gallery(dark, font, sample[0], sample[1]), () -> {}, () -> {
                        check(subject != null && subject.getStage() == stage, "Search resolves a live interactive gallery sample");
                        if (subject instanceof Group) geometry((Group)subject);
                        Vector2 left = subject.localToStageCoordinates(new Vector2());
                        check(left.x >= -.6f && left.x + subject.getWidth() <= stage.getWidth() + .6f, "Sample fits the viewport horizontally");
                    });
                for (final UiStateView.State state : new UiStateView.State[]{UiStateView.State.LOADING, UiStateView.State.EMPTY, UiStateView.State.ERROR})
                    add(prefix + "state-" + state.name().toLowerCase(java.util.Locale.ROOT) + "-font" + (int)(font * 100),
                        () -> gallery(dark, font, "UiStateView", "demo-state-view"),
                        () -> ((UiStateView)subject).setState(state), () -> {
                            check(((UiStateView)subject).getState() == state, "Gallery state selector changes the visible page"); geometry((Group)subject);
                        });
                add(prefix + "deck-preview-font" + (int)(font * 100),
                    () -> gallery(dark, font, "UiDeckLayout", "demo-deck-layout"), () -> ((UiDeckLayout)subject).show("preview"),
                    () -> { check("preview".equals(((UiDeckLayout)subject).getActiveKey()), "Gallery preview activates the requested page"); geometry((Group)subject); });
                add(prefix + "retained-font" + (int)(font * 100), () -> layouts(dark, font), () -> {}, () -> {
                    geometry(content);
                    long measured = measurements(), placed = placements();
                    for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                    check(measured == measurements(), "Stable layouts reuse measurements for 120 rendered frames");
                    check(placed == placements(), "Stable layouts do not repeat placements");
                });
            }
            add(prefix + "tag-submit", () -> tags(dark), () -> { tags.setDraft(" Desktop "); stage.setKeyboardFocus(tags.getField()); key(Input.Keys.ENTER); }, () -> {
                check(tags.getTags().equals(Arrays.asList("Mobile", "Desktop")), "Actual Enter commits and trims the draft");
                check(tags.getDraft().isEmpty() && changes == 1, "Accepted draft clears once and emits one membership change");
                geometry(tags);
            });
            add(prefix + "tag-remove", () -> tags(dark), () -> click(tags.getTagButton("Mobile")), () -> {
                check(tags.getTags().isEmpty(), "Standard tag button removes its tag through pointer input");
                check(changes == 1, "Removal emits exactly one change");
            });
            add(prefix + "tag-veto", () -> tags(dark), () -> {
                tags.setDraft("Preserved draft"); tags.addListener(veto()); stage.setKeyboardFocus(tags.getField()); key(Input.Keys.ENTER);
            }, () -> {
                check(tags.getTags().equals(Arrays.asList("Mobile")), "Veto restores tag membership");
                check(tags.getDraft().equals("Preserved draft") && changes == 0, "Veto retains draft and suppresses accepted callback");
            });
            add(prefix + "checkbox-input", () -> choices(dark), () -> {
                click(checkboxes.getOption("desktop")); stage.setKeyboardFocus(checkboxes.getOption("mobile")); key(Input.Keys.SPACE);
            }, () -> {
                check(checkboxes.getSelectedKeys().equals(Arrays.asList("desktop", "mobile")), "Pointer and keyboard both update keyed checkbox values");
                check(changes == 2, "Two accepted gestures emit two group changes"); geometry(checkboxes);
            });
            add(prefix + "radio-arrows", () -> choices(dark), () -> {
                stage.setKeyboardFocus(radios.getOption("stable")); key(Input.Keys.RIGHT);
            }, () -> {
                check("nightly".equals(radios.getSelectedKey()), "Radio arrows skip disabled choices");
                check(stage.getKeyboardFocus() == radios.getOption("nightly"), "Arrow navigation moves actual focus"); geometry(radios);
            });
            add(prefix + "collapse-keyboard", () -> collapse(dark), () -> {
                // UiAccordion's first native child is its standard UiButton heading.
                Actor heading = collapse.getPane("second").getChildren().first(); stage.setKeyboardFocus(heading); key(Input.Keys.ENTER);
            }, () -> {
                check(collapse.getExpandedKeys().equals(Arrays.asList("second")), "Keyboard expansion closes the previous pane in single mode"); geometry(collapse);
            });
            for (final boolean direct : new boolean[]{false, true}) add(prefix + "collapse-focus-veto-" + direct,
                () -> collapse(dark), () -> {
                    stage.setKeyboardFocus(collapseField); collapse.addListener(veto());
                    if (direct) collapse.getPane("first").setExpanded(false); else collapse.setExpanded("second", true);
                }, () -> {
                    check(collapse.getExpandedKeys().equals(Arrays.asList("first")), "Cancelled expansion restores the keyed state");
                    check(stage.getKeyboardFocus() == collapseField, "Cancelled collapse restores the original text editor focus"); geometry(collapse);
                });
            add(prefix + "gallery-live-locale", () -> gallery(dark, 1.6f, "UiTagInput", "demo-tag-input"), () -> {
                tags = (UiTagInput)subject; tags.setDraft("User draft"); tags.addTag("Kept"); ui.setLocale("en");
            }, () -> {
                check(tags.getDraft().equals("User draft") && tags.getTags().contains("Kept"), "Live locale switch retains draft and chosen tags"); geometry(tags);
            });
            add(prefix + "search-submit", () -> search(dark), () -> {
                searchField.text("desktop 中文"); changes = 0; stage.setKeyboardFocus(searchField.getField()); key(Input.Keys.ENTER);
            }, () -> {
                check(searches == 1 && "desktop 中文".equals(searched), "Enter submits the exact query once");
                check(changes == 0, "Searching does not emit a text change"); geometry(searchField);
            });
            add(prefix + "search-clear", () -> search(dark), () -> {
                searchField.text("clear me"); changes = 0; root.validate(); click(searchField.getClearButton());
            }, () -> {
                check(searchField.getText().isEmpty() && changes == 1, "Standard clear button clears exactly once");
                check(stage.getKeyboardFocus() == searchField.getField(), "Clear restores editor focus"); geometry(searchField);
            });
            add(prefix + "search-clear-veto", () -> search(dark), () -> {
                searchField.text("keep me"); searchField.getField().setSelection(1, 5); changes = 0;
                searchField.addListener(veto()); root.validate(); click(searchField.getClearButton());
            }, () -> {
                check("keep me".equals(searchField.getText()) && "eep ".equals(searchField.getField().selectedText()), "Veto retains query and selection");
                check(changes == 0 && searches == 0, "Cancelled clear does not notify or search");
            });
            add(prefix + "avatar-overflow", () -> avatars(dark), () -> click(avatarGroup.getOverflowButton()), () -> {
                check(changes == 2 && avatarGroup.getOverflowCount() == 2, "Overflow standard button reports the exact hidden-member count");
                geometry(avatarGroup);
            });
            add(prefix + "deck-switch", () -> deck(dark), () -> {
                deckField.setText("Retained draft"); stage.setKeyboardFocus(deckField); deck.show("preview");
            }, () -> {
                check("preview".equals(deck.getActiveKey()) && stage.getKeyboardFocus() != deckField, "Switching pages releases inactive editor focus");
                check(!stage.setKeyboardFocus(deckField), "Inactive page refuses keyboard focus");
                stage.keyTyped('X'); check("Retained draft".equals(deckField.getText()), "Inactive draft receives no keyboard input");
                deck.show("edit"); root.validate();
                check(deck.getActivePage() == deckField && "Retained draft".equals(deckField.getText()), "Returning restores the same page and draft"); geometry(deck);
            });
            add(prefix + "deck-switch-veto", () -> deck(dark), () -> {
                stage.setKeyboardFocus(deckField); deck.addListener(veto()); deck.show("preview");
            }, () -> {
                check("edit".equals(deck.getActiveKey()) && stage.getKeyboardFocus() == deckField, "Cancelled page switch preserves the original page and focus"); geometry(deck);
            });
            add(prefix + "deck-veto-redirected-focus", () -> deck(dark), () -> {
                stage.setKeyboardFocus(deckField);
                deck.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) {
                    stage.setKeyboardFocus(deck.getPage("preview")); event.cancel();
                } });
                deck.show("preview");
            }, () -> {
                check("edit".equals(deck.getActiveKey()) && stage.getKeyboardFocus() == deckField,
                    "Cancelled switch restores focus even if a listener moved it into the incoming page");
            });
            add(prefix + "deck-hidden-content", () -> {
                base(dark, 1.6f); deckField = new UiTextField(ui).text("Hidden draft");
                Table page = new Table(); page.add(deckField).growX().minWidth(0);
                deck = new UiDeckLayout(ui).add("edit", page); addContent(deck);
            }, () -> {
                stage.setKeyboardFocus(deckField); stage.setScrollFocus(deckField); deck.getPage("edit").setVisible(false);
            }, () -> {
                check(stage.getKeyboardFocus() != deckField && stage.getScrollFocus() != deckField,
                    "Hiding the active page clears descendant keyboard and scroll focus");
                check(!stage.setKeyboardFocus(deckField), "A hidden active page rejects descendant focus");
                stage.keyTyped('X'); check("Hidden draft".equals(deckField.getText()), "Hidden content receives no keyboard edits");
            });
            add(prefix + "state-retry", () -> states(dark), () -> {
                stateView.setState(UiStateView.State.ERROR); root.validate(); click(stateView.getRetryButton());
            }, () -> {
                check(changes == 1 && stateView.getState() == UiStateView.State.CONTENT, "Error retry invokes the action and restores retained content");
                check(stateView.getContent() == deckField && "Preserved content".equals(deckField.getText()), "State changes preserve the content actor and value"); geometry(stateView);
            });
            add(prefix + "state-veto", () -> states(dark), () -> {
                stage.setKeyboardFocus(deckField); stateView.addListener(veto()); stateView.setState(UiStateView.State.LOADING);
            }, () -> {
                check(stateView.getState() == UiStateView.State.CONTENT && stage.getKeyboardFocus() == deckField, "Cancelled state change keeps content and focus"); geometry(stateView);
            });
            add(prefix + "password-reveal", () -> password(dark), () -> {
                stage.setKeyboardFocus(passwordField.getField()); passwordField.getField().setSelection(1, 5);
                click(passwordField.getRevealButton());
            }, () -> {
                check(passwordField.isRevealed() && passwordField.getField().isPassword(), "Standard reveal action keeps password privacy mode active");
                check("emo-".equals(passwordField.getField().selectedText()) && changes == 0, "Revealing preserves selection and emits no value change"); geometry(passwordField);
            });
            add(prefix + "password-blur", () -> password(dark), () -> {
                stage.setKeyboardFocus(passwordField.getField()); click(passwordField.getRevealButton()); stage.setKeyboardFocus(passwordOutside);
            }, () -> check(!passwordField.isRevealed(), "Leaving the entire password control masks its value again"));
            add(prefix + "password-edit-veto", () -> password(dark), () -> {
                passwordField.addListener(veto()); stage.setKeyboardFocus(passwordField.getField()); stage.keyTyped('X');
            }, () -> check("Demo-password".equals(passwordField.getText()) && changes == 0, "Cancelled password editing restores the original secret"));
            add(prefix + "password-submit", () -> password(dark), () -> {
                stage.setKeyboardFocus(passwordField.getField()); key(Input.Keys.ENTER);
            }, () -> check(searches == 1 && changes == 0, "Password Enter submits once without changing the text"));
            add(prefix + "virtual-list-jump", () -> virtualList(dark, false), () -> virtualList.scrollToIndex(99999), () -> {
                check(virtualList.getLastVisibleIndex() == 99999 && virtualList.getRow(99999) != null, "A direct jump binds the final record in a 100,000-item list");
                check(virtualList.getInstantiatedRowCount() <= 24 && virtualList.getCreatedRowCount() <= 24, "Row creation remains bounded independently of the record count");
                check(((UiButton)virtualList.getRow(99999)).getText().contains("99999"), "Reused final row displays the current record"); geometry(virtualList);
            });
            add(prefix + "virtual-list-pointer-reuse", () -> virtualList(dark, false), () -> {
                virtualList.scrollToIndex(50000, true); root.validate(); click(virtualList.getRow(50000));
            }, () -> check(changes == 50000, "Clicking a recycled standard row button invokes its current item action"));
            add(prefix + "virtual-list-wheel", () -> virtualList(dark, false), () -> {
                stage.setScrollFocus(virtualList.getScrollPane()); stage.scrolled(0, 1);
            }, () -> {
                check(virtualList.getFirstVisibleIndex() > 0, "Real Stage wheel input scrolls the inner virtual list");
                check(virtualList.getInstantiatedRowCount() <= 24, "Wheel input keeps the actor pool bounded");
            });
            add(prefix + "virtual-list-static", () -> virtualList(dark, false), () -> {}, () -> {
                long binds = virtualList.getBindCount(), created = virtualList.getCreatedRowCount(), layouts = virtualList.getLayoutCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(binds == virtualList.getBindCount() && created == virtualList.getCreatedRowCount(), "120 static rendered frames neither bind nor create list rows");
                check(layouts == virtualList.getLayoutCount(), "120 static rendered frames retain the virtual-list outer layout");
            });
            add(prefix + "virtual-list-focused-row", () -> virtualList(dark, true), () -> {
                deckField = (UiTextField)virtualList.getRow(0); stage.setKeyboardFocus(deckField); virtualList.scrollToIndex(99999); stage.keyTyped('X');
            }, () -> {
                check(virtualList.getRow(0) == deckField && "Record 0X".equals(deckField.getText()), "An offscreen focused editor stays bound to its original item");
                check(virtualList.getInstantiatedRowCount() <= 26, "Focused row pinning adds bounded overhead");
            });
            add(prefix + "responsive-retained-draft", () -> responsive(dark), () -> {
                responsiveDraft.setText("Original draft"); stage.setKeyboardFocus(responsiveDraft);
                responsive.breakpoint("wide", 1); responsive.validate();
                check("wide".equals(responsive.getActiveKey()) && !stage.setKeyboardFocus(responsiveDraft), "Width breakpoint selects wide content and isolates the inactive editor");
                responsive.breakpoint("wide", stage.getWidth() + 1); responsive.validate();
            }, () -> {
                check("compact".equals(responsive.getActiveKey()) && "Original draft".equals(responsiveDraft.getText()), "Returning across a breakpoint keeps the original editor draft");
                geometry(responsive);
            });
            add(prefix + "responsive-veto-no-repeat", () -> responsive(dark), () -> {
                stage.setKeyboardFocus(responsiveDraft);
                responsive.addListener(new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { searches++; event.cancel(); } });
                responsive.breakpoint("wide", 1); responsive.validate();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
            }, () -> {
                check("compact".equals(responsive.getActiveKey()) && stage.getKeyboardFocus() == responsiveDraft, "Cancelled automatic switching keeps the current page and focus");
                check(searches == 1, "A rejected breakpoint switch is attempted once across 120 rendered frames");
            });
            add(prefix + "uniform-grid-action", () -> uniform(dark), () -> click(uniform.getChildren().first()), () -> {
                check(changes == 1, "Uniform grid retains standard button pointer actions");
                float rowWidth = uniform.getChildren().first().getWidth(), rowHeight = uniform.getChildren().first().getHeight();
                for (Actor actor : uniform.getChildren()) check(Math.abs(rowWidth - actor.getWidth()) < .1f && Math.abs(rowHeight - actor.getHeight()) < .1f,
                    "All grid slots receive equal dimensions");
                geometry(uniform);
            });
            add(prefix + "command-palette-keyboard", () -> commands(dark, false), () -> {
                commandPalette.focusQuery(); key(Input.Keys.DOWN); key(Input.Keys.ENTER);
            }, () -> {
                check("save".equals(commandPalette.getSelectedKey()) && changes == 2 && searches == 1,
                    "Down skips a disabled command and Enter executes its current enabled result once");
                check(((UiButton)commandPalette.getResults().getRow(2)).getVariant() == UiButton.Variant.SECONDARY,
                    "The selected command has a persistent visible standard-button highlight while the query owns focus"); geometry(commandPalette);
            });
            add(prefix + "command-palette-filter-and-clear", () -> commands(dark, false), () -> {
                commandPalette.query("保存"); commandPalette.validate();
                check(commandPalette.getFilteredCommands().size() == 1 && "save".equals(commandPalette.getSelectedKey()),
                    "Chinese keywords filter command metadata without changing labels");
                root.validate(); click(commandPalette.getClearButton());
            }, () -> {
                check(commandPalette.getQuery().isEmpty() && commandPalette.getFilteredCommands().size() == 3,
                    "Standard clear action restores the full result set");
                check(stage.getKeyboardFocus() == commandPalette.getQueryField(), "Clearing returns focus to the real query editor"); geometry(commandPalette);
            });
            add(prefix + "command-palette-execution-veto", () -> commands(dark, false), () -> {
                commandPalette.addListener(event -> { if (event instanceof UiCommandPalette.ExecutionEvent) { event.cancel(); return true; } return false; });
                commandPalette.focusQuery(); key(Input.Keys.ENTER);
            }, () -> check(changes == 0 && searches == 0 && "new".equals(commandPalette.getSelectedKey()),
                "Cancelling command execution prevents both the action and accepted callback"));
            add(prefix + "command-palette-empty", () -> commands(dark, false), () -> commandPalette.query("no-such-command"), () -> {
                check(commandPalette.getFilteredCommands().isEmpty() && commandPalette.getEmptyLabel().isVisible()
                    && !commandPalette.getResults().isVisible() && !commandPalette.executeSelected(), "No-match state is readable and executes nothing"); geometry(commandPalette);
            });
            add(prefix + "command-palette-pooled-action", () -> commands(dark, true), () -> {
                commandPalette.query("record-9999"); root.validate(); commandPalette.validate();
                click(commandPalette.getResults().getRow(0));
            }, () -> {
                check(changes == 10000 && searches == 1, "A recycled result button executes the current match from 10,000 commands");
                check(commandPalette.getResults().getInstantiatedRowCount() <= 20, "Command results retain a bounded actor pool"); geometry(commandPalette);
            });
            add(prefix + "command-palette-static", () -> commands(dark, true), () -> {}, () -> {
                long filters = commandPalette.getFilterCount(), measures = commandPalette.getMeasurementCount(), placements = commandPalette.getLayoutCount();
                long bindings = commandPalette.getResults().getBindCount(), creates = commandPalette.getResults().getCreatedRowCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(filters == commandPalette.getFilterCount() && measures == commandPalette.getMeasurementCount()
                    && placements == commandPalette.getLayoutCount(), "120 unchanged rendered frames do not refilter, remeasure or replace the command panel");
                check(bindings == commandPalette.getResults().getBindCount() && creates == commandPalette.getResults().getCreatedRowCount(),
                    "120 unchanged command frames neither rebind nor create result controls");
            });
            add(prefix + "command-palette-dialog", () -> commands(dark, false), () -> {
                commandPalette.remove();
                com.lzt841.gdxui.UiOverlays.Dialog dialog = ui.overlays().dialog("命令 / Commands", "", commandPalette, "执行 / Run", null);
                commandPalette.onExecute(command -> { searches++; dialog.close(); }); commandPalette.focusQuery(); key(Input.Keys.ENTER);
            }, () -> check(changes == 1 && searches == 1 && ui.overlays().dialogCount() == 0,
                "The embedded command panel reuses the existing modal and closes after an accepted execution"));
            add(prefix + "command-palette-incoming-focus-veto", () -> commands(dark, false), () -> {
                Actor original = commandPalette.getResults().getRow(0), rejected = commandPalette.getResults().getRow(2);
                check(stage.setKeyboardFocus(original), "The original enabled result accepts focus");
                rejected.addListener(new com.badlogic.gdx.scenes.scene2d.utils.FocusListener() {
                    @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (focused) event.cancel(); }
                });
                check(!stage.setKeyboardFocus(rejected) && stage.getKeyboardFocus() == original, "A result may reject incoming focus");
                key(Input.Keys.ENTER);
            }, () -> check(changes == 1 && searches == 1 && "new".equals(commandPalette.getSelectedKey()),
                "Rejected incoming focus cannot make Enter execute a different command"));
            add(prefix + "command-palette-query-observer-rollback", () -> commands(dark, false), () -> {
                commandPalette.select("save");
                commandPalette.getQueryField().onChange(query -> { throw new IllegalStateException("Expected query observer failure"); });
                boolean failed = false;
                try { commandPalette.query("New"); } catch (IllegalStateException expected) { failed = true; }
                check(failed, "The original query observer failure reaches the application");
            }, () -> check(commandPalette.getQuery().isEmpty() && commandPalette.getFilteredCommands().size() == 3
                && "save".equals(commandPalette.getSelectedKey()), "Failed query observation restores the original text, results and selected stable key"));
            add(prefix + "cascader-preview", () -> cascader(dark), () -> { cascader.open(); cascader.previewKey("windows"); }, () -> {
                check(cascader.isOpen() && cascader.getSelectedKey() == null && "windows".equals(cascader.getPreviewKey()) && changes == 0,
                    "Browsing a leaf keeps the popup open and leaves the committed value unchanged");
                check(((UiButton)cascader.getColumnList(1).getRow(0)).getVariant() == UiButton.Variant.SECONDARY,
                    "The previewed leaf remains visibly highlighted independently of hover");
                geometry(cascader.getConfirmButton().getParent());
                if (width <= 390) check(cascader.isCompactMode() && cascader.getColumnList(cascader.getActiveColumnIndex()).isVisible(),
                    "A narrow large-font popup exposes its active single column");
            });
            add(prefix + "cascader-confirm", () -> cascader(dark), () -> {
                cascader.open(); cascader.previewKey("windows"); click(cascader.getConfirmButton());
            }, () -> check(!cascader.isOpen() && "windows".equals(cascader.getSelectedKey()) && changes == 1,
                "Only the explicit standard Confirm action commits the preview and closes"));
            add(prefix + "cascader-cancel", () -> cascader(dark), () -> {
                cascader.selectedKey("ios"); changes = 0; cascader.open(); cascader.previewKey("windows"); click(cascader.getCancelButton());
            }, () -> check(!cascader.isOpen() && "ios".equals(cascader.getSelectedKey()) && changes == 0,
                "Cancel preserves the prior value and sends no change callback"));
            add(prefix + "cascader-veto", () -> cascader(dark), () -> {
                cascader.open(); cascader.previewKey("windows"); cascader.addListener(veto()); click(cascader.getConfirmButton());
            }, () -> {
                check(cascader.isOpen() && cascader.getSelectedKey() == null && "windows".equals(cascader.getPreviewKey()) && changes == 0,
                    "A veto retains the popup and preview without committing"); geometry(cascader.getConfirmButton().getParent());
            });
            add(prefix + "cascader-keyboard-preview", () -> cascader(dark), () -> {
                cascader.open(); key(Input.Keys.DOWN); key(Input.Keys.RIGHT); key(Input.Keys.DOWN); key(Input.Keys.ENTER);
            }, () -> check(cascader.isOpen() && cascader.getSelectedKey() == null && "windows".equals(cascader.getPreviewKey()),
                "Directional and Enter navigation previews a leaf without accidentally confirming"));
            add(prefix + "cascader-row-action", () -> cascader(dark), () -> {
                cascader.open(); cascader.previewKey("desktop");
                UiVirtualList<UiCascader.Node> column = cascader.getColumnList(cascader.getActiveColumnIndex()); column.validate(); click(column.getRow(1));
            }, () -> check(cascader.isOpen() && "linux".equals(cascader.getPreviewKey()) && changes == 0,
                "A real sibling-row button previews the current item and keeps confirmation separate"));
            add(prefix + "cascader-static", () -> cascader(dark), () -> { cascader.open(); cascader.previewKey("windows"); }, () -> {
                long bindings = 0, creates = 0; for (int column = 0; column < cascader.getColumnCount(); column++) {
                    bindings += cascader.getColumnList(column).getBindCount(); creates += cascader.getColumnList(column).getCreatedRowCount();
                }
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                long afterBindings = 0, afterCreates = 0; for (int column = 0; column < cascader.getColumnCount(); column++) {
                    afterBindings += cascader.getColumnList(column).getBindCount(); afterCreates += cascader.getColumnList(column).getCreatedRowCount();
                }
                check(bindings == afterBindings && creates == afterCreates, "120 stable cascader frames neither recreate nor rebind column rows");
            });
            add(prefix + "cascader-dialog", () -> cascader(dark), () -> {
                cascader.remove();
                ui.overlays().dialog("多级选择 / Cascader", "", cascader, "完成 / Done", null); root.validate(); stage.act(0); stage.draw();
                cascader.open(); cascader.previewKey("windows"); stage.setKeyboardFocus(cascader.getConfirmButton()); key(Input.Keys.ENTER);
            }, () -> {
                check(!cascader.isOpen() && "windows".equals(cascader.getSelectedKey()) && changes == 1 && ui.overlays().dialogCount() == 1,
                    "A cascader inside an existing modal opens and confirms while retaining the original dialog");
                Actor focus = stage.getKeyboardFocus(), dialog = stage.getRoot().findActor("ui-dialog");
                check(focus != null && focus.getStage() == stage && dialog != null && (focus == dialog || focus.isDescendantOf(dialog)),
                    "Closing the cascader restores a live focus owner");
            });
            add(prefix + "cascader-focus-veto", () -> cascader(dark), () -> {
                cascader.columnWidth(1000); cascader.open();
                Actor original = stage.getKeyboardFocus();
                focusVetoOwner = original;
                focusVeto = new com.badlogic.gdx.scenes.scene2d.utils.FocusListener() {
                    @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
                };
                original.addListener(focusVeto);
                key(Input.Keys.DOWN); key(Input.Keys.RIGHT);
            }, () -> {
                check(cascader.isOpen() && cascader.getPreviewKey() == null && cascader.getActiveColumnIndex() == 0
                    && stage.getKeyboardFocus() == cascader.getColumnList(0) && cascader.getColumnList(0).isVisible(),
                    "Vetoed focus loss keeps the original visible column and leaves navigation uncommitted");
                focusVetoOwner.removeListener(focusVeto); focusVetoOwner = null; focusVeto = null;
            });
            add(prefix + "button-bar-action", () -> actionLayouts(dark), () -> click(buttonBar.getChildren().first()), () -> {
                check(changes == 1, "The adaptive action bar keeps standard pointer activation"); geometry(buttonBar); geometry(radial);
                if (width <= 390) check(buttonBar.isStacked(), "Long large-font actions automatically stack in a narrow area");
            });
            add(prefix + "radial-action", () -> actionLayouts(dark), () -> click(radial.getChildren().first()), () -> {
                check(changes == 11, "An automatically positioned radial button retains real pointer activation"); geometry(radial);
                Actor first = radial.getChildren().first();
                check(first.getY() + first.getHeight() / 2 > radial.getHeight() / 2, "A 90 degree starting angle places the first button above the center");
            });
            add(prefix + "action-layouts-static", () -> actionLayouts(dark), () -> {}, () -> {
                long measurements = buttonBar.getMeasurementCount() + radial.getMeasurementCount(), placements = buttonBar.getLayoutCount() + radial.getLayoutCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(measurements == buttonBar.getMeasurementCount() + radial.getMeasurementCount()
                    && placements == buttonBar.getLayoutCount() + radial.getLayoutCount(), "120 static rendered frames reuse action-bar and radial measurements and placements");
            });
            add(prefix + "virtual-grid-last", () -> virtualGrid(dark, false), () -> virtualGrid.scrollToIndex(99999), () -> {
                check(virtualGrid.getLastVisibleIndex() == 99999 && virtualGrid.getCell(99999) != null, "100,000-card grid directly reveals its final item");
                check(virtualGrid.getInstantiatedCellCount() <= 80 && virtualGrid.getCreatedCellCount() <= 80, "Grid actor pool is bounded by the viewport across all card data");
                check(((UiButton)virtualGrid.getCell(99999)).getText().contains("99999"), "Recycled last card displays its current data"); geometry(virtualGrid);
            });
            add(prefix + "virtual-grid-pointer", () -> virtualGrid(dark, false), () -> {
                virtualGrid.scrollToIndex(50000, true); root.validate(); click(virtualGrid.getCell(50000));
            }, () -> check(changes == 50000, "A real pointer click on a recycled grid card invokes its current item action"));
            add(prefix + "virtual-grid-wheel", () -> virtualGrid(dark, false), () -> {
                stage.setScrollFocus(virtualGrid.getScrollPane()); stage.scrolled(0, 1);
            }, () -> check(virtualGrid.getFirstVisibleIndex() > 0 && virtualGrid.getInstantiatedCellCount() <= 80, "Stage wheel scrolls virtual card rows with a bounded pool"));
            add(prefix + "virtual-grid-static", () -> virtualGrid(dark, false), () -> {}, () -> {
                long binds = virtualGrid.getBindCount(), creates = virtualGrid.getCreatedCellCount(), layout = virtualGrid.getLayoutCount(), placements = virtualGrid.getCellLayoutCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(binds == virtualGrid.getBindCount() && creates == virtualGrid.getCreatedCellCount() && layout == virtualGrid.getLayoutCount()
                    && placements == virtualGrid.getCellLayoutCount(), "120 static grid frames neither create, bind nor place cards again");
            });
            add(prefix + "virtual-grid-focused-reflow", () -> virtualGrid(dark, true), () -> {
                deckField = (UiTextField)virtualGrid.getCell(0); stage.setKeyboardFocus(deckField); virtualGrid.scrollToIndex(99999);
                virtualGrid.columns(3); virtualGrid.validate(); stage.keyTyped('X');
            }, () -> {
                check(virtualGrid.getCell(0) == deckField && "Asset 0X".equals(deckField.getText()), "A focused offscreen editor retains its item and actor when columns change");
                check(virtualGrid.getInstantiatedCellCount() <= 82, "An offscreen focused card adds bounded pool overhead");
            });
            add(prefix + "multi-select-preview", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); root.validate(); click(multiSelect.getList().getRow(0));
            }, () -> {
                check(multiSelect.isOpen() && multiSelect.getSelectedKeys().isEmpty() && multiSelect.getDraftKeys().equals(Arrays.asList("windows"))
                    && changes == 0, "Clicking an option toggles only the draft and keeps the popup open");
                check(((UiButton)multiSelect.getList().getRow(0)).getVariant() == UiButton.Variant.SECONDARY, "Draft selection has a persistent standard button highlight");
                geometry((Group)multiSelect.getConfirmButton().getParent());
            });
            add(prefix + "multi-select-confirm", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); multiSelect.toggleDraft("windows"); multiSelect.query("中文"); multiSelect.toggleDraft("android"); root.validate(); click(multiSelect.getConfirmButton());
            }, () -> check(!multiSelect.isOpen() && multiSelect.getSelectedKeys().equals(Arrays.asList("windows", "android")) && changes == 1,
                "Selections survive filtering and a standard Confirm commits one value transaction"));
            add(prefix + "multi-select-cancel", () -> multiSelect(dark, false), () -> {
                multiSelect.selectedKeys("windows"); changes = 0; multiSelect.open(); multiSelect.toggleDraft("android"); root.validate(); click(multiSelect.getCancelButton());
            }, () -> check(!multiSelect.isOpen() && multiSelect.getSelectedKeys().equals(Arrays.asList("windows")) && changes == 0, "Standard Cancel discards the entire multi-select draft"));
            add(prefix + "multi-select-keyboard", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); key(Input.Keys.DOWN); key(Input.Keys.ENTER);
            }, () -> check(multiSelect.isOpen() && multiSelect.getDraftKeys().equals(Arrays.asList("android")) && multiSelect.getSelectedKeys().isEmpty(),
                "Query arrows skip disabled choices and Enter toggles without committing"));
            add(prefix + "multi-select-value-veto", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); multiSelect.toggleDraft("windows"); multiSelect.addListener(veto()); multiSelect.confirmSelection();
            }, () -> check(multiSelect.isOpen() && multiSelect.getSelectedKeys().isEmpty() && multiSelect.getDraftKeys().equals(Arrays.asList("windows")) && changes == 0,
                "Cancelled confirmation retains the draft and committed value for retry"));
            add(prefix + "multi-select-empty", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); multiSelect.query("No such platform");
            }, () -> {
                check(multiSelect.isOpen() && multiSelect.getFilteredItems().isEmpty(), "An empty search preserves the popup and explicit confirmation controls");
                geometry((Group)multiSelect.getConfirmButton().getParent());
            });
            add(prefix + "multi-select-static", () -> multiSelect(dark, true), () -> multiSelect.open(), () -> {
                long filters = multiSelect.getFilterCount(), binds = multiSelect.getList().getBindCount(), creates = multiSelect.getList().getCreatedRowCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(filters == multiSelect.getFilterCount() && binds == multiSelect.getList().getBindCount() && creates == multiSelect.getList().getCreatedRowCount()
                    && multiSelect.getList().getInstantiatedRowCount() <= 24, "10,000 multi-select options neither refilter nor rebind on static frames");
            });
            add(prefix + "multi-select-dialog", () -> multiSelect(dark, false), () -> {
                multiSelect.remove(); ui.overlays().dialog("Platforms / 平台", "", multiSelect, "Done / 完成", null);
                multiSelect.open(); multiSelect.toggleDraft("windows"); root.validate(); click(multiSelect.getConfirmButton());
            }, () -> check(!multiSelect.isOpen() && multiSelect.getSelectedKeys().equals(Arrays.asList("windows")) && ui.overlays().dialogCount() == 1,
                "A multi-select popup confirms inside the existing dialog without replacing or closing its modal"));
            add(prefix + "multi-select-focus-veto", () -> multiSelect(dark, false), () -> {
                multiSelect.open(); multiSelect.toggleDraft("windows");
                focusVetoOwner = multiSelect.getQueryField(); focusVeto = new com.badlogic.gdx.scenes.scene2d.utils.FocusListener() {
                    @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
                };
                focusVetoOwner.addListener(focusVeto); multiSelect.confirmSelection();
            }, () -> {
                check(multiSelect.isOpen() && stage.getKeyboardFocus() == focusVetoOwner && multiSelect.getSelectedKeys().isEmpty(), "A query blur veto prevents hidden-focus confirmation");
                focusVetoOwner.removeListener(focusVeto); focusVetoOwner = null; focusVeto = null;
            });
            add(prefix + "multi-split-horizontal-drag", () -> advancedLayouts(dark, false), () -> dragDivider(multiSplit, 0, 20, 0), () -> {
                check(multiSplit.getPaneSize(multiSplit.getChildren().get(0)) > savedSizes[0] + 10, "Horizontal Stage drag grows the first pane");
                check(Math.abs(multiSplit.getPaneSize(multiSplit.getChildren().get(2)) - savedSizes[2]) < .2f && changes > 0, "Divider drag changes only its adjacent panes"); geometry(multiSplit);
            });
            add(prefix + "multi-split-vertical-drag", () -> advancedLayouts(dark, true), () -> dragDivider(multiSplit, 0, 0, -20), () -> {
                check(multiSplit.getPaneSize(multiSplit.getChildren().get(0)) > savedSizes[0] + 10, "Vertical Stage drag moves downward while growing the top pane"); geometry(multiSplit);
            });
            add(prefix + "multi-split-keyboard-veto", () -> advancedLayouts(dark, false), () -> {
                multiSplit.selectDivider(0); stage.setKeyboardFocus(multiSplit); key(Input.Keys.RIGHT);
                float accepted = multiSplit.getPaneSize(multiSplit.getChildren().first()); multiSplit.addListener(veto()); key(Input.Keys.LEFT);
                check(Math.abs(multiSplit.getPaneSize(multiSplit.getChildren().first()) - accepted) < .1f, "Cancelled divider changes restore accepted allocations");
            }, () -> check(multiSplit.getPaneSize(multiSplit.getChildren().first()) > savedSizes[0] && changes == 1,
                "Keyboard divider resizing dispatches exactly one accepted value change"));
            add(prefix + "multi-split-scroll-arbitration", () -> advancedLayouts(dark, false), () -> {
                content.add(tile("Scrollable content / 可滚动内容")).growX().height(height + 200); content.row(); root.validate();
                float x = multiSplit.getDividerPosition(0), y = multiSplit.getHeight() / 2;
                check(multiSplit.capturesPointerGesture(x, y, Input.Buttons.LEFT, 30, 2) && !multiSplit.capturesPointerGesture(x, y, Input.Buttons.LEFT, 2, 30),
                    "Only a divider-axis gesture claims the scroll pointer");
                dragDivider(multiSplit, 0, 0, 40);
            }, () -> {
                UiScrollPane outer = (UiScrollPane)content.getParent();
                check(outer.getScrollY() > 0 && changes == 0, "A vertical Stage drag on a horizontal divider scrolls the enclosing pane without resizing");
            });
            add(prefix + "weighted-grid-pointer", () -> advancedLayouts(dark, false), () -> click(weightedGrid.getChildren().get(1)), () -> {
                check(searches == 2, "A card spanning two grid rows retains its standard button action");
                check(weightedGrid.getRowSpan(weightedGrid.getChildren().get(1)) == 2 && weightedGrid.getColumnSpan(weightedGrid.getChildren().first()) == 2,
                    "Weighted dashboard retains explicit spans on both axes"); geometry(weightedGrid);
            });
            add(prefix + "advanced-layouts-static", () -> advancedLayouts(dark, false), () -> {}, () -> {
                long measured = multiSplit.getMeasurementCount() + weightedGrid.getMeasurementCount(), placed = multiSplit.getLayoutCount() + weightedGrid.getLayoutCount();
                for (int frame = 0; frame < 120; frame++) { stage.act(1f / 60); stage.draw(); }
                check(measured == multiSplit.getMeasurementCount() + weightedGrid.getMeasurementCount() && placed == multiSplit.getLayoutCount() + weightedGrid.getLayoutCount(),
                    "120 static rendered frames reuse split-pane and weighted-grid measurements and placements");
            });
            add(prefix + "calendar-pointer", () -> calendar(dark), () -> click(calendar.getDateButton(date(12))), () -> {
                check(date(12).equals(calendar.getValue()) && changes == 1, "A retained standard date button selects the expected day once"); geometry(calendar);
            });
            add(prefix + "calendar-keyboard", () -> calendar(dark), () -> {
                calendar.focusDate(date(6)); key(Input.Keys.RIGHT); key(Input.Keys.DOWN);
                check(date(6).equals(calendar.getValue()) && changes == 0, "Arrow navigation moves the date focus without committing"); key(Input.Keys.ENTER);
            }, () -> check(date(14).equals(calendar.getValue()) && changes == 1, "Enter commits the actual focused day"));
            add(prefix + "calendar-month-and-veto", () -> calendar(dark), () -> {
                click(calendar.getNextButton()); check(calendar.getDisplayedYear() == 2027 && calendar.getDisplayedMonth() == 1, "Next month crosses the year boundary");
                calendar.month(2026, 12); calendar.addListener(veto()); click(calendar.getDateButton(date(10)));
            }, () -> check(date(6).equals(calendar.getValue()) && changes == 0, "Cancelled day selection retains its original value"));
            add(prefix + "calendar-static", () -> calendar(dark), () -> {}, () -> {
                long binds = calendar.getBindCount(), measurements = calendar.getMeasurementCount(), layouts = calendar.getLayoutCount();
                for (int i = 0; i < 120; i++) { stage.act(1f / 60); stage.draw(); }
                check(binds == calendar.getBindCount() && measurements == calendar.getMeasurementCount() && layouts == calendar.getLayoutCount(), "42 retained day controls neither rebind nor remeasure on 120 static frames");
            });
            add(prefix + "date-range-preview", () -> dateRange(dark), () -> {
                dateRange.open(); click(dateRange.getCalendar().getDateButton(date(9))); click(dateRange.getCalendar().getDateButton(date(16)));
            }, () -> {
                check(dateRange.isOpen() && date(8).equals(dateRange.getStart()) && date(9).equals(dateRange.getDraftStart()) && date(16).equals(dateRange.getDraftEnd()) && changes == 0,
                    "Date clicks only preview a two-endpoint draft"); geometry((Group)dateRange.getConfirmButton().getParent());
            });
            add(prefix + "date-range-confirm", () -> dateRange(dark), () -> {
                dateRange.open(); click(dateRange.getCalendar().getDateButton(date(9))); click(dateRange.getCalendar().getDateButton(date(16))); click(dateRange.getConfirmButton());
            }, () -> check(!dateRange.isOpen() && date(9).equals(dateRange.getStart()) && date(16).equals(dateRange.getEnd()) && changes == 1, "The standard Confirm action commits the whole interval exactly once"));
            add(prefix + "date-range-cancel", () -> dateRange(dark), () -> {
                dateRange.open(); dateRange.previewDate(date(9)); click(dateRange.getCancelButton());
            }, () -> check(!dateRange.isOpen() && date(8).equals(dateRange.getStart()) && changes == 0, "Cancel discards the interval draft"));
            add(prefix + "date-range-single-day", () -> dateRange(dark), () -> {
                dateRange.setValue((UiDateRangePicker.Range)null); changes = 0; dateRange.open(); dateRange.getCalendar().month(2026, 12);
                click(dateRange.getCalendar().getDateButton(date(10))); click(dateRange.getCalendar().getDateButton(date(10))); click(dateRange.getConfirmButton());
            }, () -> check(!dateRange.isOpen() && date(10).equals(dateRange.getStart()) && date(10).equals(dateRange.getEnd()) && changes == 1, "Repeated activation of the same day creates a one-day inclusive interval"));
            add(prefix + "date-range-keyboard", () -> dateRange(dark), () -> {
                dateRange.open(); key(Input.Keys.RIGHT); key(Input.Keys.ENTER); key(Input.Keys.DOWN); key(Input.Keys.ENTER);
            }, () -> check(dateRange.isOpen() && date(9).equals(dateRange.getDraftStart()) && date(16).equals(dateRange.getDraftEnd()) && changes == 0,
                "Calendar Enter previews endpoints and leaves explicit confirmation available"));
            add(prefix + "date-range-veto", () -> dateRange(dark), () -> {
                dateRange.open(); dateRange.previewDate(date(10)); dateRange.addListener(veto()); dateRange.confirmSelection();
            }, () -> check(dateRange.isOpen() && date(8).equals(dateRange.getStart()) && date(10).equals(dateRange.getDraftStart()) && changes == 0, "Cancelled range confirmation preserves committed value and editable draft"));
            add(prefix + "date-range-focus-veto", () -> dateRange(dark), () -> {
                dateRange.open(); dateRange.previewDate(date(10)); focusVetoOwner = stage.getKeyboardFocus(); focusVeto = new com.badlogic.gdx.scenes.scene2d.utils.FocusListener() {
                    @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) { if (!focused) event.cancel(); }
                }; focusVetoOwner.addListener(focusVeto); dateRange.confirmSelection();
            }, () -> {
                check(dateRange.isOpen() && stage.getKeyboardFocus() == focusVetoOwner && date(8).equals(dateRange.getStart()), "A date-focus blur veto keeps its popup open without committing"); focusVetoOwner.removeListener(focusVeto);
            });
            add(prefix + "date-range-dialog", () -> dateRange(dark), () -> {
                dateRange.remove(); ui.overlays().dialog("Date interval / 日期区间", "", dateRange, "Done / 完成", null);
                dateRange.open(); dateRange.previewDate(date(9)); click(dateRange.getConfirmButton());
            }, () -> check(!dateRange.isOpen() && date(9).equals(dateRange.getStart()) && ui.overlays().dialogCount() == 1, "A range popup confirms inside an existing modal dialog"));
            add(prefix + "date-range-static", () -> dateRange(dark), () -> dateRange.open(), () -> {
                long bindings = dateRange.getCalendar().getBindCount(), measurements = dateRange.getCalendar().getMeasurementCount(), layouts = dateRange.getCalendar().getLayoutCount();
                for (int i = 0; i < 120; i++) { stage.act(1f / 60); stage.draw(); }
                check(bindings == dateRange.getCalendar().getBindCount() && measurements == dateRange.getCalendar().getMeasurementCount() && layouts == dateRange.getCalendar().getLayoutCount(), "An unchanged range popup reuses its calendar and geometry");
            });
            add(prefix + "dock-pointer", () -> dockAndScale(dark), () -> click(dock.getChildren().first()), () -> {
                check(changes == 1, "The first docked toolbar receives actual pointer input"); geometry(dock);
            });
            add(prefix + "scale-box-pointer", () -> dockAndScale(dark), () -> click(scaleAction), () -> {
                check(changes == 1, "The scaled button receives pointer input through inverse Scene2D transforms");
                check(scaleBox.getContentScaleX() > 0 && scaleBox.getContentScaleX() == scaleBox.getContentScaleY(), "Fit mode keeps a uniform positive canvas scale");
            });
            add(prefix + "scale-box-fill", () -> dockAndScale(dark), () -> scaleBox.mode(UiScaleBox.Mode.FILL), () -> {
                check(scaleBox.getContentWidth() * scaleBox.getContentScaleX() >= scaleBox.getWidth() - 8 && scaleBox.getContentHeight() * scaleBox.getContentScaleY() >= scaleBox.getHeight() - 8,
                    "Fill mode covers the clipped viewport");
                check(scaleBox.hit(1, scaleBox.getHeight() / 2, true) == null, "The padded clipping area cannot hit off-viewport content");
            });
            add(prefix + "dock-scale-static", () -> dockAndScale(dark), () -> {}, () -> {
                long measurements = dock.getMeasurementCount() + scaleBox.getMeasurementCount(), layouts = dock.getLayoutCount() + scaleBox.getLayoutCount();
                for (int i = 0; i < 120; i++) { stage.act(1f / 60); stage.draw(); }
                check(measurements == dock.getMeasurementCount() + scaleBox.getMeasurementCount() && layouts == dock.getLayoutCount() + scaleBox.getLayoutCount(), "Docked and scaled content retain all measurements and placements across static frames");
            });
        }
        String filter = System.getProperty("gdxui.expansion.filter");
        if (filter != null && !filter.isEmpty()) {
            String[] includes = filter.split(",");
            steps.removeIf(step -> {
                for (String include : includes) if (!include.trim().isEmpty() && step.name.contains(include.trim())) return false;
                return true;
            });
            if (steps.isEmpty()) throw new IllegalArgumentException("No expansion QA scenarios match: " + filter);
        }
        next();
    }
    private ChangeListener veto() { return new ChangeListener() { @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); } }; }
    private void reset(boolean dark, float font) {
        if (gallery != null) { gallery.dispose(); gallery = null; }
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.getRoot().clearChildren();
        subjectName = null;
        ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); ui.setReducedMotion(true); ui.setLocale("zh-CN");
        ui.metrics().setUiScale(1); ui.metrics().setFontScale(font); changes = searches = 0; searched = null;
    }
    private void base(boolean dark, float font) {
        reset(dark, font); root = new Table(); root.setFillParent(true); root.top().pad(16); root.defaults().minWidth(0); stage.addActor(root);
        content = new Table(); content.top(); content.defaults().minWidth(0);
        UiScrollPane scroll = new UiScrollPane(ui, content); scroll.setScrollingDisabled(true, false); scroll.setSmoothScrolling(false);
        root.add(scroll).grow().minSize(0);
    }
    private void addContent(Actor actor) { content.add(actor).growX().minWidth(0).padBottom(12); content.row(); subject = actor; }
    private void tags(boolean dark) {
        base(dark, 1.6f); tags = new UiTagInput(ui, "添加标签 / Add tag").tags("Mobile").maxTags(4).onChange(value -> changes++);
        addContent(tags);
    }
    private void choices(boolean dark) {
        base(dark, 1.6f);
        checkboxes = new UiCheckboxGroup(ui).addOption("desktop", "Desktop / 桌面").addOption("mobile", "Mobile / 移动")
            .addOption("locked", "Locked / 锁定").onChange(value -> changes++); checkboxes.optionDisabled("locked", true);
        radios = new UiRadioGroup(ui).addOption("stable", "Stable / 稳定", true).addOption("preview", "Preview / 预览")
            .addOption("nightly", "Nightly / 每日"); radios.optionDisabled("preview", true);
        addContent(checkboxes); addContent(radios);
    }
    private void collapse(boolean dark) {
        base(dark, 1.6f); collapseField = new UiTextField(ui, "正文 / Details");
        collapse = new UiCollapse(ui).addPane("first", "First / 第一项", collapseField, true)
            .addPane("second", "Second / 第二项", new UiLabel(ui, "另一组内容 / Another section").wrap(true)); addContent(collapse);
    }
    private void search(boolean dark) {
        base(dark, 1.6f);
        searchField = new UiSearchField(ui, "搜索 / Search").searchText(ui.tr("input.search"))
            .onChange(value -> changes++).onSearch(value -> { searches++; searched = value; });
        addContent(searchField);
    }
    private void avatars(boolean dark) {
        base(dark, 1.6f);
        avatarGroup = new UiAvatarGroup(ui).maxVisible(2).size(40).overlap(10)
            .add(new UiAvatar(ui, "Lin Chen")).add(new UiAvatar(ui, "Sam Lee"))
            .add(new UiAvatar(ui, "Maya Patel")).add(new UiAvatar(ui, "Alex Kim")).onOverflow(count -> changes = count);
        addContent(avatarGroup);
    }
    private void deck(boolean dark) {
        base(dark, 1.6f); deckField = new UiTextField(ui, "草稿 / Draft");
        deck = new UiDeckLayout(ui).pad(8).add("edit", deckField)
            .add("preview", tile("Preview / 预览，返回后保留原稿")); addContent(deck);
    }
    private void states(boolean dark) {
        base(dark, 1.6f); deckField = new UiTextField(ui).text("Preserved content");
        stateView = new UiStateView(ui, deckField).onRetry(() -> { changes++; stateView.setState(UiStateView.State.CONTENT); });
        addContent(stateView);
    }
    private void password(boolean dark) {
        base(dark, 1.6f);
        passwordField = new UiPasswordField(ui, "密码 / Password").text("Demo-password")
            .onChange(value -> changes++).onSubmit(() -> searches++);
        addContent(passwordField); passwordOutside = new UiButton(ui, "Outside / 外部操作"); addContent(passwordOutside);
    }
    private void virtualList(boolean dark, boolean editors) {
        base(dark, 1.6f);
        List<Integer> values = new ArrayList<Integer>(100000);
        for (int index = 0; index < 100000; index++) values.add(index);
        virtualList = new UiVirtualList<Integer>(ui, 38,
            () -> editors ? new UiTextField(ui) : new UiButton(ui, "", UiButton.Variant.GHOST), (actor, index) -> {
                if (actor instanceof UiTextField) ((UiTextField)actor).setText("Record " + index);
                else { UiButton button = (UiButton)actor; button.setText("记录 / Record " + index); button.onClick(() -> changes = index); }
            }).items(values);
        virtualList.getScrollPane().setSmoothScrolling(false);
        content.add(virtualList).growX().minWidth(0).height(240 * ui.fonts().getScaleMultiplier()); content.row(); subject = virtualList;
    }
    private void responsive(boolean dark) {
        base(dark, 1.6f); responsiveDraft = new UiTextField(ui, "草稿 / Draft");
        Table editor = new Table(); editor.add(responsiveDraft).growX().minWidth(0);
        responsive = new UiResponsiveLayout(ui).add("compact", 0, editor).add("wide", stage.getWidth() + 1, tile("Wide / 宽屏"));
        addContent(responsive);
    }
    private void uniform(boolean dark) {
        base(dark, 1.6f); uniform = new UiUniformGrid(ui, 3).gap(8).pad(8);
        for (int index = 1; index <= 6; index++) { final int value = index; uniform.add(new UiButton(ui, "0" + index).onClick(() -> changes = value)); }
        content.add(uniform).growX().minWidth(0).height(180); content.row(); subject = uniform;
    }
    private void commands(boolean dark, boolean many) {
        base(dark, 1.6f); commandPalette = new UiCommandPalette(ui).visibleRows(5).onExecute(command -> searches++);
        List<UiCommandPalette.Command> commands = new ArrayList<UiCommandPalette.Command>();
        if (many) for (int index = 0; index < 10000; index++) {
            final int value = index + 1;
            commands.add(UiCommandPalette.Command.action("record-" + index, "Record / 记录 " + index, () -> changes = value));
        } else {
            commands.add(UiCommandPalette.Command.action("new", "New / 新建", () -> changes = 1).group("项目 / Project"));
            commands.add(UiCommandPalette.Command.action("locked", "Locked / 锁定", () -> changes = -1).disabled(true));
            commands.add(UiCommandPalette.Command.action("save", "Save / 保存", () -> changes = 2).keywords("保存"));
        }
        commandPalette.commands(commands);
        content.add(commandPalette).growX().minWidth(0).height(320).padBottom(12); content.row(); subject = commandPalette;
    }
    private void cascader(boolean dark) {
        base(dark, 1.6f); cascader = new UiCascader(ui,
            new UiCascader.Node("desktop", "Desktop / 桌面端", new UiCascader.Node("windows", "Windows"), new UiCascader.Node("linux", "Linux")),
            new UiCascader.Node("mobile", "Mobile / 移动端", new UiCascader.Node("android", "Android"), new UiCascader.Node("ios", "iOS")))
            .popupSize(760, 320).onChange(node -> changes++); addContent(cascader);
    }
    private void actionLayouts(boolean dark) {
        base(dark, 1.6f); buttonBar = new UiButtonBar(ui).equalWidth(true).gap(8);
        buttonBar.add(new UiButton(ui, "Cancel / 取消").onClick(() -> changes = 1))
            .add(new UiButton(ui, "Save draft / 保存草稿").onClick(() -> changes = 2))
            .add(new UiButton(ui, "Publish / 发布").onClick(() -> changes = 3)); addContent(buttonBar);
        radial = new UiRadialLayout(ui).startAngle(90).pad(12);
        for (int i = 0; i < 4; i++) { final int value = i + 11; radial.add(new UiButton(ui, "", UiButton.Variant.SECONDARY)
            .icon(com.lzt841.gdxui.UiIcon.PLUS).onClick(() -> changes = value)); }
        content.add(radial).growX().minWidth(0).height(220); content.row(); subject = radial;
    }
    private void virtualGrid(boolean dark, boolean editors) {
        base(dark, 1.6f);
        virtualGrid = new UiVirtualGrid<Integer>(ui, 48, editors ? () -> new UiTextField(ui) : () -> new UiButton(ui, "", UiButton.Variant.SECONDARY),
            (actor, value) -> {
                if (actor instanceof UiTextField) ((UiTextField)actor).setText("Asset " + value);
                else { ((UiButton)actor).setText("Asset / 资源 " + value); ((UiButton)actor).onClick(() -> changes = value); }
            }).autoColumns(110).gap(8);
        List<Integer> records = new ArrayList<Integer>(100000); for (int i = 0; i < 100000; i++) records.add(i); virtualGrid.items(records);
        content.add(virtualGrid).growX().minWidth(0).height(260).padBottom(12); content.row(); subject = virtualGrid;
    }
    private void multiSelect(boolean dark, boolean many) {
        base(dark, 1.6f); multiSelect = new UiMultiSelect(ui).onChange(keys -> changes++);
        if (many) {
            List<UiMultiSelect.Option> options = new ArrayList<UiMultiSelect.Option>();
            for (int i = 0; i < 10000; i++) options.add(new UiMultiSelect.Option("platform-" + i, "Platform / 平台 " + i)); multiSelect.items(options);
        } else multiSelect.items(new UiMultiSelect.Option("windows", "Windows"), new UiMultiSelect.Option("locked", "Unavailable / 不可用", true),
            new UiMultiSelect.Option("android", "Android").keywords("中文", "移动"));
        addContent(multiSelect);
    }
    private void advancedLayouts(boolean dark, boolean vertical) {
        base(dark, 1.6f);
        multiSplit = new UiMultiSplitPane(ui, vertical ? UiMultiSplitPane.Orientation.VERTICAL : UiMultiSplitPane.Orientation.HORIZONTAL).dividerSize(10);
        for (int i = 0; i < 3; i++) {
            UiButton pane = new UiButton(ui, String.valueOf(i + 1), UiButton.Variant.SECONDARY);
            multiSplit.add(pane, 1).minimum(pane, 24);
        }
        multiSplit.onChange(pane -> changes++); content.add(multiSplit).growX().minWidth(0).height(210).padBottom(16); content.row();
        weightedGrid = new UiWeightedGrid(ui, 2, 3).columnWeight(0, 2).rowWeight(0, 0).gap(8);
        for (int i = 0; i < 4; i++) {
            final int value = i + 1; UiButton button = new UiButton(ui, i == 0 ? "Dashboard" : "Card " + value, UiButton.Variant.SECONDARY).onClick(() -> searches = value);
            if (i == 0) weightedGrid.add(button, 0, 0, 2, 1); else if (i == 1) weightedGrid.add(button, 0, 1, 1, 2); else weightedGrid.add(button, 1, i - 1);
        }
        content.add(weightedGrid).growX().minWidth(0).height(260); content.row(); subject = multiSplit;
        root.validate(); savedSizes = new float[3]; for (int i = 0; i < 3; i++) savedSizes[i] = multiSplit.getPaneSize(multiSplit.getChildren().get(i));
    }
    private void dragDivider(UiMultiSplitPane split, int index, float dx, float dy) {
        boolean horizontal = split.getOrientation() == UiMultiSplitPane.Orientation.HORIZONTAL;
        Vector2 start = stage.stageToScreenCoordinates(split.localToStageCoordinates(new Vector2(horizontal ? split.getDividerPosition(index) : split.getWidth() / 2,
            horizontal ? split.getHeight() / 2 : split.getDividerPosition(index))));
        stage.touchDown(Math.round(start.x), Math.round(start.y), 0, Input.Buttons.LEFT);
        for (int i = 1; i <= 3; i++) stage.touchDragged(Math.round(start.x + dx * i / 3), Math.round(start.y - dy * i / 3), 0);
        stage.touchUp(Math.round(start.x + dx), Math.round(start.y - dy), 0, Input.Buttons.LEFT);
    }
    private UiPanel tile(String text) {
        UiPanel tile = new UiPanel(ui).pad(8); tile.add(new UiLabel(ui, text, 12).wrap(true)).growX().minWidth(0); return tile;
    }
    private static UiDateTime date(int day) { return new UiDateTime(2026, 12, day, 0, 0); }
    private void calendar(boolean dark) {
        base(dark, 1.6f); calendar = new UiCalendar(ui, date(6)).selectedRange(date(8), date(14)).onChange(value -> changes++); addContent(calendar); root.validate();
    }
    private void dateRange(boolean dark) {
        base(dark, 1.6f); dateRange = new UiDateRangePicker(ui).value(date(8), date(14)).onChange(value -> changes++); addContent(dateRange); root.validate();
    }
    private void dockAndScale(boolean dark) {
        base(dark, 1.6f); dock = new UiDockLayout(ui).gap(6);
        dock.add(new UiButton(ui, "Tools / 工具").onClick(() -> changes++), UiDockLayout.Edge.TOP);
        dock.add(new UiButton(ui, "Ready / 就绪").onClick(() -> changes++), UiDockLayout.Edge.BOTTOM);
        dock.add(new UiConstrainedBox(ui, new UiButton(ui, "Files").fontSize(12).contentPadding(2)).width(52), UiDockLayout.Edge.LEFT);
        Table body = new Table(); body.add(new UiTextField(ui).text("Retained draft")).grow().minSize(0); dock.add(body);
        content.add(dock).growX().minWidth(0).height(190).padBottom(12); content.row();
        UiPanel canvas = new UiPanel(ui).pad(8); scaleAction = new UiButton(ui, "Preview / 预览", UiButton.Variant.PRIMARY).onClick(() -> changes++);
        canvas.add(scaleAction).grow().minSize(0); scaleBox = new UiScaleBox(ui, canvas).contentSize(400, 180).pad(4);
        content.add(scaleBox).growX().minWidth(0).height(130); content.row(); root.validate(); subject = dock;
    }
    private void layouts(boolean dark, float font) {
        base(dark, font);
        UiPanel rail = new UiPanel(ui).pad(6); rail.add(new UiLabel(ui, "侧栏", 12).wrap(true)).width(38).minWidth(0);
        border = new UiBorderLayout(ui).gap(6).top(tile("工具栏")).bottom(tile("状态栏")).left(rail).center(tile("工作区"));
        content.add(border).growX().minWidth(0).height(220).padBottom(12); content.row();
        grid = new UiGridLayout(ui).columns(3).gap(6).add(tile("跨三列 / Three columns"), 3).add(tile("一列")).add(tile("两列"), 2); addContent(grid);
        masonry = new UiMasonryLayout(ui).minColumnWidth(130).maxColumns(3).gap(6)
            .add(tile("Short / 短")).add(tile("较长内容随列宽自然换行 / A longer card which wraps naturally at narrow widths."))
            .add(tile("清单\n设计\n开发\n验证")); addContent(masonry);
        tags = new UiTagInput(ui).tags("Desktop", "Mobile", "中文长标签与 emoji 😀"); addContent(tags);
        UiPanel background = tile("Stretch surface / 背景随宽度变化");
        UiBadge badge = new UiBadge(ui, "TOP", UiBadge.Tone.ACCENT);
        anchors = new UiAnchorLayout(ui).pad(8).add(background).anchors(background, 0, 0, 1, 1)
            .add(badge).anchors(badge, 1, 1, 1, 1).align(badge, com.badlogic.gdx.utils.Align.topRight);
        content.add(anchors).growX().minWidth(0).height(160).padBottom(12); content.row();
        constrained = new UiConstrainedBox(ui).maxWidth(280).actor(tile("约束宽度的内容随实际宽度换行 / Readable constrained content."));
        addContent(constrained);
    }
    private long measurements() { return border.getMeasurementCount() + grid.getMeasurementCount() + masonry.getMeasurementCount() + tags.getMeasurementCount() + anchors.getMeasurementCount() + constrained.getMeasurementCount(); }
    private long placements() { return border.getLayoutCount() + grid.getLayoutCount() + masonry.getLayoutCount() + tags.getLayoutCount() + anchors.getLayoutCount() + constrained.getLayoutCount(); }
    private void gallery(boolean dark, float font, String type, String name) {
        reset(dark, font);
        String previousPage = System.getProperty("gdxui.page"), previousQuery = System.getProperty("gdxui.query");
        System.setProperty("gdxui.page", "Components");
        System.setProperty("gdxui.query", "new " + type + ("UiVirtualList".equals(type) || "UiVirtualGrid".equals(type) ? "<" : "("));
        try { gallery = new ComponentGallery(ui); }
        finally { restoreProperty("gdxui.page", previousPage); restoreProperty("gdxui.query", previousQuery); }
        ui.metrics().setUiScale(1); ui.metrics().setFontScale(font); ui.setLocale("zh-CN"); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light()); ui.setReducedMotion(true);
        root = gallery; root.setFillParent(true); stage.addActor(root); root.validate(); subjectName = name; subject = root.findActor(name);
    }
    private void restoreProperty(String key, String value) { if (value == null) System.clearProperty(key); else System.setProperty(key, value); }
    private void revealGallerySubject() {
        if (subjectName == null || subject == null) return;
        Actor ancestor = subject.getParent();
        while (ancestor != null && !(ancestor instanceof UiScrollPane)) ancestor = ancestor.getParent();
        if (ancestor instanceof UiScrollPane) {
            UiScrollPane pane = (UiScrollPane)ancestor;
            pane.setSmoothScrolling(false);
            Vector2 point = pane.getActor().stageToLocalCoordinates(subject.localToStageCoordinates(new Vector2()));
            pane.scrollTo(point.x, point.y, subject.getWidth(), subject.getHeight(), false, true);
            pane.updateVisualScroll();
        }
    }
    private void geometry(Group parent) {
        check(parent != null, "Component is attached"); if (parent instanceof Layout) ((Layout)parent).validate();
        if (parent instanceof UiScaleBox) {
            UiScaleBox box = (UiScaleBox)parent;
            check(Float.isFinite(box.getContentScaleX()) && Float.isFinite(box.getContentScaleY()), "Scaled canvas transforms are finite");
            return;
        }
        for (Actor child : parent.getChildren()) if (child.isVisible()) {
            check(Float.isFinite(child.getX()) && Float.isFinite(child.getY()) && Float.isFinite(child.getWidth()) && Float.isFinite(child.getHeight()), "Child geometry is finite");
            check(child.getX() >= -.6f && child.getRight() <= parent.getWidth() + .6f, "Child fits horizontal bounds: " + child.getClass().getSimpleName()
                + " x=" + child.getX() + " width=" + child.getWidth() + " parent=" + parent.getClass().getSimpleName() + " width=" + parent.getWidth());
            check(child.getY() >= -.6f && child.getTop() <= parent.getHeight() + .6f, "Child fits vertical bounds: " + child.getClass().getSimpleName()
                + " y=" + child.getY() + " height=" + child.getHeight() + " parent=" + parent.getClass().getSimpleName() + " height=" + parent.getHeight());
            if (child instanceof Group && !(child instanceof UiScrollPane) && !(parent instanceof UiScaleBox)) {
                if (child instanceof UiScaleBox) {
                    com.badlogic.gdx.math.Rectangle viewport = ((UiScaleBox)child).getViewportBounds(new com.badlogic.gdx.math.Rectangle());
                    check(viewport.x >= 0 && viewport.y >= 0 && viewport.x + viewport.width <= child.getWidth() + .01f && viewport.y + viewport.height <= child.getHeight() + .01f, "Scaled canvas viewport stays inside its allocated bounds");
                } else geometry((Group)child);
            }
        }
    }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    private void click(Actor actor) {
        check(actor != null, "Interactive control exists");
        Vector2 point = stage.stageToScreenCoordinates(actor.localToStageCoordinates(new Vector2(actor.getWidth() * .5f, actor.getHeight() * .5f)));
        stage.touchDown(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT);
        stage.touchUp(Math.round(point.x), Math.round(point.y), 0, Input.Buttons.LEFT);
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() { frames = phase = 0; System.out.println("EXPANSION_START " + steps.get(current).name); steps.get(current).setup.run(); }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            if (frames < 14 || !ready && frames < 900) return;
            check(ready, "Incremental glyph generation settles before assertions");
            // The responsive shell can replace its previews during the first
            // act after a phone-width window is attached. Inspect the live tree.
            if (subjectName != null) subject = root.findActor(subjectName);
            if (phase == 0) { steps.get(current).action.run(); revealGallerySubject(); phase = 1; frames = 0; return; }
            steps.get(current).verify.run(); super.render(); capture(steps.get(current).name + ".png"); writeReports();
            if (++current == steps.size()) { finished = true; System.out.println("COMPONENT_EXPANSION_QA_OK captures=" + steps.size() + " size=" + width + "x" + height); Gdx.app.exit(); }
            else next();
        } catch (RuntimeException | AssertionError error) {
            finished = true; report.append("FAIL ").append(steps.get(current).name).append(": ").append(error).append('\n');
            try { capture(steps.get(current).name + "-FAILED.png"); } catch (Throwable ignored) { }
            writeReports(); throw new IllegalStateException("Component expansion QA failed", error);
        }
    }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message); report.append("PASS ").append(steps.get(current).name).append(": ").append(message).append('\n');
    }
    private void capture(String name) {
        FileHandle file = new FileHandle(output).child(name); file.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(file, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');
    }
    private void writeReports() {
        FileHandle directory = new FileHandle(output); directory.mkdirs();
        directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
}
