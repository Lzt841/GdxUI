import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.*;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextField;
import java.util.ArrayList;
import java.util.List;

/** Real Scene2D input, assertions, and framebuffer captures for editing rather than static diagrams. */
public final class GraphEditingQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Shot> shots = new ArrayList<Shot>();
    private final List<String> failures = new ArrayList<String>();
    private final StringBuilder report = new StringBuilder();
    private int index, frames;
    private UiNodeGraph graph;
    private UiWorkflow workflow;
    private UiMindMap mindMap;
    private UiGraphEditor routeEditor;
    private float[] routeOriginal, routeSource, routeTarget, routeAdjusted;
    private Vector2 routePointerEnd;
    private float routeMidpointX, routeMidpointY;
    private int routeChanges;
    private static final class Shot {
        final String name; final Runnable setup, verify;
        Shot(String name, Runnable setup, Runnable verify) { this.name = name; this.setup = setup; this.verify = verify; }
    }
    private GraphEditingQaLauncher(int width, int height, String output) { this.width = width; this.height = height; this.output = output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int width = Integer.parseInt(args[0]), height = Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI editing interaction QA"); config.setWindowedMode(width, height);
        config.setDecorated(false); config.setInitialVisible(false); config.useVsync(false); config.setForegroundFPS(60);
        config.setBackBufferConfig(8, 8, 8, 8, 24, 8, 4);
        new Lwjgl3Application(new GraphEditingQaLauncher(width, height, args[2]), config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate = 256;
        for (final boolean dark : new boolean[] {false, true}) {
            final String prefix = dark ? "dark/" : "light/";
            add(prefix + "node-properties", () -> {
                nodes(dark, "Node properties · double-click / F2 / touch menu");
                tapNode(graph.getNodes().first()); tapNode(graph.getNodes().first());
                check(stage.getKeyboardFocus() instanceof UiTextField, "Node editor exposes an editable title field");
                ((UiTextField) stage.getKeyboardFocus()).setText("Edited 中文 🧭");
            }, () -> {
                check(ui.overlays().dialogCount() == 1, "Double-click opens real node editor");
                check(stage.getKeyboardFocus() instanceof UiTextField, "Node title is focused for immediate typing / IME");
            });
            add(prefix + "node-edit-committed", () -> {
                key(Input.Keys.ENTER);
                check(ui.overlays().dialogCount() == 0, "Enter commits and closes node editor");
                check("Edited 中文 🧭".equals(graph.find("a").title), "Node title edit reaches the model");
                check(graph.undo(), "Node edit has undo");
                check("Receive events".equals(graph.find("a").title), "Undo restores original title");
                check(graph.redo(), "Node edit has redo");
            }, () -> check("Edited 中文 🧭".equals(graph.find("a").title), "Redo restores edited title"));
            add(prefix + "port-connection", () -> {
                nodes(dark, "Port drag · persistent explicit endpoints");
                UiNodeGraph.Node a = graph.find("a"), b = graph.find("b");
                drag(point(graph, a.x + a.width, a.centerY()), point(graph, b.x, b.centerY()), Input.Buttons.LEFT);
            }, () -> {
                check(graph.getEdges().size == 1, "Port drag creates exactly one edge");
                check(graph.getSelectedEdge() == graph.getEdges().first(), "New edge is selected");
                check(graph.getEdges().first().fromPort == UiNodeGraph.Port.RIGHT
                    && graph.getEdges().first().toPort == UiNodeGraph.Port.LEFT, "Routing retains source and target ports");
            });
            add(prefix + "edge-properties", () -> {
                key(Input.Keys.F2);
                check(stage.getKeyboardFocus() instanceof UiTextField, "Edge editor exposes an editable label field");
                ((UiTextField) stage.getKeyboardFocus()).setText("Accepted / 通过");
            }, () -> {
                check(ui.overlays().dialogCount() == 1, "F2 opens selected edge editor");
            });
            add(prefix + "edge-edit-delete-undo", () -> {
                key(Input.Keys.ENTER);
                check("Accepted / 通过".equals(graph.getSelectedEdge().label), "Edge label commits");
                key(Input.Keys.FORWARD_DEL);
                check(graph.getEdges().size == 0, "Delete removes selected edge without deleting nodes");
                check(graph.getNodes().size == 2, "Edge deletion preserves both nodes");
                check(graph.undo(), "Edge deletion has undo");
            }, () -> check("Accepted / 通过".equals(graph.getSelectedEdge().label), "Undo restores selected labelled edge"));
            add(prefix + "edge-route-control-source", () -> {
                routeNodes(dark);
                routeOriginal = currentCurve();
                drag(point(graph, routeOriginal[2], routeOriginal[3]),
                    point(graph, routeOriginal[2] - 30, routeOriginal[3] + 96), Input.Buttons.LEFT);
                routeSource = currentCurve();
            }, () -> {
                near(routeSource[2], routeOriginal[2] - 30, "Source control follows horizontal pointer delta");
                near(routeSource[3], routeOriginal[3] + 96, "Source control follows vertical pointer delta");
                check(routeSource[4] == routeOriginal[4] && routeSource[5] == routeOriginal[5], "Source handle does not move target control");
                checkRouteEndpoints(routeSource);
                check(routeChanges == 1, "Source handle produces one committed edit");
            });
            add(prefix + "edge-route-control-target", () -> {
                float[] before = currentCurve();
                drag(point(graph, before[4], before[5]), point(graph, before[4] + 24, before[5] - 80), Input.Buttons.LEFT);
                routeTarget = currentCurve();
            }, () -> {
                near(routeTarget[4], routeSource[4] + 24, "Target control follows horizontal pointer delta");
                near(routeTarget[5], routeSource[5] - 80, "Target control follows vertical pointer delta");
                check(routeTarget[2] == routeSource[2] && routeTarget[3] == routeSource[3], "Target handle does not move source control");
                checkRouteEndpoints(routeTarget);
                check(routeChanges == 2, "Target handle produces one committed edit");
            });
            add(prefix + "edge-route-midpoint-dragging", () -> {
                routeMidpointX = curveMidpoint(routeTarget, 0); routeMidpointY = curveMidpoint(routeTarget, 1);
                Vector2 start = point(graph, routeMidpointX, routeMidpointY);
                routePointerEnd = point(graph, routeMidpointX - 24, routeMidpointY + 140);
                down(start, Input.Buttons.LEFT); movePointer(start, routePointerEnd);
            }, () -> {
                float[] curve = currentCurve();
                near(curveMidpoint(curve, 0), routeMidpointX - 24, "Midpoint stays under horizontal drag");
                near(curveMidpoint(curve, 1), routeMidpointY + 140, "Midpoint stays under vertical drag");
                checkRouteEndpoints(curve);
                check(routeChanges == 2, "In-progress drag does not emit persisted edit callbacks");
            });
            add(prefix + "edge-route-midpoint-committed", () -> {
                up(routePointerEnd, Input.Buttons.LEFT); routeAdjusted = currentCurve();
            }, () -> {
                check(routeChanges == 3, "Midpoint release commits exactly one edit");
                check(graph.getSelectedEdge().hasCustomPath(), "Adjusted route exposes persistent offsets");
                checkRouteEndpoints(routeAdjusted);
            });
            add(prefix + "edge-route-undo", () -> commandKey(Input.Keys.Z, false), () -> {
                sameCurve(routeTarget, currentCurve(), "Ctrl+Z undoes only the midpoint drag");
                check(graph.getSelectedEdge() != null, "Route undo preserves the selected connection");
            });
            add(prefix + "edge-route-redo", () -> commandKey(Input.Keys.Z, true), () ->
                sameCurve(routeAdjusted, currentCurve(), "Ctrl+Shift+Z restores the complete adjusted route"));
            add(prefix + "edge-route-reset-menu", () -> {
                float[] curve = currentCurve();
                Vector2 p = point(graph, curveMidpoint(curve, 0), curveMidpoint(curve, 1));
                if (width < 600) { down(p, Input.Buttons.LEFT); stage.act(.65f); up(p, Input.Buttons.LEFT); }
                else { down(p, Input.Buttons.RIGHT); up(p, Input.Buttons.RIGHT); }
            }, () -> check(ui.overlays().contextMenuCount() == 1, "Selected route offers reset through mouse / touch context menu"));
            add(prefix + "edge-route-reset", () -> {
                // Pointer-opened menus begin without an implicit selected row:
                // Add node, Edit connection, then Reset connection path.
                key(Input.Keys.DOWN); key(Input.Keys.DOWN); key(Input.Keys.DOWN); key(Input.Keys.ENTER);
            }, () -> {
                check(ui.overlays().contextMenuCount() == 0, "Reset command closes its menu");
                check(!graph.getSelectedEdge().hasCustomPath(), "Reset removes every custom control offset");
                sameCurve(routeOriginal, currentCurve(), "Reset restores automatic routing without moving endpoint ports");
            });
            add(prefix + "edge-route-reset-undo", () -> commandKey(Input.Keys.Z, false), () ->
                sameCurve(routeAdjusted, currentCurve(), "Reset is independently undoable"));
            add(prefix + "edge-route-read-only", () -> {
                routeEditor.readOnly(true);
                float[] curve = currentCurve();
                Vector2 p = point(graph, curveMidpoint(curve, 0), curveMidpoint(curve, 1));
                drag(p, new Vector2(p.x + 25, p.y + 40), Input.Buttons.LEFT);
                key(Input.Keys.FORWARD_DEL); key(Input.Keys.F2);
            }, () -> {
                check(graph.getEdges().size == 1 && graph.getNodes().size == 2, "Read-only route cannot be dragged or deleted");
                sameCurve(routeAdjusted, currentCurve(), "Read-only input preserves custom geometry");
                check(ui.overlays().dialogCount() == 0, "Read-only route cannot enter property editing");
                check(!graph.setEdgePathOffsets(graph.getSelectedEdge(), 0, 0, 0, 0), "Read-only mode blocks route mutation API");
            });
            add(prefix + "resize-node", () -> {
                nodes(dark, "Resize handle · one undoable edit");
                UiNodeGraph.Node a = graph.find("a"); tapNode(a);
                float top = a.y + a.height, before = a.width;
                drag(point(graph, a.x + a.width, a.y), point(graph, a.x + a.width + 60, a.y - 28), Input.Buttons.LEFT);
                check(a.width > before + 50, "Resize handle increases node width");
                check(Math.abs(a.y + a.height - top) < 1, "Resize preserves node top edge");
            }, () -> check(graph.canUndo(), "Resize creates a history step"));
            add(prefix + "box-selection", () -> {
                nodes(dark, "Empty drag box-selects · Space / middle drag pans");
                graph.frameSelectionMode(true);
                UiNodeGraph.Node a = graph.find("a");
                drag(point(graph, a.x - 20, a.y - 20), point(graph, a.x + a.width + 24, a.y + a.height + 20), Input.Buttons.LEFT);
            }, () -> check(graph.getSelection().size == 1 && "a".equals(graph.getSelectedNode().id), "Region drag selects only the intersecting node"));
            add(prefix + "middle-drag-pan", () -> {
                UiNodeGraph.Node a = graph.find("a");
                float beforePan = graph.getPanX(), beforeX = a.x;
                Vector2 start = point(graph, a.centerX(), a.centerY());
                drag(start, new Vector2(start.x + 35, start.y + 18), Input.Buttons.MIDDLE);
                check(Math.abs(graph.getPanX() - beforePan - 35) <= 1, "Middle drag pans over a node");
                check(a.x == beforeX, "Navigation does not mutate the diagram");
            }, () -> {});
            add(prefix + "flowchart-properties", () -> {
                base(dark, "Flowchart · symbols retain the same edit / connection workflow");
                UiFlowChart flow = new UiFlowChart(ui); graph = flow;
                UiNodeGraph.Node start = flow.addStep("start", "Start", UiFlowChart.Kind.START_END);
                UiNodeGraph.Node decision = flow.addStep("check", "Valid request?", UiFlowChart.Kind.DECISION);
                UiNodeGraph.Node done = flow.addStep("done", "Publish", UiFlowChart.Kind.PROCESS);
                flow.connectSteps(start, decision, "request"); flow.connectSteps(decision, done, "yes");
                mount(flow); flow.act(.01f); tapNode(decision); key(Input.Keys.F2);
            }, () -> check(ui.overlays().dialogCount() == 1, "Flowchart symbol opens shared node editor"));
            add(prefix + "workflow-properties", () -> {
                base(dark, "Workflow · actual step editor"); workflow = new UiWorkflow(ui).gridSnap(false);
                UiWorkflow.Step start = workflow.addStep("start", "Start", UiWorkflow.StepType.START, 40, 100);
                UiWorkflow.Step task = workflow.addStep("task", "Review request", UiWorkflow.StepType.TASK, 340, 100);
                workflow.connect(start, task, "submitted"); mount(workflow); workflow.fitToContent();
                workflow.selectStep(task); stage.setKeyboardFocus(workflow); key(Input.Keys.F2);
            }, () -> check(ui.overlays().dialogCount() == 1 && stage.getKeyboardFocus() instanceof UiTextField,
                "Workflow F2 opens editable title and description"));
            add(prefix + "workflow-condition-labels", () -> {
                base(dark, "Workflow conditions · collision-free editable labels");
                workflow = new UiWorkflow(ui).gridSnap(false);
                UiWorkflow.Step decision = workflow.addStep("decision", "Valid request?", UiWorkflow.StepType.DECISION, 190, 92);
                UiWorkflow.Step yes = workflow.addStep("yes", "Publish", UiWorkflow.StepType.TASK, 410, 150);
                UiWorkflow.Step no = workflow.addStep("no", "Reject", UiWorkflow.StepType.TASK, 410, 25);
                workflow.connect(decision, yes, "valid"); workflow.connect(decision, no, "invalid");
                mount(workflow); workflow.fitToContent();
            }, () -> {
                com.badlogic.gdx.math.Rectangle a = workflow.getTransitions().get(0).getLabelBounds();
                com.badlogic.gdx.math.Rectangle b = workflow.getTransitions().get(1).getLabelBounds();
                check(a.width > 0 && b.width > 0, "Both branch conditions remain visible");
                check(!a.overlaps(b), "Branch condition labels do not overlap");
                for (UiWorkflow.Step step : workflow.getSteps()) {
                    check(!a.overlaps(step.bounds()) && !b.overlaps(step.bounds()), "Condition labels avoid " + step.id);
                }
            });
            add(prefix + "workflow-condition-editor", () -> {
                UiWorkflow.Transition edge = workflow.getTransitions().get(1);
                com.badlogic.gdx.math.Rectangle bounds = edge.getLabelBounds();
                Vector2 p = point(workflow, bounds.x + bounds.width * .5f, bounds.y + bounds.height * .5f);
                down(p, Input.Buttons.LEFT); up(p, Input.Buttons.LEFT);
                check(workflow.getSelectedTransition() == edge, "Clicking the displaced chip selects its own transition");
                stage.setKeyboardFocus(workflow); key(Input.Keys.F2);
                check(stage.getKeyboardFocus() instanceof UiTextField, "Condition label opens the actual text editor");
                ((UiTextField)stage.getKeyboardFocus()).setText("retry / 重新处理");
            }, () -> check(ui.overlays().dialogCount() == 1, "Condition editor remains open for confirmation"));
            add(prefix + "workflow-condition-edit-committed", () -> {
                key(Input.Keys.ENTER);
                check("retry / 重新处理".equals(workflow.getSelectedTransition().label), "Condition edit commits to its transition");
                check(workflow.undo(), "Condition edit is undoable");
                check("invalid".equals(workflow.getSelectedTransition().label), "Undo restores the original condition");
                check(workflow.redo(), "Condition edit is redoable");
            }, () -> check("retry / 重新处理".equals(workflow.getSelectedTransition().label), "Redo restores the edited condition"));
            add(prefix + "mindmap-create-child", () -> {
                base(dark, "Mind map · Tab creates and edits a child"); mindMap = new UiMindMap(ui).snap(false);
                UiMindMap.MindNode root = mindMap.addRoot("root", "Product roadmap");
                mindMap.addChild(root, "existing", "Existing idea"); mount(mindMap); mindMap.fitToContent();
                mindMap.selectNode(root); stage.setKeyboardFocus(mindMap); key(Input.Keys.TAB);
                check(stage.getKeyboardFocus() instanceof UiTextField, "New child title accepts immediate text input");
                ((UiTextField) stage.getKeyboardFocus()).setText("New branch / 新分支");
            }, () -> {
                check(mindMap.getNodes().size == 3, "Tab creates exactly one child");
                check(ui.overlays().dialogCount() == 1, "New child immediately enters text editing");
            });
            add(prefix + "mindmap-child-committed", () -> {
                key(Input.Keys.ENTER); mindMap.fitToContent();
            }, () -> check("New branch / 新分支".equals(mindMap.getSelectedNode().title), "Child edit commits and stays selected"));
            add(prefix + "touch-long-press-menu", () -> {
                base(dark, "Touch · long press opens the same graph commands");
                graph = new UiNodeGraph(ui) { @Override protected boolean isTouchInput() { return true; } };
                graph.snap(false); graph.addNode("touch", "Long press me", "Edit · duplicate · delete", 60, 100);
                mount(graph); graph.fitToContent();
                Vector2 p = point(graph, graph.getNodes().first().centerX(), graph.getNodes().first().centerY());
                down(p, Input.Buttons.LEFT); stage.act(.65f); up(p, Input.Buttons.LEFT);
            }, () -> {
                check(ui.overlays().contextMenuCount() == 1, "Touch long-press opens commands without moving a node");
                Actor menu = stage.getRoot().findActor("gdxui-context-menu");
                check(menu != null && menu.getX() >= 7 && menu.getY() >= 7
                    && menu.getTop() <= stage.getHeight() - 7, "Touch command menu fits inside the stage");
            });
        }
        next();
    }
    private void nodes(boolean dark, String title) {
        base(dark, title); graph = new UiNodeGraph(ui).snap(false);
        graph.addNode("a", "Receive events", "Input / 输入", 60, 160);
        graph.addNode("b", "Publish result", "Output / 输出", 520, 160);
        mount(graph); graph.fitToContent();
    }
    private void routeNodes(boolean dark) {
        base(dark, width < 600 ? "Touch route editor · drag handles" : "Connection routes · control points / midpoint / undo / reset");
        routeEditor = new UiGraphEditor(ui) {
            @Override protected boolean isTouchInput() { return GraphEditingQaLauncher.this.width < 600; }
        };
        graph = routeEditor; graph.snap(false);
        UiNodeGraph.Node a = graph.addNode("route-a", "Receive events", "Fixed right-side port", 60, 160);
        UiNodeGraph.Node b = graph.addNode("route-b", "Publish result", "Fixed left-side port", 520, 160);
        graph.connect(a, UiNodeGraph.Port.RIGHT, b, UiNodeGraph.Port.LEFT, "route / 连线路径");
        mount(graph); graph.fitToContent();
        float[] curve = new float[8]; graph.getEdgeCurve(graph.getEdges().first(), curve);
        Vector2 p = point(graph, curveMidpoint(curve, 0), curveMidpoint(curve, 1));
        down(p, Input.Buttons.LEFT); up(p, Input.Buttons.LEFT);
        check(graph.getSelectedEdge() == graph.getEdges().first(), "Pointer selects the routed connection");
        routeChanges = 0; routeEditor.onGraphChanged(editor -> routeChanges++);
    }
    private float[] currentCurve() {
        float[] curve = new float[8]; graph.getEdgeCurve(graph.getSelectedEdge(), curve); return curve;
    }
    private static float curveMidpoint(float[] curve, int axis) {
        return (curve[axis] + 3 * curve[axis + 2] + 3 * curve[axis + 4] + curve[axis + 6]) * .125f;
    }
    private void checkRouteEndpoints(float[] curve) {
        check(curve[0] == routeOriginal[0] && curve[1] == routeOriginal[1]
            && curve[6] == routeOriginal[6] && curve[7] == routeOriginal[7], "Both port anchors remain fixed while routing changes");
    }
    private void near(float actual, float expected, String message) {
        check(Math.abs(actual - expected) <= 2 / graph.getZoom(), message + " (screen rounding tolerance 2px)");
    }
    private void sameCurve(float[] expected, float[] actual, String message) {
        boolean same = true;
        for (int i = 0; i < 8; i++) if (Math.abs(expected[i] - actual[i]) > .002f) same = false;
        check(same, message);
    }
    private void mount(UiCanvas canvas) { canvas.setBounds(20, 24, width - 40, height - 120); stage.addActor(canvas); canvas.validate(); }
    private void base(boolean dark, String title) {
        while (ui.overlays().dismissTop()) { }
        stage.cancelTouchFocus(); stage.setKeyboardFocus(null); stage.setScrollFocus(null); stage.clear();
        ui.setTheme(dark ? UiTheme.dark() : UiTheme.light());
        UiLabel heading = new UiLabel(ui, title, width < 600 ? 13 : 18).medium();
        heading.setBounds(20, height - 56, width - 40, 32); stage.addActor(heading);
        UiLabel sub = new UiLabel(ui, width + " × " + height + " · real GL / Scene2D input", 11);
        sub.setBounds(20, height - 82, width - 40, 22); stage.addActor(sub);
    }
    private void add(String name, Runnable setup, Runnable verify) { shots.add(new Shot(name, setup, verify)); }
    private void next() { frames = 0; try { shots.get(index).setup.run(); } catch (RuntimeException | AssertionError error) { fail(error); } }
    @Override public void render() {
        super.render();
        if (++frames < 20 || ui.fonts().pendingGlyphCount() > 0 && frames < 600) return;
        Shot shot = shots.get(index);
        try { check(ui.fonts().pendingGlyphCount() == 0, "Glyph queue settles"); shot.verify.run(); }
        catch (RuntimeException | AssertionError error) { fail(error); }
        // Verify callbacks may edit text, so draw that exact verified state before capture.
        super.render();
        FileHandle image = new FileHandle(output).child(shot.name + ".png"); image.parent().mkdirs();
        Pixmap pixels = ScreenUtils.getFrameBufferPixmap(0, 0, Gdx.graphics.getBackBufferWidth(), Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(image, pixels, -1, true); pixels.dispose(); System.out.println("GRAPH_EDITING_CAPTURE: " + shot.name);
        if (++index < shots.size()) { next(); return; }
        new FileHandle(output).child("interaction-report.txt").writeString(report.toString(), false, "UTF-8");
        System.out.println("GRAPH_EDITING_QA_FINISHED: captures=" + shots.size() + ", failures=" + failures.size());
        if (!failures.isEmpty()) throw new IllegalStateException("Graph editing QA failed: " + failures);
        Gdx.app.exit();
    }
    private void tapNode(UiNodeGraph.Node node) { Vector2 p = point(graph, node.centerX(), node.centerY()); down(p, Input.Buttons.LEFT); up(p, Input.Buttons.LEFT); }
    private Vector2 point(UiCanvas canvas, float x, float y) { return canvas.localToStageCoordinates(new Vector2(canvas.getPanX() + x * canvas.getZoom(), canvas.getPanY() + y * canvas.getZoom())); }
    private Vector2 screen(Vector2 p) { return stage.stageToScreenCoordinates(new Vector2(p)); }
    private void down(Vector2 p, int button) { Vector2 s = screen(p); stage.touchDown(Math.round(s.x), Math.round(s.y), 0, button); }
    private void up(Vector2 p, int button) { Vector2 s = screen(p); stage.touchUp(Math.round(s.x), Math.round(s.y), 0, button); }
    private void drag(Vector2 from, Vector2 to, int button) {
        down(from, button);
        movePointer(from, to);
        up(to, button);
    }
    private void movePointer(Vector2 from, Vector2 to) {
        for (int i = 1; i <= 8; i++) { Vector2 s = screen(new Vector2(from).lerp(to, i / 8f)); stage.touchDragged(Math.round(s.x), Math.round(s.y), 0); }
    }
    private void key(int key) { stage.keyDown(key); stage.keyUp(key); }
    /** Delivers real Stage key events with the modifier state queried by graph key bindings. */
    private void commandKey(int key, final boolean shift) {
        final Input previous = Gdx.input;
        Gdx.input = (Input) java.lang.reflect.Proxy.newProxyInstance(Input.class.getClassLoader(), new Class<?>[] {Input.class},
            (proxy, method, args) -> {
                if ("isKeyPressed".equals(method.getName())) {
                    int code = (Integer)args[0];
                    if (code == Input.Keys.CONTROL_LEFT || code == Input.Keys.CONTROL_RIGHT) return true;
                    if (code == Input.Keys.SHIFT_LEFT || code == Input.Keys.SHIFT_RIGHT) return shift;
                }
                return method.invoke(previous, args);
            });
        try { key(key); } finally { Gdx.input = previous; }
    }
    private void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        report.append("PASS ").append(shots.get(index).name).append(": ").append(message).append('\n');
    }
    private void fail(Throwable error) {
        String message = shots.get(index).name + ": " + error; failures.add(message); report.append("FAIL ").append(message).append('\n');
        System.err.println("GRAPH_EDITING_QA_FAIL: " + message);
    }
}
