import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.markdown.MarkdownParser;
import com.lzt841.gdxui.markdown.MarkdownView;
import com.lzt841.gdxui.text.UiTextBoundary;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiScrollPane;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Real GL framebuffer and Scene2D-input coverage of rendered Markdown selection.
 * Touch cases deliberately inject a touch interaction mode on the desktop backend;
 * this fixture does not claim to validate a physical Android/iOS clipboard or IME.
 */
public final class MarkdownSelectionQaLauncher extends UiApplication {
    private static final String EMOJI = "👩🏽‍💻";
    private static final String SOURCE = "# Selection / 文本选择\n\n"
        + "Start **bold** + _italic_ 中文选择 " + EMOJI + " mixed text and [link label](qa://selection).\n\n"
        + "Second paragraph keeps a separate logical line.\n\n"
        + "- [x] Finished task\n- [ ] Pending task\n- Ordinary item\n\n"
        + "| Name | State |\n| --- | --- |\n| Alpha | Ready |\n| 中文 | 可用 |\n\n"
        + "```text\n  preserve  spaces\n\tand a tab\n```\n";
    private static final String TOUCH_SOURCE = "# Touch selection\n\n"
        + "Select touchword with a long press. 中文 " + EMOJI + ".\n\n";
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final List<Runnable> parseJobs = new ArrayList<Runnable>();
    private final StringBuilder report = new StringBuilder();
    private final StringBuilder manifest = new StringBuilder();
    private MarkdownView document;
    private UiScrollPane outer;
    private int index, frames, phase, expectedAnchor, expectedCaret, changes, links;
    private long layoutsBefore;
    private float beforeInner, beforeOuter;
    private String expectedText, beforeSource;
    private Vector2 activePoint;
    private boolean finished;

