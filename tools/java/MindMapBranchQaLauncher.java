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
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.UiMindMap;
import com.lzt841.gdxui.widget.UiLabel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Real Stage events and GL captures for mind-map structural editing. */
public final class MindMapBranchQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Shot> shots = new ArrayList<Shot>();
    private final List<String> failures = new ArrayList<String>();
    private final Map<String, Long> canvasHashes = new HashMap<String, Long>();
    private final StringBuilder report = new StringBuilder();
    private UiMindMap map;
    private UiLabel phase;
    private Vector2 pointerEnd;
    private Array<UiMindMap.BranchMove> lastMoves;
    private int index, frames, settledFrames, changes, commits, assertions;
    private boolean policyAllowed;
    private float originalAX, originalAY, pinchedZoom;

    private static final class Shot {
        final String name, title;
        final Runnable setup, verify;
        Shot(String name, String title, Runnable setup, Runnable verify) {
            this.name = name; this.title = title; this.setup = setup; this.verify = verify;
        }
    }

    private MindMapBranchQaLauncher(int width, int height, String output) {
        this.width = width; this.height = height; this.output = output;
    }

    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI mind-map branch interaction QA");
        config.setWindowedMode(width, height); config.setDecorated(false);
        config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(60);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new MindMapBranchQaLauncher(width, height, args[2]), config);
    }

    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true);
        ui.fonts().maxGlyphsPerUpdate = 256;
        ui.setLocale(phone() ? "zh-CN" : "en");
        // Request through normal incremental APIs; captures wait for the queue,
        // rather than substituting a pre-generated set of fixture characters.
        ui.fonts().advance("中文 想法 规划 设计 交付 安全 🧭", 12);
        ui.fonts().mediumAdvance("中文 路线 主题 分支 移动", 12);
        for (final boolean dark : new boolean[] {false, true}) {
            final String prefix = dark ? "dark/" : "light/";
            add(prefix + "01-initial", "Branch editor / 分支编辑", () -> {
                fixture(dark, primaryLayout());
                caption("Drag a branch into the middle or onto an insertion edge.");
            }, () -> { checkModel(); checkNodesFit(); checkNoOverlap(); });

            add(prefix + "02-child-preview", "Adopt branch · live preview", () -> {
                beginDrag("a", childPoint(node("b")));
                caption("Preview only: no persistent mutation or callback until release.");
            }, () -> {
                checkPreview("b", UiMindMap.DropPosition.CHILD, true);
                check("root".equals(node("a").parent.id), "Preview preserves the current parent");
                check(changes == 0 && commits == 0, "Preview emits no persistence notifications");
                checkNodesFit(); checkPreviewFits();
            });

            add(prefix + "03-child-committed", "Branch adopted · one undo step", () -> {
                up(0, pointerEnd); map.fitToContent();
                caption("The complete subtree now belongs to Delivery / 交付.");
            }, () -> {
                check("b".equals(node("a").parent.id), "Release reparents the branch");
                check("a".equals(node("leaf").parent.id), "The descendant remains attached");
                check(map.getDropPreview() == null, "Release clears the transient target");
                check(changes == 1 && commits == 1, "Drag and reparent commit once");
                checkLastMove("a", "root", "b", 0, 0);
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "04-child-undo", "Undo · parent and positions restored", () -> {
                modifiedKey(Input.Keys.Z, false, true, false); map.fitToContent();
                caption("Ctrl/Cmd+Z restores the original parent and full subtree geometry.");
            }, () -> {
                check("root".equals(node("a").parent.id), "Undo restores the original parent");
                near(node("a").x, originalAX, .001f, "Undo restores original branch x");
                near(node("a").y, originalAY, .001f, "Undo restores original branch y");
                check(changes == 2 && commits == 1, "Undo notifies the model without replaying commit callbacks");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "05-child-redo", "Redo · branch structure restored", () -> {
                modifiedKey(Input.Keys.Z, false, true, true); map.fitToContent();
                caption("Ctrl/Cmd+Shift+Z restores the committed parent and ordering.");
            }, () -> {
                check("b".equals(node("a").parent.id), "Redo restores the committed parent");
                check(changes == 3 && commits == 1, "Redo uses the history notification path");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "06-sibling-preview", "Reorder siblings · insertion preview", () -> {
                fixture(dark, primaryLayout()); beginDrag("a", afterPoint(node("b")));
                caption("The insertion line identifies the exact sibling order before release.");
            }, () -> {
                checkPreview("b", UiMindMap.DropPosition.AFTER, true);
                check(map.getDropPreview().parent == node("root"), "Sibling target keeps the shared parent");
                check(map.getDropPreview().index == 1, "Preview exposes the final insertion index");
                checkNodesFit(); checkPreviewFits();
            });

            add(prefix + "07-sibling-committed", "Siblings reordered", () -> {
                up(0, pointerEnd); map.fitToContent();
                caption("One pointer gesture reorders the selected subtree as an atomic edit.");
            }, () -> {
                checkIds(node("root").getChildren(), "b", "a");
                checkLastMove("a", "root", "root", 0, 1);
                check(changes == 1 && commits == 1, "Sibling reorder commits exactly once");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "08-root-command-menu", "Root conversion · pointer menu", () -> {
                fixture(dark, primaryLayout()); openNodeMenu("a");
                caption(phone() ? "A real touch long-press opens the command menu." : "A real right-click opens the command menu.");
            }, () -> {
                check(ui.overlays().contextMenuCount() == 1, "Pointer input opens one command menu");
                Actor menu = stage.getRoot().findActor("gdxui-context-menu");
                check(menu != null && menu.getX() >= 7 && menu.getY() >= 7
                    && menu.getRight() <= stage.getWidth() - 7 && menu.getTop() <= stage.getHeight() - 7,
                    "The complete command surface fits the stage");
            });

            add(prefix + "09-root-converted", "Detached root · subtree preserved", () -> {
                invokeMenuCommand(ui.tr("graph.makeRoot")); map.fitToContent();
                caption("The menu command detaches a root without discarding its children.");
            }, () -> {
                check(ui.overlays().contextMenuCount() == 0, "Root command closes the menu");
                checkIds(map.getRoots(), "root", "a");
                checkIds(node("root").getChildren(), "b");
                check("a".equals(node("leaf").parent.id), "Root conversion preserves descendants");
                checkLastMove("a", "root", null, 0, 1);
                check(changes == 1 && commits == 1, "Root conversion is one committed structural edit");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "10-keyboard-indent", "Keyboard · Alt+Right indents", () -> {
                fixture(dark, primaryLayout()); map.selectNode(node("b"));
                modifiedKey(Input.Keys.RIGHT, true, false, false); map.fitToContent();
                caption("Alt+Right adopts the selection under its preceding sibling.");
            }, () -> {
                check("a".equals(node("b").parent.id), "Alt+Right indents beneath the previous sibling");
                checkIds(node("a").getChildren(), "leaf", "b");
                check(changes == 1 && commits == 1, "Keyboard indentation commits once");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "11-keyboard-promote", "Keyboard · Alt+Left promotes", () -> {
                modifiedKey(Input.Keys.LEFT, true, false, false); map.fitToContent();
                caption("Alt+Left moves the selection immediately after its old parent.");
            }, () -> {
                checkIds(node("root").getChildren(), "a", "b");
                check("root".equals(node("b").parent.id), "Alt+Left restores the outer parent");
                check(changes == 2 && commits == 2, "Promotion is a separate committed edit");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "12-keyboard-order", "Keyboard · Alt+Up / Down reorder", () -> {
                fixture(dark, primaryLayout()); map.selectNode(node("a"));
                modifiedKey(Input.Keys.DOWN, true, false, false);
                checkIds(node("root").getChildren(), "b", "a");
                modifiedKey(Input.Keys.UP, true, false, false); map.fitToContent();
                caption("Alt+Down then Alt+Up exercises both sibling-order commands.");
            }, () -> {
                checkIds(node("root").getChildren(), "a", "b");
                check(changes == 2 && commits == 2, "Both ordering commands reach the model");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "13-policy-rejected-preview", "Policy veto · explicit target feedback", () -> {
                fixture(dark, primaryLayout());
                map.branchMovePolicy((editor, branch, parent, at) -> parent == null || !"b".equals(parent.id));
                beginDrag("a", childPoint(node("b")));
                caption("A custom application policy marks Delivery as a rejected target.");
            }, () -> {
                checkPreview("b", UiMindMap.DropPosition.CHILD, false);
                check(changes == 0 && commits == 0, "A rejected preview cannot persist an edit");
                checkNodesFit(); checkPreviewFits();
            });

            add(prefix + "14-policy-rejected-release", "Rejected drop · positions rolled back", () -> {
                up(0, pointerEnd); map.fitToContent();
                caption("Release rolls back the complete tentative drag and leaves history untouched.");
            }, () -> {
                check("root".equals(node("a").parent.id), "Rejected release preserves parentage");
                near(node("a").x, originalAX, .001f, "Rejected release rolls back x");
                near(node("a").y, originalAY, .001f, "Rejected release rolls back y");
                check(map.getDropPreview() == null && changes == 0 && commits == 0,
                    "Rejected release clears feedback without creating notifications");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "15-policy-recheck-preview", "Policy recheck · accepted preview", () -> {
                fixture(dark, primaryLayout()); policyAllowed = true;
                map.branchMovePolicy((editor, branch, parent, at) -> policyAllowed);
                beginDrag("a", childPoint(node("b")));
                caption("The current policy permits this preview, but commit will check again.");
            }, () -> { checkPreview("b", UiMindMap.DropPosition.CHILD, true); checkPreviewFits(); });

            add(prefix + "16-policy-recheck-release", "Policy changed · stale preview rejected", () -> {
                policyAllowed = false; up(0, pointerEnd); map.fitToContent();
                caption("Changing the policy before release safely invalidates the earlier preview.");
            }, () -> {
                check("root".equals(node("a").parent.id), "Release re-evaluates the policy");
                near(node("a").x, originalAX, .001f, "Stale preview cannot retain tentative positions");
                check(changes == 0 && commits == 0, "Invalidated preview never commits");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "17-cycle-rejected", "Tree invariants · cycles rejected", () -> {
                fixture(dark, primaryLayout()); map.selectNode(node("root"));
                check(!map.canReparent(node("root"), node("leaf"), 0), "A descendant cannot become an ancestor");
                check(!map.reparent(node("root"), node("leaf"), 0), "Cycle mutation is rejected");
                check(!map.reparent(node("a"), node("a"), 0), "Self-parenting is rejected");
                check(!map.moveBranch(node("a"), node("leaf"), UiMindMap.DropPosition.BEFORE),
                    "A sibling insertion cannot hide a cycle inside the moving branch");
                caption("Self-parenting and descendant cycles are rejected atomically.");
            }, () -> {
                checkModel(); check(changes == 0 && commits == 0, "Invalid structural commands do not persist");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "18-pinch-cancelled", "Second touch · cancel edit and pinch", () -> {
                fixture(dark, primaryLayout()); beginDrag("a", childPoint(node("b")));
                check(map.getDropPreview() != null, "There is a real pending drag before pinch takeover");
                float before = map.getZoom();
                Vector2 second = map.localToStageCoordinates(new Vector2(map.getWidth() * .22f, map.getHeight() * .64f));
                down(1, second);
                check(map.getDropPreview() == null, "Second touch cancels the branch drop proposal");
                Vector2 moved = new Vector2(second.x - 22, second.y + 18);
                move(1, moved); pinchedZoom = map.getZoom();
                check(Math.abs(pinchedZoom - before) > .001f, "Second pointer takes over the actual canvas pinch transform");
                up(1, moved); up(0, pointerEnd); map.fitToContent();
                caption("The second touch cancels structural editing before the pinch changes zoom.");
            }, () -> {
                check("root".equals(node("a").parent.id), "Pinch takeover preserves the original parent");
                near(node("a").x, originalAX, .001f, "Pinch takeover restores branch x");
                near(node("a").y, originalAY, .001f, "Pinch takeover restores branch y");
                check(changes == 0 && commits == 0, "Viewport navigation cannot commit a branch mutation");
                check(map.getDropPreview() == null, "No abandoned drop target remains after both touches release");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "19-alternate-axis-preview", "Alternate axis · insertion preview", () -> {
                fixture(dark, primaryLayout() == UiMindMap.Layout.LEFT_TO_RIGHT
                    ? UiMindMap.Layout.TOP_TO_BOTTOM : UiMindMap.Layout.LEFT_TO_RIGHT);
                beginDrag("a", afterPoint(node("b")));
                caption("Insertion strips follow the selected horizontal or vertical layout axis.");
            }, () -> {
                checkPreview("b", UiMindMap.DropPosition.AFTER, true);
                checkNodesFit(); checkPreviewFits();
            });

            add(prefix + "20-alternate-axis-committed", "Alternate axis · committed layout", () -> {
                up(0, pointerEnd); map.fitToContent();
                caption("The alternate layout preserves sibling order, selection and descendants.");
            }, () -> {
                checkIds(node("root").getChildren(), "b", "a");
                check("a".equals(node("leaf").parent.id), "Alternate-axis reorder preserves the subtree");
                check(commits == 1 && changes == 1, "Alternate-axis drag is atomic");
                checkNodesFit(); checkNoOverlap();
            });

            add(prefix + "21-before-edge-preview", "Leading edge · insert before", () -> {
                fixture(dark, primaryLayout()); beginDrag("b", beforePoint(node("a")));
                caption("The leading strip inserts before the target in the current layout axis.");
            }, () -> {
                checkPreview("a", UiMindMap.DropPosition.BEFORE, true);
                check(map.getDropPreview().index == 0, "Leading-edge preview identifies the first sibling slot");
                checkNodesFit(); checkPreviewFits();
            });

            add(prefix + "22-before-edge-committed", "Leading-edge move committed", () -> {
                up(0, pointerEnd); map.fitToContent();
                caption("The leading-edge move preserves the target's own child branch.");
            }, () -> {
                checkIds(node("root").getChildren(), "b", "a");
                check("a".equals(node("leaf").parent.id), "Reordering before a branch preserves its child");
                checkLastMove("b", "root", "root", 1, 0);
                check(commits == 1 && changes == 1, "Leading-edge move commits once");
                checkNodesFit(); checkNoOverlap();
            });
        }
        next();
    }

    private boolean phone() { return width < 600; }
    private UiMindMap.Layout primaryLayout() {
        return phone() ? UiMindMap.Layout.TOP_TO_BOTTOM : UiMindMap.Layout.LEFT_TO_RIGHT;
    }

    private void fixture(boolean dark, UiMindMap.Layout layout) {
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.clear();
        ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        float margin = phone() ? 12 : 20;
        UiLabel heading = new UiLabel(ui, phone() ? "思维导图 · 分支交互" : "Mind map · structural editing", phone() ? 17 : 22).medium();
        heading.setBounds(margin, height - 50, width - margin * 2, 32); stage.addActor(heading);
        phase = new UiLabel(ui, "", 11).wrap(true);
        phase.setBounds(margin, height - 122, width - margin * 2, 64); stage.addActor(phase);
        UiLabel footer = new UiLabel(ui, phone() ? "触摸拖动 · 长按菜单 · 双指缩放\n真实 GL 截图 · 中文 / 彩色表情 🧭"
            : "Mouse drag · context menu · Alt+arrows · Ctrl+Z / Ctrl+Shift+Z\nActual GL framebuffer · incremental CJK and color emoji 🧭", 11).wrap(true);
        footer.setBounds(margin, 12, width - margin * 2, 48); stage.addActor(footer);
        map = new UiMindMap(ui) { @Override protected boolean isTouchInput() { return phone(); } };
        map.snap(false).layoutSpacing(56, 28, 60).nodeSize(190, 170, 64);
        UiMindMap.MindNode root = map.addRoot("root", "Plan / 规划 🧭");
        UiMindMap.MindNode a = map.addChild(root, "a", "Ideas / 想法");
        UiMindMap.MindNode leaf = map.addChild(a, "leaf", "Design / 设计");
        UiMindMap.MindNode b = map.addChild(root, "b", "Delivery / 交付");
        root.note = "Product roadmap"; a.note = "Move this subtree"; leaf.note = "Child stays attached"; b.note = "Drop target";
        map.arrange(layout);
        if (layout == UiMindMap.Layout.TOP_TO_BOTTOM) {
            root.x = 105; root.y = 355; a.x = 15; a.y = 190; leaf.x = 15; leaf.y = 70; b.x = 215; b.y = 190;
        } else {
            root.x = 20; root.y = 270; a.x = 260; a.y = 70; leaf.x = 500; leaf.y = 70; b.x = 260; b.y = 250;
        }
        map.setBounds(margin, 72, width - margin * 2, height - 208); stage.addActor(map); map.validate();
        if (layout == UiMindMap.Layout.TOP_TO_BOTTOM) map.frame(-20, 30, 450, 430, 28);
        else map.frame(-20, 20, 750, 390, 28);
        map.selectNode(a); stage.setKeyboardFocus(map);
        changes = commits = 0; lastMoves = null;
        originalAX = a.x; originalAY = a.y;
        map.onMapChanged(editor -> changes++).onBranchMoved((editor, moves) -> {
            commits++; lastMoves = new Array<UiMindMap.BranchMove>(moves);
        });
    }

    private void caption(String text) {
        phase.setText(shots.get(index).title + "\n" + text);
    }

    private UiMindMap.MindNode node(String id) {
        UiMindMap.MindNode value = map.find(id);
        if (value == null) throw new AssertionError("Missing fixture node " + id);
        return value;
    }

    private Vector2 childPoint(UiMindMap.MindNode target) {
        return point(target.x + target.width * .5f, target.y + target.height * .5f);
    }

    private Vector2 afterPoint(UiMindMap.MindNode target) {
        return map.getLayout() == UiMindMap.Layout.LEFT_TO_RIGHT
            ? point(target.x + target.width * .5f, target.y + 3)
            : point(target.x + target.width - 3, target.y + target.height * .5f);
    }

    private Vector2 beforePoint(UiMindMap.MindNode target) {
        return map.getLayout() == UiMindMap.Layout.LEFT_TO_RIGHT
            ? point(target.x + target.width * .5f, target.y + target.height - 12)
            : point(target.x + 12, target.y + target.height * .5f);
    }

    private void beginDrag(String id, Vector2 end) {
        UiMindMap.MindNode source = node(id);
        Vector2 start = childPoint(source); pointerEnd = new Vector2(end);
        down(0, start);
        for (int step = 1; step <= 10; step++) move(0, new Vector2(start).lerp(end, step / 10f));
    }

    private void openNodeMenu(String id) {
        Vector2 p = childPoint(node(id));
        if (phone()) { down(0, p); stage.act(.65f); up(0, p); }
        else {
            Vector2 s = screen(p);
            check(stage.touchDown(Math.round(s.x), Math.round(s.y), 0, Input.Buttons.RIGHT), "Right-click reaches the map");
            stage.touchUp(Math.round(s.x), Math.round(s.y), 0, Input.Buttons.RIGHT);
        }
    }

    private void invokeMenuCommand(String label) {
        check(ui.overlays().contextMenuCount() == 1, "Command navigation starts in a real menu");
        for (int step = 0; step < 30; step++) {
            key(Input.Keys.DOWN);
            Actor focus = stage.getKeyboardFocus();
            if (focus instanceof UiControl && label.equals(((UiControl) focus).getAccessibleName())) {
                key(Input.Keys.ENTER); return;
            }
        }
        throw new AssertionError("Menu command is missing or unreachable: " + label);
    }

    private void checkModel() {
        check(map.getNodes().size == 4, "All four model nodes remain present");
        checkIds(map.getRoots(), "root"); checkIds(node("root").getChildren(), "a", "b");
        check("a".equals(node("leaf").parent.id), "The original descendant is retained");
    }

    private void checkPreview(String target, UiMindMap.DropPosition position, boolean allowed) {
        UiMindMap.DropPreview preview = map.getDropPreview();
        check(preview != null, "A structural drop preview is rendered during the held gesture");
        check(preview.target == node(target), "The target excludes the dragged branch itself");
        check(preview.position == position, "The pointer selects the intended insertion zone");
        check(preview.allowed == allowed, "Drop feedback reflects current policy eligibility");
    }

    private void checkLastMove(String id, String oldParent, String newParent, int oldIndex, int newIndex) {
        check(lastMoves != null && lastMoves.size == 1, "The move callback contains one topmost branch");
        UiMindMap.BranchMove move = lastMoves.first();
        check(id.equals(move.nodeId) && equal(oldParent, move.previousParentId) && equal(newParent, move.parentId)
            && oldIndex == move.previousIndex && newIndex == move.index, "Move callback carries original and final parent/index values");
    }

    private static boolean equal(Object a, Object b) { return a == null ? b == null : a.equals(b); }

    private void checkIds(Array<UiMindMap.MindNode> values, String... expected) {
        boolean same = values.size == expected.length;
        for (int i = 0; same && i < expected.length; i++) same = expected[i].equals(values.get(i).id);
        check(same, "Tree order is " + java.util.Arrays.toString(expected));
    }

    private void checkViewport() {
        check(map.getX() >= 0 && map.getY() >= 0 && map.getRight() <= stage.getWidth() && map.getTop() <= stage.getHeight(),
            "Canvas frame fits the stage");
        for (Actor actor : stage.getRoot().getChildren()) {
            if (!actor.isVisible()) continue;
            check(actor.getX() >= -1 && actor.getY() >= -1 && actor.getRight() <= stage.getWidth() + 1
                && actor.getTop() <= stage.getHeight() + 1, "Top-level UI fits stage: " + actor.getClass().getSimpleName());
            if (actor instanceof UiLabel) check(((UiLabel) actor).getPrefHeight() <= actor.getHeight() + .5f,
                "Wrapped UI text fits its allocated line box");
        }
    }

    private void checkNodesFit() {
        for (UiMindMap.MindNode value : map.getVisibleNodes())
            checkWorldBox(value.x, value.y, value.width, value.height, "Visible node fits the canvas: " + value.id);
    }

    private void checkPreviewFits() {
        UiMindMap.DropPreview preview = map.getDropPreview();
        if (preview == null) return;
        String key = !preview.allowed ? "graph.dropRejected" : preview.position == UiMindMap.DropPosition.CHILD
            ? "graph.dropAsChild" : preview.position == UiMindMap.DropPosition.BEFORE ? "graph.dropBefore" : "graph.dropAfter";
        float zoom = map.getZoom(), unit = 1 / zoom, size = Math.max(7, 10 * zoom);
        float w = ui.fonts().width(ui.tr(key), size) / zoom + 16 * unit;
        float h = size / zoom * ui.fonts().getScaleMultiplier() * 1.4f + 8 * unit;
        checkWorldBox(preview.target.x + (preview.target.width - w) * .5f,
            preview.target.y + preview.target.height + 14 * unit, w, h, "Localized drop hint fits the canvas");
    }

    private void checkWorldBox(float x, float y, float w, float h, String description) {
        Vector2 low = map.worldToLocal(x, y, new Vector2()), high = map.worldToLocal(x + w, y + h, new Vector2());
        check(low.x >= -1 && low.y >= -1 && high.x <= map.getWidth() + 1 && high.y <= map.getHeight() + 1, description);
    }

    private void checkNoOverlap() {
        Array<UiMindMap.MindNode> values = map.getVisibleNodes();
        for (int a = 0; a < values.size; a++) for (int b = a + 1; b < values.size; b++) {
            Rectangle first = values.get(a).bounds(), second = values.get(b).bounds();
            check(!first.overlaps(second), "Laid-out node bodies do not overlap: " + values.get(a).id + "/" + values.get(b).id);
        }
    }

    private Vector2 point(float x, float y) { return map.localToStageCoordinates(map.worldToLocal(x, y, new Vector2())); }
    private Vector2 screen(Vector2 p) { return stage.stageToScreenCoordinates(new Vector2(p)); }
    private void down(int pointer, Vector2 p) {
        Vector2 s = screen(p);
        check(stage.touchDown(Math.round(s.x), Math.round(s.y), pointer, Input.Buttons.LEFT), "Pointer " + pointer + " reaches the map");
    }
    private void move(int pointer, Vector2 p) {
        Vector2 s = screen(p); stage.touchDragged(Math.round(s.x), Math.round(s.y), pointer);
    }
    private void up(int pointer, Vector2 p) {
        Vector2 s = screen(p); stage.touchUp(Math.round(s.x), Math.round(s.y), pointer, Input.Buttons.LEFT);
    }
    private void key(int code) { stage.keyDown(code); stage.keyUp(code); }

    /** Keep native Stage delivery while exposing synthetic modifier state to bindings. */
    private void modifiedKey(int key, final boolean alt, final boolean command, final boolean shift) {
        final Input previous = Gdx.input;
        Gdx.input = (Input) java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> {
                if ("isKeyPressed".equals(method.getName())) {
                    int code = (Integer) args[0];
                    if (code == Input.Keys.ALT_LEFT || code == Input.Keys.ALT_RIGHT) return alt;
                    if (code == Input.Keys.CONTROL_LEFT || code == Input.Keys.CONTROL_RIGHT || code == Input.Keys.SYM) return command;
                    if (code == Input.Keys.SHIFT_LEFT || code == Input.Keys.SHIFT_RIGHT) return shift;
                }
                return method.invoke(previous, args);
            });
        try { stage.setKeyboardFocus(map); key(key); } finally { Gdx.input = previous; }
    }

    private void add(String name, String title, Runnable setup, Runnable verify) { shots.add(new Shot(name, title, setup, verify)); }
    private void next() {
        frames = settledFrames = 0;
        System.out.println("MINDMAP_BRANCH_QA_START: " + shots.get(index).name);
        try { shots.get(index).setup.run(); } catch (RuntimeException | AssertionError error) { fail(error); }
    }

    @Override public void render() {
        super.render(); frames++;
        boolean ready = ui.fonts().pendingGlyphCount() == 0 && ui.fonts().pendingPageCount() == 0;
        settledFrames = ready ? settledFrames + 1 : 0;
        if ((frames < 22 || settledFrames < 3) && frames < 600) return;
        Shot shot = shots.get(index);
        try {
            check(ready, "Incremental glyph and page queues settle before capture");
            check(ui.fonts().hasGlyph('中'), "The requested CJK glyph was actually loaded");
            shot.verify.run(); checkViewport();
        } catch (RuntimeException | AssertionError error) { fail(error); }
        // Draw the exact verified state after any metric queries, then save the
        // framebuffer rather than a mockup or reimplementation of the scene.
        super.render(); capture(shot);
        if (++index < shots.size()) { next(); return; }
        finish();
    }

    private void capture(Shot shot) {
        FileHandle image = Gdx.files.absolute(output).child(shot.name + ".png"); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        try {
            PixmapIO.writePNG(image, pixels, -1, true);
            long hash = 0xcbf29ce484222325L;
            float sx = Gdx.graphics.getBackBufferWidth() / stage.getWidth();
            float sy = Gdx.graphics.getBackBufferHeight() / stage.getHeight();
            int left = Math.max(0, Math.round(map.getX() * sx)), bottom = Math.max(0, Math.round(map.getY() * sy));
            int right = Math.min(pixels.getWidth(), Math.round(map.getRight() * sx));
            int top = Math.min(pixels.getHeight(), Math.round(map.getTop() * sy));
            for (int y = bottom; y < top; y += 2) for (int x = left; x < right; x += 2)
                hash = (hash ^ pixels.getPixel(x, y)) * 0x100000001b3L;
            canvasHashes.put(shot.name, hash);
            report.append("CAPTURE ").append(shot.name).append(" canvasHash=").append(Long.toHexString(hash))
                .append(" backbuffer=").append(pixels.getWidth()).append('x').append(pixels.getHeight())
                .append(" zoom=").append(map.getZoom()).append('\n');
            String prefix = shot.name.substring(0, shot.name.indexOf('/') + 1);
            if (shot.name.endsWith("02-child-preview")) different(prefix + "01-initial", hash, "Live preview changes actual canvas pixels");
            if (shot.name.endsWith("03-child-committed")) different(prefix + "02-child-preview", hash, "Commit changes actual canvas pixels");
        } catch (RuntimeException | AssertionError error) { fail(error); }
        finally { pixels.dispose(); }
        System.out.println("MINDMAP_BRANCH_CAPTURE: " + shot.name);
    }

    private void different(String previous, long current, String message) {
        Long prior = canvasHashes.get(previous);
        check(prior != null && prior.longValue() != current, message);
    }

    private void finish() {
        report.append("\nCaptures: ").append(shots.size()).append("\nAssertions: ").append(assertions)
            .append("\nFailures: ").append(failures.size()).append('\n');
        FileHandle directory = Gdx.files.absolute(output);
        directory.child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        StringBuilder html = new StringBuilder("<!doctype html><html lang='en'><meta charset='utf-8'><title>Mind-map branch GL QA</title><style>body{font:14px system-ui,sans-serif;background:#f4f5f8;color:#252939;margin:24px}h1{font-size:25px}.shots{display:grid;grid-template-columns:repeat(auto-fit,minmax(280px,1fr));gap:16px}figure{margin:0;padding:10px;background:white;border-radius:10px}img{display:block;width:100%;height:auto}figcaption{padding:8px 0 2px}a{color:#6551d4}</style><h1>Mind-map branch editing · actual GL</h1><p>");
        html.append(width).append('×').append(height).append(" · ").append(shots.size()).append(" framebuffer captures · ")
            .append(assertions).append(" assertions · ").append(failures.size()).append(" failures</p>")
            .append("<p>Mouse or touch Stage input, live drop targets, committed layout, history, keyboard alternatives, policy checks and pinch cancellation. Fonts settle before every image. The phone fixture uses a touch input branch on the desktop backend.</p><p><a href='interaction-report.txt'>Assertion report</a></p><div class='shots'>");
        for (Shot shot : shots) html.append("<figure><a href='").append(shot.name).append(".png'><img loading='lazy' src='")
            .append(shot.name).append(".png'></a><figcaption>").append(shot.name).append(" · ").append(shot.title).append("</figcaption></figure>");
        html.append("</div></html>"); directory.child("index.html").writeString(html.toString(), false, "UTF-8");
        System.out.println("MINDMAP_BRANCH_QA_FINISHED: " + width + "x" + height + " captures=" + shots.size()
            + " assertions=" + assertions + " failures=" + failures.size());
        if (!failures.isEmpty()) throw new IllegalStateException("Mind-map branch QA failed: " + failures);
        System.out.println("MINDMAP_BRANCH_QA_OK"); Gdx.app.exit();
    }

    private void near(float actual, float expected, float tolerance, String message) { check(Math.abs(actual - expected) <= tolerance, message); }
    private void check(boolean value, String message) {
        assertions++;
        if (!value) throw new AssertionError(message);
        report.append("PASS ").append(shots.get(index).name).append(": ").append(message).append('\n');
    }
    private void fail(Throwable error) {
        String message = shots.get(index).name + ": " + error; failures.add(message);
        report.append("FAIL ").append(message).append('\n'); System.err.println("MINDMAP_BRANCH_QA_FAIL: " + message);
    }
}