    private static final class Step {
        final String name;
        final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) {
            this.name = name; this.setup = setup; this.action = action; this.verify = verify;
        }
    }

    private MarkdownSelectionQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        com.lzt841.gdxui.markdown.commonmark.CommonMarkBackend.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setWindowedMode(width, height);
        config.setTitle("GdxUI Markdown selection interaction QA");
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(90);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new MarkdownSelectionQaLauncher(width, height, args[2]), config);
    }

    @Override protected void build(UiContext context, UiStage stage) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        report.append("Markdown selection GL QA ").append(width).append('x').append(height)
            .append("\nTouch input is simulated on the real desktop Stage.\n");
        manifest.append("capture\twidth\theight\n");
        for (final boolean dark : new boolean[] {false, true}) {
            final String prefix = dark ? "dark/" : "light/";
            add(prefix + "rendered-copy-semantics", () -> {
                base(dark, "Markdown · rendered text"); mount(SOURCE, false);
            }, () -> document.selectAll(), () -> {
                String text = document.getPlainText();
                check(text.contains("Start bold + italic 中文选择 " + EMOJI), "Styled text copies without Markdown delimiters");
                check(text.contains("[x] Finished task\n[ ] Pending task"), "Task markers and logical item breaks survive copying");
                check(text.contains("Ordinary item"), "Ordinary list text is included");
                check(text.contains("Name\tState\nAlpha\tReady\n中文\t可用"), "Table text is row-major with tab-delimited cells");
                check(text.contains("  preserve  spaces\n\tand a tab"), "Code indentation, consecutive spaces and tabs survive copying");
                check(!text.contains("qa://selection") && !text.contains("```"), "Link destinations and code fences are absent from displayed plain text");
                check(text.equals(document.getSelectedText()), "Select all includes the complete rendered projection");
                int tab = text.indexOf("\tand a tab");
                Rectangle tabBefore = document.getTextCaretBounds(tab), tabAfter = document.getTextCaretBounds(tab + 1);
                near(ui.fonts().monoAdvance("    ", 12), tabAfter.x - tabBefore.x,
                    "Code tabs render as four spaces while retaining one source/selection offset");
                verifyCaretRoundTrips(at("Start"), at(" mixed"), 20);
                int emoji = at(EMOJI);
                document.select(emoji + 1, emoji + EMOJI.length() - 1);
                check(document.getSelectionAnchor() == emoji && document.getSelectionCaret() == emoji,
                    "Programmatic endpoints inside an emoji cluster both floor to its start");
                document.selectAll();
            });
            add(prefix + "mouse-forward-cjk-emoji", () -> {
                document.clearSelection(); changes = 0; links = 0;
                document.onSelectionChanged(view -> changes++).onLink(target -> links++);
            }, () -> {
                expectedAnchor = at("bold"); expectedCaret = at(EMOJI) + EMOJI.length();
                expectedText = plain().substring(expectedAnchor, expectedCaret);
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Mouse drag crosses styled runs, CJK and a complete emoji grapheme");
                check(changes > 0, "A real input gesture emits selection changes");
                check(links == 0, "Selection does not activate links");
                check(!document.getScrollPane().isDragging(), "Text selection releases its pointer ownership cleanly");
            });
            add(prefix + "mouse-reverse-drag", () -> { }, () -> {
                drag(caret(expectedCaret), caret(expectedAnchor), Input.Buttons.LEFT);
            }, () -> {
                check(expectedText.equals(document.getSelectedText()), "Reverse drag retains the same selected text");
                check(document.getSelectionAnchor() == expectedCaret && document.getSelectionCaret() == expectedAnchor,
                    "Reverse selection retains its anchor/caret direction");
            });
            add(prefix + "shift-click-extension", () -> { }, () -> {
                document.select(expectedAnchor, expectedAnchor);
                modifiers(false, true, () -> tap(caret(expectedCaret), Input.Buttons.LEFT));
            }, () -> selection(expectedAnchor, expectedCaret, "Shift-click extends from the existing anchor"));
            add(prefix + "keyboard-select-all-copy", () -> {
                // Allow clipboard observers to release the setup write before
                // the actual user action; both use the real OS clipboard.
                Gdx.app.getClipboard().setContents("markdown-selection-qa-sentinel");
            }, () -> {
                commandKey(Input.Keys.A, false); commandKey(Input.Keys.C, false);
            }, () -> {
                check(plain().equals(document.getSelectedText()), "Ctrl+A selects the entire displayed document");
                check(plain().equals(Gdx.app.getClipboard().getContents()), "Ctrl+C writes actual rendered text to the backend clipboard");
            });
            add(prefix + "mouse-context-menu", () -> {
                document.select(expectedAnchor, expectedCaret);
            }, () -> tap(caret(expectedAnchor + 1), Input.Buttons.RIGHT), () -> {
                check(ui.overlays().contextMenuCount() == 1, "Right-click opens the shared context menu");
                check(stage.getRoot().findActor("gdxui-context-menu") != null, "Context menu is attached to the Stage");
                check(expectedText.equals(document.getSelectedText()), "Right-click inside the selection preserves it");
            });
            add(prefix + "font-scale-160-selection", () -> {
                while (ui.overlays().dismissTop()) { }
                ui.metrics().setFontScale(1.6f);
            }, () -> { }, () -> {
                selection(expectedAnchor, expectedCaret, "Font-scale reflow preserves logical selection offsets");
                Rectangle bounds = document.getTextCaretBounds(expectedAnchor);
                check(bounds.height > 15, "Caret geometry reflects the larger font");
                check(document.hitText(bounds.x, bounds.y + bounds.height / 2) == expectedAnchor,
                    "Scaled text hit testing round-trips a visible caret");
                verifyCaretRoundTrips(at("Start"), at(" mixed"), 20);
            });
            add(prefix + "width-reflow-selection", () -> {
                document.setWidth((width - 32) * .86f); document.invalidateHierarchy();
            }, () -> { }, () -> {
                selection(expectedAnchor, expectedCaret, "Width reflow preserves the same selected rendered text");
                verifyCaretRoundTrips(at("Start"), at(" mixed"), 20);
                Rectangle first = document.getTextCaretBounds(0);
                check(first.y >= 0 && first.y + first.height <= document.getHeight() + .5f,
                    "Width-dependent wrapping keeps the first heading row inside the viewport at scroll zero");
                inner().setScrollPercentY(1); inner().updateVisualScroll();
                Rectangle last = document.getTextCaretBounds(plain().length());
                check(last.y >= 0 && last.y + last.height <= document.getHeight() + .5f,
                    "Width-dependent wrapping keeps the final code line reachable at the bottom edge");
                inner().setScrollY(0); inner().updateVisualScroll();
            });
            add(prefix + "repeated-block-original-offsets", () -> {
                base(dark, "Markdown · duplicate block offsets"); mount(repeatedSource(), false);
            }, () -> {
                expectedAnchor = plain().indexOf("Repeated", at("Repeated") + 1);
                expectedCaret = plain().indexOf(EMOJI, expectedAnchor) + EMOJI.length();
                expectedText = plain().substring(expectedAnchor, expectedCaret);
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Identical block occurrences retain distinct global text offsets");
                verifyCaretRoundTrips(expectedAnchor, expectedCaret, 12);
                check(document.getTextCaretBounds(at("Repeated")).y > document.getTextCaretBounds(expectedAnchor).y + 10,
                    "Second identical block has its own geometry below the first occurrence");
            });
            add(prefix + "repeated-block-cache-after-insert", () -> {
                beforeSource = document.getDisplayedMarkdown();
                document.setMarkdown("# Inserted heading\n\n" + beforeSource);
                check(document.getSelectedText().isEmpty(), "Replacing source resets the old duplicate-block selection");
            }, () -> {
                expectedAnchor = plain().indexOf("Repeated", at("Repeated") + 1);
                expectedCaret = plain().indexOf(EMOJI, expectedAnchor) + EMOJI.length();
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                check(document.getLastReusedBlockCount() >= 3, "Inserting a heading reuses all three identical paragraph layouts");
                check(document.getLastLaidOutBlockCount() <= 1, "Only the inserted heading requires fresh block layout");
                selection(expectedAnchor, expectedCaret, "Reused second-block geometry maps to shifted global selection offsets");
                check(expectedText.equals(document.getSelectedText()), "Cached geometry selects exactly the previous rendered duplicate text");
                verifyCaretRoundTrips(expectedAnchor, expectedCaret, 12);
            });
            add(prefix + "mouse-list-through-table", () -> {
                base(dark, "Markdown · list / table / code selection"); mount(blockSelectionSource(), false);
            }, () -> {
                expectedAnchor = at("First"); expectedCaret = at("Value ") + "Value ".length() + EMOJI.length();
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Mouse drag selects continuously from a list through multiple table cells");
                check(document.getSelectedText().contains("A\tB\nCell 中文\tValue " + EMOJI),
                    "Cross-block pointer selection preserves table tabs / row breaks and emoji");
            });
            add(prefix + "mouse-table-cell-to-cell", () -> { }, () -> {
                expectedAnchor = at("Cell 中文"); expectedCaret = at("Value ") + "Value ".length() + EMOJI.length();
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Mouse drag between table cells uses row-major global text offsets");
                check(("Cell 中文\tValue " + EMOJI).equals(document.getSelectedText()), "Copying a selected table row separates cells with a tab");
            });
            add(prefix + "mouse-table-through-code", () -> { }, () -> {
                expectedAnchor = at("Value "); expectedCaret = at("\tend") + "\tend".length();
                drag(caret(expectedAnchor), caret(expectedCaret), Input.Buttons.LEFT);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Mouse drag crosses a table cell into the following code block");
                check(document.getSelectedText().contains("  code  中文\n\tend"), "Pointer selection preserves code indentation and spacing");
            });
            add(prefix + "mouse-double-click-word", () -> {
                base(dark, "Markdown · mouse selection"); mount(TOUCH_SOURCE, false);
            }, () -> {
                Vector2 p = wordPoint("touchword"); tap(p, Input.Buttons.LEFT); tap(p, Input.Buttons.LEFT);
            }, () -> check("touchword".equals(document.getSelectedText()), "Double-click selects a complete word"));
            add(prefix + "mouse-triple-click-paragraph", () -> {
                base(dark, "Markdown · paragraph selection"); mount(TOUCH_SOURCE, false);
            }, () -> {
                Vector2 p = wordPoint("touchword");
                tap(p, Input.Buttons.LEFT); tap(p, Input.Buttons.LEFT); tap(p, Input.Buttons.LEFT);
            }, () -> {
                check(document.getSelectedText().startsWith("Select touchword with a long press."), "Triple-click selects a logical paragraph across wrapped rows");
                check(document.getSelectedText().contains(EMOJI), "Paragraph selection includes its trailing CJK / emoji text");
            });
            add(prefix + "touch-swipe-scroll", () -> {
                base(dark, "Markdown · touch pan"); mount(longSource(), false);
                document.interactionMode(MarkdownView.InteractionMode.TOUCH);
            }, () -> {
                beforeInner = inner().getScrollY();
                Vector2 start = point(document.getWidth() * .55f, document.getHeight() * .30f);
                drag(start, new Vector2(start.x, start.y + 135), Input.Buttons.LEFT);
                inner().cancel();
            }, () -> {
                check(inner().getScrollY() > beforeInner + 40, "An ordinary one-finger swipe scrolls the Markdown document");
                check(document.getSelectedText().isEmpty(), "A swipe does not create a text selection");
                check(stage.getRoot().findActor("markdown-selection-toolbar") == null, "A swipe does not summon selection actions");
            });
            add(prefix + "touch-long-press", () -> {
                base(dark, "Markdown · long press / handles"); mount(longSource(), false);
                document.interactionMode(MarkdownView.InteractionMode.TOUCH);
            }, () -> {
                beforeInner = inner().getScrollY(); longPress(wordPoint("touchword"));
            }, () -> {
                check("touchword".equals(document.getSelectedText()), "Touch long press selects the intended word");
                near(beforeInner, inner().getScrollY(), "Long press does not move the scroll position");
                check(handle(true).width > 0 && handle(false).width > 0, "Both visible touch handles expose real hit geometry");
                check(stage.getRoot().findActor("markdown-selection-toolbar") != null, "Long press displays the local selection toolbar");
            });
            add(prefix + "touch-handle-crossing", () -> { }, () -> {
                int end = document.getSelectionEnd();
                expectedAnchor = end; expectedCaret = end + " with".length();
                Rectangle handle = handle(true);
                Vector2 from = point(handle.x + handle.width / 2, handle.y + handle.height / 2);
                Rectangle target = document.getTextCaretBounds(expectedCaret);
                Vector2 to = point(target.x, target.y - 7);
                drag(from, to, Input.Buttons.LEFT);
                expectedText = plain().substring(expectedAnchor, expectedCaret);
            }, () -> {
                selection(expectedAnchor, expectedCaret, "Dragging a handle through the other endpoint continues selection without getting stuck");
                check(handle(true).width > 0 && handle(false).width > 0, "Crossed handles remain visible and operable");
            });
            add(prefix + "touch-toolbar-copy", () -> {
                Gdx.app.getClipboard().setContents("touch-copy-qa-sentinel");
            }, () -> {
                expectedText = document.getSelectedText();
                Actor copy = stage.getRoot().findActor("markdown-selection-copy");
                check(copy != null, "Touch toolbar contains a copy command");
                tap(center(copy), Input.Buttons.LEFT);
            }, () -> check(expectedText.equals(Gdx.app.getClipboard().getContents()), "Tapping touch Copy uses the real clipboard"));
            add(prefix + "touch-toolbar-select-all", () -> { }, () -> {
                longPress(wordPoint("touchword"));
                Actor all = stage.getRoot().findActor("markdown-selection-all");
                check(all != null, "Touch toolbar contains a select-all command");
                tap(center(all), Input.Buttons.LEFT);
            }, () -> check(plain().equals(document.getSelectedText()), "Touch select-all selects every logical block"));
            add(prefix + "selected-long-document-scroll-cache", () -> {
                document.selectAll(); layoutsBefore = document.getLayoutCount();
            }, () -> {
                inner().setScrollPercentY(.65f); inner().updateVisualScroll();
                for (int i = 0; i < 12; i++) stage.act(1f / 60f);
            }, () -> {
                check(document.getLayoutCount() == layoutsBefore, "Scrolling an all-selected long document does not trigger full text reflow");
                check(plain().equals(document.getSelectedText()), "Viewport culling does not shorten a full-document selection");
            });
            add(prefix + "mouse-nested-edge-autoscroll", () -> {
                base(dark, "Markdown · nested selection scroll"); mount(longSource(), true);
            }, () -> {
                beforeInner = inner().getScrollY(); beforeOuter = outer.getScrollY();
                Vector2 from = caret(at("touchword"));
                activePoint = point(Math.min(110, document.getWidth() * .6f), 7);
                down(from, 0, Input.Buttons.LEFT); move(from, activePoint, 0);
                for (int i = 0; i < 15; i++) stage.act(.08f);
            }, () -> {
                check(inner().getScrollY() > beforeInner + 15, "Mouse selection near the viewport edge auto-scrolls its Markdown pane");
                near(beforeOuter, outer.getScrollY(), "Nested outer scrolling does not compete with text selection auto-scroll");
                check(!document.getSelectedText().isEmpty(), "Edge scrolling extends the text selection");
                up(activePoint, 0, Input.Buttons.LEFT);
            });
            add(prefix + "touch-nested-handle-autoscroll", () -> {
                base(dark, "Markdown · touch handle edge scroll"); mount(longSource(), true);
                document.interactionMode(MarkdownView.InteractionMode.TOUCH);
            }, () -> {
                longPress(wordPoint("touchword"));
                beforeInner = inner().getScrollY(); beforeOuter = outer.getScrollY();
                Rectangle h = handle(false);
                check(h.width > 0, "Nested fixture exposes a touch handle");
                Vector2 from = point(h.x + h.width / 2, h.y + h.height / 2);
                activePoint = point(Math.min(110, document.getWidth() * .6f), 7);
                down(from, 0, Input.Buttons.LEFT); move(from, activePoint, 0);
                for (int i = 0; i < 15; i++) stage.act(.08f);
            }, () -> {
                check(inner().getScrollY() > beforeInner + 15, "Dragging a touch handle near an edge auto-scrolls the inner document");
                near(beforeOuter, outer.getScrollY(), "Touch handle auto-scroll leaves the outer pane in place");
                up(activePoint, 0, Input.Buttons.LEFT);
            });
            add(prefix + "link-click-and-selection", () -> {
                base(dark, "Markdown · link arbitration");
                mount("# Links\n\nBefore [link label](qa://selection) after.\n", false);
                links = 0; document.onLink(target -> { if ("qa://selection".equals(target)) links++; });
            }, () -> {
                tap(wordPoint("label"), Input.Buttons.LEFT);
                check(links == 1, "An ordinary click still activates a Markdown link");
                drag(caret(at("Before")), caret(at(" after") + " after".length()), Input.Buttons.LEFT);
            }, () -> {
                check(links == 1, "Dragging a selection across a link does not activate it again");
                check(document.getSelectedText().contains("link label"), "Link display text participates in selection");
            });
            add(prefix + "cancel-and-second-pointer", () -> {
                document.clearSelection(); document.interactionMode(MarkdownView.InteractionMode.TOUCH);
            }, () -> {
                Vector2 link = wordPoint("label");
                down(link, 0, Input.Buttons.LEFT);
                down(new Vector2(link.x + 20, link.y - 12), 1, Input.Buttons.LEFT);
                stage.cancelTouchFocus();
                up(link, 0, Input.Buttons.LEFT); up(link, 1, Input.Buttons.LEFT);
                stage.act(.7f);
            }, () -> {
                check(links == 1, "Cancelled / multiple-pointer gestures do not accidentally activate a link");
                check(ui.overlays().contextMenuCount() == 0, "Cancelling input does not leave an orphan context menu");
                check(stage.getRoot().findActor("markdown-selection-toolbar") == null, "A cancelled long press does not create a toolbar later");
            });
            add(prefix + "async-failure-keeps-selection", () -> {
                document.interactionMode(MarkdownView.InteractionMode.MOUSE);
                expectedAnchor = at("link"); expectedCaret = expectedAnchor + "link label".length();
                document.select(expectedAnchor, expectedCaret); expectedText = document.getSelectedText();
                beforeSource = document.getDisplayedMarkdown();
                final MarkdownParser.Backend previous = MarkdownParser.getDefaultBackend();
                MarkdownParser.setDefaultBackend(new MarkdownParser.Backend() {
                    @Override public List<MarkdownParser.Block> parse(String source) { throw new IllegalArgumentException("intentional selection QA parser failure"); }
                    @Override public List<MarkdownParser.Span> inline(String source) { return MarkdownParser.inlinePortable(source); }
                });
                try { document.setMarkdownAsync("intentional parse failure", task -> parseJobs.add(task)); }
                finally { MarkdownParser.setDefaultBackend(previous); }
            }, this::runParseJobs, () -> {
                check(document.getLastParseFailure() != null, "Asynchronous parse error is observable");
                check(beforeSource.equals(document.getDisplayedMarkdown()), "A failed replacement keeps the visible document");
                selection(expectedAnchor, expectedCaret, "A failed replacement preserves its current selection");
            });
            add(prefix + "async-success-resets-selection", () -> {
                document.setMarkdownAsync("# Replacement\n\nNew visible document 中文 " + EMOJI + ".\n", task -> parseJobs.add(task));
                check(expectedText.equals(document.getSelectedText()), "A queued parse keeps the old selection while loading");
            }, this::runParseJobs, () -> {
                check(document.getLastParseFailure() == null && !document.isLoading(), "Successful asynchronous replacement is applied by Stage.act");
                check(plain().contains("New visible document 中文 " + EMOJI), "Replacement projection matches the new displayed document");
                check(document.getSelectedText().isEmpty(), "Successful source replacement clears old selection");
                check(document.getSelectionAnchor() == 0 && document.getSelectionCaret() == 0, "Replacement resets both endpoints");
            });
            add(prefix + "selection-disabled", () -> {
                document.selectAll(); document.selectable(false);
            }, () -> drag(caret(0), caret(plain().length()), Input.Buttons.LEFT), () -> {
                check(!document.isSelectable() && document.getSelectedText().isEmpty(), "Disabling selection clears it and rejects pointer selection");
                check(stage.getRoot().findActor("markdown-selection-toolbar") == null, "Disabled selection leaves no toolbar");
            });
        }
        next();
    }

    private void base(boolean dark, String title) {
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null);
        if (document != null) { document.dispose(); document = null; }
        stage.clear(); outer = null; parseJobs.clear();
        ui.metrics().setFontScale(1); ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        UiLabel heading = new UiLabel(ui, title, width < 600 ? 15 : 22).medium().wrap(true);
        heading.setBounds(16, height - 86, width - 32, 62); stage.addActor(heading);
        UiLabel subtitle = new UiLabel(ui, width + " × " + height + " · actual GL / injected mouse + touch", 11).wrap(true);
        subtitle.setBounds(16, height - 120, width - 32, 32); stage.addActor(subtitle);
    }

    private void mount(String source, boolean nested) {
        document = new MarkdownView(ui, source).interactionMode(MarkdownView.InteractionMode.MOUSE);
        inner().setSmoothScrolling(false);
        if (!nested) {
            document.setBounds(16, 20, width - 32, height - 154); stage.addActor(document);
        } else {
            Table column = new Table();
            column.top().left();
            column.add(new Actor()).height(45).growX().row();
            column.add(document).growX().height(Math.max(220, height - 330)).row();
            column.add(new Actor()).height(720).growX().row();
            outer = new UiScrollPane(ui, column); outer.setScrollingDisabled(true, false); outer.setSmoothScrolling(false);
            outer.setBounds(16, 20, width - 32, height - 154); stage.addActor(outer);
            outer.validate(); outer.setScrollY(16); outer.updateVisualScroll();
        }
        document.validate();
    }

    private static String longSource() {
        StringBuilder source = new StringBuilder(TOUCH_SOURCE);
        for (int i = 1; i <= 180; i++) source.append("Paragraph ").append(i)
            .append(" · Selectable long-document text, **styled runs**, 中文 and ").append(EMOJI)
            .append(". Selection must scroll only its own viewport.\n\n");
        return source.toString();
    }

    private static String repeatedSource() {
        String paragraph = "Repeated **bold** 中文 " + EMOJI + " tail.\n\n";
        return paragraph + paragraph + paragraph;
    }

    private static String blockSelectionSource() {
        return "- First **item** 中文\n- Second item " + EMOJI + "\n\n"
            + "| A | B |\n| --- | --- |\n| Cell 中文 | Value " + EMOJI + " |\n\n"
            + "```text\n  code  中文\n\tend\n```\n";
    }

    /** Walk actual Unicode cluster boundaries rather than UTF-16 code units.
     * A caret at a soft-wrap edge may use either adjacent visual affinity, but
     * that exception must never hide a hit in the middle of an emoji cluster.
     */
    private void verifyCaretRoundTrips(int first, int last, int minimum) {
        String text = plain();
        int[] boundaries = UiTextBoundary.boundaries(text);
        int checked = 0, wrapAffinities = 0;
        for (int i = 0; i < boundaries.length; i++) {
            int offset = boundaries[i];
            if (offset < first || offset > last) continue;
            if (offset < text.length() && (text.charAt(offset) == '\n' || text.charAt(offset) == '\r' || text.charAt(offset) == '\t')) continue;
            Rectangle r = document.getTextCaretBounds(offset);
            float x = r.x + r.width * .5f, y = r.y + r.height * .5f;
            if (x < 1 || x > document.getWidth() - 1 || y < 1 || y > document.getHeight() - 1) continue;
            int actual = document.hitText(x, y);
            if (Arrays.binarySearch(boundaries, actual) < 0)
                throw new AssertionError("Caret hit splits a Unicode grapheme: offset=" + offset + ", hit=" + actual);
            if (actual != offset) {
                boolean adjacent = i > 0 && actual == boundaries[i - 1]
                    || i + 1 < boundaries.length && actual == boundaries[i + 1];
                boolean wrap = i > 0 && differentLine(r, document.getTextCaretBounds(boundaries[i - 1]))
                    || i + 1 < boundaries.length && differentLine(r, document.getTextCaretBounds(boundaries[i + 1]));
                if (!adjacent || !wrap) throw new AssertionError("Visible caret does not round-trip its global text offset: expected="
                    + offset + ", actual=" + actual + ", view=" + r);
                wrapAffinities++;
            }
            checked++;
        }
        check(checked >= minimum, "Visible styled/CJK/emoji caret boundaries round-trip without splitting graphemes: checked="
            + checked + ", adjacent soft-wrap affinities=" + wrapAffinities);
    }
    private static boolean differentLine(Rectangle a, Rectangle b) { return Math.abs(a.y - b.y) > Math.min(a.height, b.height) * .5f; }

    private String plain() { return document.getPlainText(); }
    private int at(String text) {
        int value = plain().indexOf(text);
        if (value < 0) throw new AssertionError("Fixture token absent from rendered text: " + text);
        return value;
    }
    private UiScrollPane inner() { return document.getScrollPane(); }
    private Rectangle handle(boolean start) { return document.getSelectionHandleBounds(start); }
    private Vector2 point(float x, float y) { return document.localToStageCoordinates(new Vector2(x, y)); }
    private Vector2 caret(int offset) {
        Rectangle r = document.getTextCaretBounds(offset);
        return point(r.x, r.y + r.height * .5f);
    }
    private Vector2 wordPoint(String word) {
        int start = at(word) + Math.min(2, word.length() - 1);
        Rectangle a = document.getTextCaretBounds(start), b = document.getTextCaretBounds(start + 1);
        return point(a.y == b.y ? (a.x + b.x) * .5f : a.x + 1, a.y + a.height * .5f);
    }
    private Vector2 center(Actor actor) { return actor.localToStageCoordinates(new Vector2(actor.getWidth() / 2, actor.getHeight() / 2)); }
    private Vector2 screen(Vector2 point) { return stage.stageToScreenCoordinates(new Vector2(point)); }
    private void down(Vector2 point, int pointer, int button) { Vector2 s = screen(point); stage.touchDown(Math.round(s.x), Math.round(s.y), pointer, button); }
    private void up(Vector2 point, int pointer, int button) { Vector2 s = screen(point); stage.touchUp(Math.round(s.x), Math.round(s.y), pointer, button); }
    private void tap(Vector2 point, int button) { down(point, 0, button); up(point, 0, button); }
    private void longPress(Vector2 point) { down(point, 0, Input.Buttons.LEFT); stage.act(.65f); up(point, 0, Input.Buttons.LEFT); }
    private void move(Vector2 from, Vector2 to, int pointer) {
        for (int i = 1; i <= 12; i++) {
            Vector2 s = screen(new Vector2(from).lerp(to, i / 12f));
            stage.touchDragged(Math.round(s.x), Math.round(s.y), pointer);
        }
    }
    private void drag(Vector2 from, Vector2 to, int button) { down(from, 0, button); move(from, to, 0); up(to, 0, button); }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    private void commandKey(int key, boolean shift) { modifiers(true, shift, () -> key(key)); }
    private void modifiers(final boolean command, final boolean shift, Runnable action) {
        final Input previous = Gdx.input;
        Gdx.input = (Input)Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class}, (proxy, method, args) -> {
            if ("isKeyPressed".equals(method.getName())) {
                int code = (Integer)args[0];
                if (code == Input.Keys.CONTROL_LEFT || code == Input.Keys.CONTROL_RIGHT
                    || code == Input.Keys.SYM) return command;
                if (code == Input.Keys.SHIFT_LEFT || code == Input.Keys.SHIFT_RIGHT) return shift;
            }
            try { return method.invoke(previous, args); }
            catch (InvocationTargetException error) { throw error.getCause(); }
        });
        try { action.run(); } finally { Gdx.input = previous; }
    }
    private void runParseJobs() {
        List<Runnable> pending = new ArrayList<Runnable>(parseJobs); parseJobs.clear();
        check(!pending.isEmpty(), "Deferred parse is actually queued");
        for (Runnable task : pending) task.run();
    }
    private void selection(int start, int end, String message) {
        check(document.getSelectionStart() == Math.min(start, end) && document.getSelectionEnd() == Math.max(start, end)
            && plain().substring(Math.min(start, end), Math.max(start, end)).equals(document.getSelectedText()),
            message + " [expected=" + start + ".." + end + ", actual=" + document.getSelectionAnchor() + ".." + document.getSelectionCaret() + "]");
    }
    private void near(float a, float b, String message) { check(Math.abs(a - b) < .75f, message + " [" + a + " / " + b + "]"); }
    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');
    }
    private void add(String name, Runnable setup, Runnable action, Runnable verify) { steps.add(new Step(name, setup, action, verify)); }
    private void next() {
        frames = phase = 0;
        try { steps.get(index).setup.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
    }
    @Override public void render() {
        if (finished) return;
        try {
            super.render(); frames++;
            boolean glyphsReady = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
            boolean parserReady = phase == 0 || document == null || !document.isLoading();
            if (frames < 16 || (!glyphsReady || !parserReady) && frames < 900) return;
            check(glyphsReady, "Glyph and page-upload queues settle before input / capture");
            if (phase == 0) {
                steps.get(index).action.run(); phase = 1; frames = 0; return;
            }
            check(parserReady, "Source-update queue settles before verification");
            steps.get(index).verify.run();
            // Geometry assertions may end an in-progress drag: render the verified final state.
            super.render(); capture(steps.get(index).name + ".png"); writeReports();
            if (++index < steps.size()) next();
            else {
                finished = true;
                System.out.println("MARKDOWN_SELECTION_QA_OK captures=" + steps.size() + " size=" + width + "x" + height);
                Gdx.app.exit();
            }
        } catch (RuntimeException | AssertionError error) { fail(error); }
    }
    private void capture(String name) {
        FileHandle image = new FileHandle(output).child(name); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try { PixmapIO.writePNG(image, pixels, -1, true); } finally { pixels.dispose(); }
        manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t')
            .append(Gdx.graphics.getBackBufferHeight()).append('\n');
        System.out.println("MARKDOWN_SELECTION_CAPTURE " + name);
    }
    private void writeReports() {
        FileHandle directory = new FileHandle(output); directory.mkdirs();
        directory.child("selection-report.txt").writeString(report.toString(), false, "UTF-8");
        directory.child("capture-manifest.tsv").writeString(manifest.toString(), false, "UTF-8");
    }
    private void fail(Throwable error) {
        finished = true;
        report.append("FAIL ").append(steps.get(index).name).append(": ").append(error).append('\n');
        try { capture(steps.get(index).name + "-FAILED.png"); } catch (Throwable captureError) { report.append("Capture failed: ").append(captureError).append('\n'); }
        writeReports();
        throw new IllegalStateException("Markdown selection QA failed at " + steps.get(index).name, error);
    }
    @Override public void dispose() {
        if (document != null) { document.dispose(); document = null; }
        super.dispose();
    }
}
