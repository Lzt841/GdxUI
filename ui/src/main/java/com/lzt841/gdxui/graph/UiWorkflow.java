package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays.MenuItem;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Editable workflow surface with multi-selection, drag-to-connect ports,
 * touch/mouse panning and zoom (inherited from {@link UiCanvas}), snapping,
 * keyboard commands, undo/redo, validation and lightweight run-state feedback.
 * Coordinates exposed by the model are workflow-world coordinates.
 */
public class UiWorkflow extends UiCanvas {
    public enum StepType { START, TASK, DECISION, END, SUBPROCESS }
    public enum RunState { IDLE, READY, RUNNING, SUCCEEDED, FAILED, SKIPPED }

    private final Array<Step> steps = new Array<Step>();
    private final Array<Transition> transitions = new Array<Transition>();
    private final Array<Step> selected = new Array<Step>();
    private final Array<Snapshot> undo = new Array<Snapshot>();
    private final Array<Snapshot> redo = new Array<Snapshot>();
    private final Rectangle selectionBox = new Rectangle();
    private boolean selecting, dragging, dragMoved, gridSnap = true;
    private float snap = 16f, downX, downY, dragX, dragY;
    private Step draggingStep, hovered, connectingFrom;
    private Transition selectedTransition, pressedTransition;
    private boolean clickConnecting, frameSelectionMode, ignoreClick;
    private Object lastClicked;
    private long lastClickNanos;
    private float lastClickX, lastClickY;
    private Snapshot gestureBefore;
    private String connectLabel = "";
    private float layerGap = 104, siblingGap = 44;
    private List<String> validation = new ArrayList<String>();
    private List<StepState> clipboard;
    private final List<TransitionState> clipboardTransitions = new ArrayList<TransitionState>();
    private int pasteCount;
    private boolean framePending;
    private int nextCopy = 1;
    private StepListener selectionListener;
    private WorkflowListener workflowListener;
    private float[] transitionLabelObstacles = new float[0];
    private int transitionLabelObstacleCount;
    private long obstacleRevision, edgeLabelLayoutCount, textLayoutCount;
    private final float[] transitionCurve = new float[8];
    private final Rectangle drawTextBounds = new Rectangle();
    private CanvasGraphics drawingGraphics;
    private final GraphTextLayout.Measure titleMeasure = text -> drawingGraphics.textMediumWidth(text, 12);
    private final GraphTextLayout.Measure detailMeasure = text -> drawingGraphics.textWidth(text, 9);

    public UiWorkflow(UiContext ui) {
        super(ui);
        setName("ui-workflow");
        addListener(new com.badlogic.gdx.scenes.scene2d.InputListener() {
            @Override public boolean keyDown(com.badlogic.gdx.scenes.scene2d.InputEvent event, int keycode) {
                return handleKey(keycode);
            }
        });
    }

    public Array<Step> getSteps() { return new Array<Step>(steps); }
    public Array<Transition> getTransitions() { return new Array<Transition>(transitions); }
    public Array<Step> getSelection() { return new Array<Step>(selected); }
    public Step getSelectedStep() { return selected.size == 0 ? null : selected.peek(); }
    public Transition getSelectedTransition() { return selectedTransition; }
    /** Collision-placement searches, excluding stable frames served by the edge cache. */
    public long getEdgeLabelLayoutCount() { return edgeLabelLayoutCount; }
    public long getTextLayoutCount() { return textLayoutCount; }
    public List<String> getValidationErrors() { return new ArrayList<String>(validation); }
    public boolean isGridSnapEnabled() { return gridSnap; }
    public float getSnapSize() { return snap; }

    public UiWorkflow gridSnap(boolean enabled) { gridSnap = enabled; return this; }
    public UiWorkflow snapSize(float value) {
        if (!(value > 0) || Float.isInfinite(value) || Float.isNaN(value))
            throw new IllegalArgumentException("Snap size must be finite and positive");
        snap = value;
        return this;
    }
    public UiWorkflow connectLabel(String label) { connectLabel = label == null ? "" : label; return this; }
    /** Allows touch users to explicitly switch empty-space dragging to box selection. */
    public UiWorkflow frameSelectionMode(boolean value) { frameSelectionMode = value; return this; }
    public boolean isFrameSelectionMode() { return frameSelectionMode; }

    public void selectStep(Step step) {
        if (step != null) requireStep(step);
        selected.clear(); selectedTransition = null;
        if (step != null) selected.add(step);
        notifySelection(); viewportChanged();
    }

    public void selectTransition(Transition edge) {
        if (edge != null && !transitions.contains(edge, true)) throw new IllegalArgumentException("Transition is not in this workflow");
        selected.clear(); selectedTransition = edge;
        notifySelection(); viewportChanged();
    }

    /** Opens the same editor used by double-click, F2, and the touch context menu. */
    public boolean editSelection() {
        if (selectedTransition != null) { requestTransitionEditor(selectedTransition); return true; }
        if (selected.size != 1) return false;
        requestStepEditor(selected.first()); return true;
    }

    protected void requestStepEditor(Step step) {
        if (getStage() == null) return;
        final String id = step.id;
        GraphEditSupport.edit(ui, ui.tr("graph.editNode"), step.title, step.description, (title, description) -> {
            Step current = findStep(id);
            if (current != null) editStep(current, title, description);
        });
    }

    protected void requestTransitionEditor(Transition edge) {
        if (getStage() == null) return;
        GraphEditSupport.edit(ui, ui.tr("graph.editEdge"), edge.label, null, (title, ignored) -> {
            if (transitions.contains(edge, true)) editTransition(edge, title);
        });
    }

    /** Creates a selected node at a world-space position and opens its editor. */
    public Step createStep(StepType type, float x, float y) {
        Step step = addStep(uniqueCopyId("step"), ui.tr("graph.newWorkflowStep"), type,
            gridSnap ? snap(x) : x, gridSnap ? snap(y) : y);
        selectStep(step); requestStepEditor(step); return step;
    }

    /** Starts a touch-friendly two-tap connection from the selected step. */
    public boolean connectSelection() {
        if (selected.size != 1) return false;
        connectingFrom = selected.first(); clickConnecting = true;
        dragX = connectingFrom.x + connectingFrom.width;
        dragY = connectingFrom.y + connectingFrom.height * .5f;
        viewportChanged(); return true;
    }
    public UiWorkflow onSelectionChanged(StepListener listener) { selectionListener = listener; return this; }
    /** Receives structural edits and undo/redo notifications for persistence or collaboration. */
    public UiWorkflow onWorkflowChanged(WorkflowListener listener) { workflowListener = listener; return this; }
    public float getLayerGap() { return layerGap; }
    public float getSiblingGap() { return siblingGap; }
    /** Sets horizontal layer and vertical sibling spacing used by {@link #arrange()}. */
    public UiWorkflow layoutSpacing(float layerGap, float siblingGap) {
        requireNonNegativeFinite(layerGap, "Layer gap");
        requireNonNegativeFinite(siblingGap, "Sibling gap");
        this.layerGap = layerGap; this.siblingGap = siblingGap;
        arrange(); return this;
    }

    public Step addStep(String id, String title, StepType type, float x, float y) {
        requireUniqueId(id);
        Snapshot before = snapshot();
        Step step = new Step(id, title, type, x, y);
        steps.add(step);
        record(before);
        viewportChanged();
        return step;
    }

    public Step addStep(String id, String title, StepType type) {
        return addStep(id, title, type, worldX(getWidth() * .5f), worldY(getHeight() * .5f));
    }

    public Step findStep(String id) {
        for (Step step : steps) if (step.id.equals(id)) return step;
        return null;
    }

    public void editStep(Step step, String title, String description) {
        requireStep(step);
        Snapshot before = snapshot();
        step.title = title == null ? "" : title;
        step.description = description == null ? "" : description;
        record(before);
        viewportChanged();
    }

    public Transition connect(Step from, Step to, String label) {
        requireStep(from); requireStep(to);
        if (from == to) throw new IllegalArgumentException("A workflow transition cannot loop to the same step");
        for (Transition edge : transitions)
            if (edge.from == from && edge.to == to && safe(edge.label).equals(safe(label))) return edge;
        Snapshot before = snapshot();
        Transition edge = new Transition(from, to, label);
        transitions.add(edge);
        record(before);
        validateWorkflow();
        viewportChanged();
        return edge;
    }

    public void editTransition(Transition transition, String label) {
        if (transition == null || !transitions.contains(transition, true)) throw new IllegalArgumentException("Transition is not in this workflow");
        Snapshot before = snapshot();
        transition.label = label == null ? "" : label;
        record(before);
        viewportChanged();
    }

    public void removeTransition(Transition transition) {
        if (transition == null || !transitions.contains(transition, true)) return;
        Snapshot before = snapshot();
        transitions.removeValue(transition, true);
        if (selectedTransition == transition) selectedTransition = null;
        record(before);
        validateWorkflow();
        viewportChanged();
    }

    public void removeSelection() {
        if (selectedTransition != null) { removeTransition(selectedTransition); return; }
        if (selected.size == 0) return;
        Snapshot before = snapshot();
        Set<Step> removed = new HashSet<Step>();
        for (Step step : selected) removed.add(step);
        for (int i = transitions.size - 1; i >= 0; i--) {
            Transition edge = transitions.get(i);
            if (removed.contains(edge.from) || removed.contains(edge.to)) transitions.removeIndex(i);
        }
        for (Step step : selected) steps.removeValue(step, true);
        selected.clear(); draggingStep = hovered = connectingFrom = null;
        clickConnecting = false; selectedTransition = null;
        record(before);
        validateWorkflow();
        notifySelection();
        viewportChanged();
    }

    public void clearWorkflow() {
        if (steps.size == 0) return;
        Snapshot before = snapshot();
        steps.clear(); transitions.clear(); selected.clear();
        draggingStep = hovered = connectingFrom = null;
        selectedTransition = pressedTransition = null; clickConnecting = false;
        record(before); validateWorkflow(); notifySelection(); viewportChanged();
    }

    public void selectAll() { selectedTransition = null; selected.clear(); selected.addAll(steps); notifySelection(); viewportChanged(); }
    public void clearSelection() {
        if (selected.size > 0 || selectedTransition != null) {
            selected.clear(); selectedTransition = null; notifySelection(); viewportChanged();
        }
    }

    public boolean undo() {
        if (undo.size == 0) return false;
        redo.add(snapshot());
        restore(undo.pop());
        validateWorkflow(); notifySelection(); workflowChanged(); viewportChanged();
        return true;
    }

    public boolean redo() {
        if (redo.size == 0) return false;
        undo.add(snapshot());
        restore(redo.pop());
        validateWorkflow(); notifySelection(); workflowChanged(); viewportChanged();
        return true;
    }

    /** Returns structural workflow issues; cyclic routes are allowed for retries. */
    public List<String> validateWorkflow() {
        ArrayList<String> result = new ArrayList<String>();
        Map<String, Step> ids = new HashMap<String, Step>();
        Array<Step> starts = new Array<Step>();
        for (Step step : steps) {
            if (step.id.trim().isEmpty()) result.add("A step has an empty id.");
            else if (ids.put(step.id, step) != null) result.add("Duplicate step id: " + step.id);
            if (step.type == StepType.START) starts.add(step);
        }
        if (starts.size != 1) result.add("A workflow must contain exactly one start step.");
        boolean hasEnd = false;
        for (Step step : steps) {
            int incoming = 0, outgoing = 0;
            for (Transition edge : transitions) {
                if (edge.to == step) incoming++;
                if (edge.from == step) outgoing++;
            }
            if (step.type == StepType.START && incoming > 0) result.add(step.title + " is a start step with incoming transitions.");
            if (step.type == StepType.DECISION && outgoing < 2) result.add(step.title + " needs at least two decision routes.");
            if (step.type == StepType.END) { hasEnd = true; if (outgoing > 0) result.add(step.title + " is an end step with outgoing transitions."); }
            else if (step.type != StepType.START && outgoing == 0) result.add(step.title + " has no outgoing transition.");
        }
        if (steps.size > 0 && !hasEnd) result.add("A workflow must contain at least one end step.");
        if (starts.size == 1) {
            Set<Step> reachable = new HashSet<Step>();
            ArrayDeque<Step> queue = new ArrayDeque<Step>();
            queue.add(starts.first()); reachable.add(starts.first());
            while (!queue.isEmpty()) {
                Step current = queue.removeFirst();
                for (Transition edge : transitions) if (edge.from == current && reachable.add(edge.to)) queue.addLast(edge.to);
            }
            for (Step step : steps) if (!reachable.contains(step)) result.add(step.title + " is unreachable from the start.");
        }
        validation = result;
        return new ArrayList<String>(result);
    }

    /** Resets run state and marks the start node as active if validation succeeds. */
    public boolean startRun() {
        if (!validateWorkflow().isEmpty()) return false;
        for (Step step : steps) step.state = step.type == StepType.START ? RunState.RUNNING : RunState.READY;
        workflowChanged(); viewportChanged();
        return true;
    }

    /** Completes a running node and activates matching downstream routes. */
    public Array<Step> complete(Step step, String outcome) {
        requireStep(step);
        if (step.state != RunState.RUNNING) return new Array<Step>();
        step.state = RunState.SUCCEEDED;
        Array<Step> activated = new Array<Step>();
        int outgoingCount = 0, matchingCount = 0, fallbackCount = 0;
        for (Transition edge : transitions) if (edge.from == step) {
            outgoingCount++;
            if (safe(edge.label).isEmpty()) fallbackCount++;
            else if (safe(edge.label).equalsIgnoreCase(safe(outcome))) matchingCount++;
        }
        // A decision prefers explicit outcome matches, then unlabeled fallback
        // routes. If there is only one outgoing edge, allow it as an implicit
        // default. Do not treat a single matching edge as permission to activate
        // every other branch.
        boolean useFallback = step.type == StepType.DECISION && matchingCount == 0
            && (fallbackCount > 0 || outgoingCount == 1);
        for (Transition edge : transitions) if (edge.from == step && (step.type != StepType.DECISION
            || (matchingCount > 0 && safe(edge.label).equalsIgnoreCase(safe(outcome)))
            || (useFallback && (safe(edge.label).isEmpty() || outgoingCount == 1)))) {
            edge.active = true;
            edge.to.state = RunState.RUNNING;
            activated.add(edge.to);
        }
        workflowChanged(); viewportChanged();
        return activated;
    }

    public void fail(Step step) { requireStep(step); step.state = RunState.FAILED; workflowChanged(); viewportChanged(); }
    public void resetRun() { for (Step step : steps) step.state = RunState.IDLE; for (Transition edge : transitions) edge.active = false; workflowChanged(); viewportChanged(); }

    /** Places steps in topological columns, preserving order within each layer. */
    public void arrange() {
        if (steps.size == 0) return;
        Map<Step, Integer> depth = FlowLayout.depths(steps, transitions,
            edge -> edge.from, edge -> edge.to, step -> step.type == StepType.START);
        int maxDepth = 0;
        for (Step step : steps) maxDepth = Math.max(maxDepth, depth.get(step));
        Array<Array<Step>> layers = new Array<Array<Step>>();
        for (int i = 0; i <= maxDepth; i++) layers.add(new Array<Step>());
        for (Step step : steps) layers.get(depth.get(step)).add(step);
        Snapshot before = snapshot();
        float x = 0;
        for (Array<Step> layer : layers) {
            float layerHeight = 0;
            for (Step step : layer) layerHeight += step.height + siblingGap;
            float y = layerHeight * .5f;
            float width = 0;
            for (Step step : layer) width = Math.max(width, step.width);
            for (Step step : layer) { y -= step.height + siblingGap; step.x = x + (width - step.width) * .5f; step.y = y; }
            x += width + layerGap;
        }
        record(before); fitToContent(); viewportChanged();
    }

    public void fitToContent() {
        if (steps.size == 0) { framePending = false; return; }
        if (getWidth() <= 0 || getHeight() <= 0) { framePending = true; return; }
        float left = Float.POSITIVE_INFINITY, bottom = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY, top = Float.NEGATIVE_INFINITY;
        for (Step step : steps) { left = Math.min(left, step.x); bottom = Math.min(bottom, step.y); right = Math.max(right, step.x + step.width); top = Math.max(top, step.y + step.height); }
        frame(left, bottom, right - left, top - bottom, 44);
        framePending = false;
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (framePending && getWidth() > 0 && getHeight() > 0) fitToContent();
    }

    @Override protected boolean onCanvasPointerDown(float x, float y, int pointer, int button) {
        if (button != Input.Buttons.LEFT) return false;
        if (getStage() != null) getStage().setKeyboardFocus(this);
        downX = x; downY = y; hovered = hit(x, y);
        pressedTransition = null; ignoreClick = false;
        if (clickConnecting && connectingFrom != null) {
            ignoreClick = true;
            Step source = connectingFrom;
            clickConnecting = false; connectingFrom = null;
            if (hovered != null && hovered != source) selectTransition(connect(source, hovered, connectLabel));
            viewportChanged(); return true;
        }
        boolean additive = shiftDown() || commandDown();
        if (hovered == null) {
            pressedTransition = hitTransition(x, y);
            if (pressedTransition != null) { selectTransition(pressedTransition); return true; }
            if (!additive) {
                clearSelection();
            }
            selecting = !isTouchInput() || frameSelectionMode || additive;
            if (selecting) selectionBox.set(x, y, 0, 0);
            return selecting;
        }
        selectedTransition = null;
        if (portHit(hovered, x, y, true)) {
            ignoreClick = true;
            connectingFrom = hovered;
            dragX = x; dragY = y;
            return true;
        }
        if (!selected.contains(hovered, true)) {
            if (!additive) selected.clear();
            selected.add(hovered); notifySelection();
        } else if (commandDown()) {
            selected.removeValue(hovered, true); notifySelection(); return true;
        }
        draggingStep = hovered;
        dragging = true;
        dragMoved = false;
        dragX = x; dragY = y;
        gestureBefore = snapshot();
        return true;
    }

    @Override protected void onCanvasGestureCancelled() {
        selecting = false;
        selectionBox.set(0, 0, 0, 0);
        dragging = false;
        dragMoved = false;
        draggingStep = null;
        connectingFrom = null;
        clickConnecting = false; pressedTransition = null;
        if (gestureBefore != null) {
            restore(gestureBefore);
            gestureBefore = null;
            notifySelection();
        }
        viewportChanged();
    }

    @Override protected void onCanvasPointerDragged(float x, float y, int pointer) {
        if (selecting) {
            selectionBox.set(Math.min(downX, x), Math.min(downY, y), Math.abs(x - downX), Math.abs(y - downY));
            viewportChanged(); return;
        }
        if (connectingFrom != null) { dragX = x; dragY = y; ui.requestRendering(); return; }
        if (!dragging || selected.size == 0) return;
        if (!dragMoved && (float)Math.hypot(x - downX, y - downY) * getZoom() < 3) return;
        dragMoved = true;
        float dx = x - dragX, dy = y - dragY;
        dragX = x; dragY = y;
        for (Step step : selected) { step.x += dx; step.y += dy; }
        viewportChanged();
    }

    @Override protected void onCanvasPointerUp(float x, float y, int pointer, int button) {
        boolean clicked = Math.hypot(x - downX, y - downY) * getZoom() < 4;
        Object clickTarget = pressedTransition != null ? pressedTransition : draggingStep;
        if (selecting) {
            for (Step step : steps) if (selectionBox.overlaps(step.bounds())) {
                if (!selected.contains(step, true)) selected.add(step);
            }
            selecting = false; notifySelection();
        }
        if (connectingFrom != null && !clickConnecting) {
            Step target = hit(x, y);
            Step source = connectingFrom; connectingFrom = null;
            if (target != null && target != source && portHit(target, x, y, false)) connect(source, target, connectLabel);
            ui.requestRendering();
        }
        if (dragging) {
            if (gridSnap && dragMoved && draggingStep != null) {
                float dx = snap(draggingStep.x) - draggingStep.x, dy = snap(draggingStep.y) - draggingStep.y;
                for (Step step : selected) { step.x += dx; step.y += dy; }
            }
            dragging = false; draggingStep = null;
            dragMoved = false;
            if (gestureBefore != null) record(gestureBefore);
            gestureBefore = null; viewportChanged();
        }
        pressedTransition = null;
        if (clicked && !clickConnecting && !ignoreClick) handleClick(clickTarget, x, y);
    }

    @Override protected void onCanvasPointerMoved(float x, float y) {
        if (clickConnecting) { dragX = x; dragY = y; ui.requestRendering(); }
        Step next = hit(x, y);
        if (next != hovered) { hovered = next; ui.requestRendering(); }
    }

    private void handleClick(Object target, float x, float y) {
        long now = System.nanoTime();
        if (lastClickNanos != 0 && now - lastClickNanos < 400000000L && lastClicked == target
            && Math.hypot(x - lastClickX, y - lastClickY) * getZoom() < 10) {
            lastClickNanos = 0;
            if (target instanceof Step) requestStepEditor((Step)target);
            else if (target instanceof Transition) requestTransitionEditor((Transition)target);
            else createStep(StepType.TASK, x, y);
        } else {
            lastClicked = target; lastClickNanos = now; lastClickX = x; lastClickY = y;
        }
    }

    /** Right-click on desktop and long-press on touch expose identical editing commands. */
    @Override protected boolean onCanvasContextMenu(float x, float y) {
        if (getStage() == null) return false;
        Step step = hit(x, y);
        Transition edge = step == null ? hitTransition(x, y) : null;
        if (step != null && !selected.contains(step, true)) selectStep(step);
        else if (edge != null) selectTransition(edge);
        else if (step == null) clearSelection();
        Array<MenuItem> actions = new Array<MenuItem>();
        if (step != null || edge != null) {
            actions.add(MenuItem.action(ui.tr(step != null ? "graph.editNode" : "graph.editEdge"), () -> editSelection())
                .shortcut("F2").disabled(step != null && selected.size != 1));
            if (step != null) {
                actions.add(MenuItem.action(ui.tr("graph.connectFromNode"), () -> connectSelection()).disabled(selected.size != 1));
                actions.add(MenuItem.action(ui.tr("graph.duplicate"), this::duplicateSelection).shortcut("Ctrl+D"));
                actions.add(MenuItem.action(ui.tr("graph.copy"), this::copySelection).shortcut("Ctrl+C"));
            }
            actions.add(MenuItem.action(ui.tr("graph.delete"), this::removeSelection).shortcut("Delete"));
            actions.add(MenuItem.separator());
        } else {
            actions.add(MenuItem.action(ui.tr("graph.addStart"), () -> createStep(StepType.START, x, y)));
            actions.add(MenuItem.action(ui.tr("graph.addTask"), () -> createStep(StepType.TASK, x, y)));
            actions.add(MenuItem.action(ui.tr("graph.addDecision"), () -> createStep(StepType.DECISION, x, y)));
            actions.add(MenuItem.action(ui.tr("graph.addEnd"), () -> createStep(StepType.END, x, y)));
            actions.add(MenuItem.action(ui.tr("graph.addSubprocess"), () -> createStep(StepType.SUBPROCESS, x, y)));
            actions.add(MenuItem.action(ui.tr("graph.paste"), this::pasteSelection).disabled(clipboard == null || clipboard.isEmpty()));
            actions.add(MenuItem.separator());
        }
        actions.add(MenuItem.toggle(ui.tr("graph.boxSelect"), frameSelectionMode, value -> frameSelectionMode(value)));
        actions.add(MenuItem.action(ui.tr("graph.arrange"), this::arrange));
        actions.add(MenuItem.action(ui.tr("graph.fit"), this::fitToContent));
        actions.add(MenuItem.action(ui.tr("graph.undo"), () -> undo()).disabled(undo.size == 0));
        actions.add(MenuItem.action(ui.tr("graph.redo"), () -> redo()).disabled(redo.size == 0));
        Vector2 point = localToStageCoordinates(worldToLocal(x, y, new Vector2()));
        ui.overlays().contextMenu(point.x, point.y, actions.toArray(MenuItem.class));
        return true;
    }

    @Override protected void drawContent(CanvasGraphics g, Batch batch, float alpha) {
        int capacity = (steps.size + transitions.size) * 4;
        if (transitionLabelObstacles.length < capacity)
            transitionLabelObstacles = java.util.Arrays.copyOf(transitionLabelObstacles, capacity);
        transitionLabelObstacleCount = 0;
        for (Step step : steps) reserveTransitionLabelSpace(step.x, step.y, step.width, step.height);
        // Only this frame's earlier chips are obstacles. Old positions must not
        // repel their own labels after a pan, zoom, edit or removed transition.
        for (Transition edge : transitions) edge.labelBounds.set(0, 0, 0, 0);
        for (Transition edge : transitions) {
            drawTransition(g, edge, alpha);
            if (edge.labelBounds.width > 0 && edge.labelBounds.height > 0)
                reserveTransitionLabelSpace(edge.labelBounds.x, edge.labelBounds.y,
                    edge.labelBounds.width, edge.labelBounds.height);
        }
        if (connectingFrom != null) {
            g.line(connectingFrom.x + connectingFrom.width, connectingFrom.y + connectingFrom.height * .5f,
                dragX, dragY, 2, ui.theme().accent, .82f);
        }
        float nodeMargin = Math.max(12, 12 / getZoom());
        for (Step step : steps)
            if (isWorldBoundsVisible(step.x, step.y, step.width, step.height, nodeMargin)) drawStep(g, step, alpha);
        if (selecting && selectionBox.width > 0 && selectionBox.height > 0) {
            g.rect(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, ui.theme().accent, .12f);
            g.border(selectionBox.x, selectionBox.y, selectionBox.width, selectionBox.height, 2, 1, ui.theme().accent, .9f);
        }
    }

    private void reserveTransitionLabelSpace(float x, float y, float width, float height) {
        int p = transitionLabelObstacleCount++ * 4;
        if (transitionLabelObstacles[p] != x || transitionLabelObstacles[p + 1] != y
            || transitionLabelObstacles[p + 2] != width || transitionLabelObstacles[p + 3] != height) obstacleRevision++;
        transitionLabelObstacles[p] = x; transitionLabelObstacles[p + 1] = y;
        transitionLabelObstacles[p + 2] = width; transitionLabelObstacles[p + 3] = height;
    }

    protected void drawStep(CanvasGraphics g, Step step, float alpha) {
        boolean isSelected = selected.contains(step, true);
        Color border = isSelected ? ui.theme().accent : step == hovered ? ui.theme().muted : ui.theme().border;
        Color fill = isSelected ? ui.theme().accentSoft : ui.theme().surface;
        if (step.type == StepType.DECISION) {
            float cx = step.x + step.width * .5f, cy = step.y + step.height * .5f;
            g.triangle(cx, step.y + step.height, step.x + step.width, cy, cx, step.y, fill, 1);
            g.triangle(cx, step.y + step.height, cx, step.y, step.x, cy, fill, 1);
            g.line(cx, step.y + step.height, step.x + step.width, cy, isSelected ? 2 : 1, border, alpha);
            g.line(step.x + step.width, cy, cx, step.y, isSelected ? 2 : 1, border, alpha);
            g.line(cx, step.y, step.x, cy, isSelected ? 2 : 1, border, alpha);
            g.line(step.x, cy, cx, step.y + step.height, isSelected ? 2 : 1, border, alpha);
        } else {
            float radius = step.type == StepType.START || step.type == StepType.END ? step.height * .5f : 9;
            g.roundRect(step.x, step.y, step.width, step.height, radius, fill, 1);
            g.border(step.x, step.y, step.width, step.height, radius, isSelected ? 2 : 1, border, alpha);
            Color accent = typeColor(step.type);
            if (step.type != StepType.START && step.type != StepType.END)
                g.roundRect(step.x + 10, step.y + 10, 4, step.height - 20, 2, accent, alpha);
        }
        drawStepText(g, step, alpha);
        if (step.state != RunState.IDLE) {
            Color status = stateColor(step.state);
            g.roundRect(step.x + step.width - 12, step.y + step.height - 12, 7, 7, 4, status, alpha);
        }
        drawPort(g, step.x, step.y + step.height * .5f, false, alpha);
        drawPort(g, step.x + step.width, step.y + step.height * .5f, true, alpha);
    }

    private void drawStepText(CanvasGraphics g, Step step, float alpha) {
        Rectangle box = stepTextBounds(step, drawTextBounds);
        float titleSize = Math.max(7, 12 * getZoom()) / getZoom();
        float detailSize = Math.max(7, 9 * getZoom()) / getZoom();
        float multiplier = ui.fonts().getScaleMultiplier();
        float titleHeight = titleSize * multiplier * 1.35f, detailHeight = detailSize * multiplier * 1.4f;
        if (box.height < titleHeight || box.width <= 0) return;
        drawingGraphics = g;
        long before = step.titleFit.layoutCount() + step.detailFit.layoutCount();
        String title = step.titleFit.fit(step.title, box.width, 12, getZoom(), ui.fonts().generation(), titleMeasure);
        String detail = step.detailFit.fit(step.description, box.width, 9, getZoom(), ui.fonts().generation(), detailMeasure);
        textLayoutCount += step.titleFit.layoutCount() + step.detailFit.layoutCount() - before;
        boolean showDetail = !detail.isEmpty() && box.height >= titleHeight + detailHeight + 4;
        float groupHeight = titleHeight + (showDetail ? detailHeight + 4 : 0);
        float bottom = box.y + (box.height - groupHeight) * .5f;
        float titleBottom = bottom + (showDetail ? detailHeight + 4 : 0);
        boolean centered = step.type == StepType.DECISION || step.type == StepType.START || step.type == StepType.END;
        float titleX = centered ? box.x + (box.width - g.textMediumWidth(title, 12)) * .5f : box.x;
        g.textMedium(title, titleX, g.centeredTextBaseline(titleBottom, titleHeight, 12, true), 12, ui.theme().text, alpha);
        if (showDetail) {
            float detailX = centered ? box.x + (box.width - g.textWidth(detail, 9)) * .5f : box.x;
            g.text(detail, detailX, g.centeredTextBaseline(bottom, detailHeight, 9, false), 9, ui.theme().muted, alpha);
        }
    }

    /** Safe text rectangles are inscribed in the actual symbol, including diamonds and pills. */
    static Rectangle stepTextBounds(Step step) {
        return stepTextBounds(step, new Rectangle());
    }

    private static Rectangle stepTextBounds(Step step, Rectangle out) {
        if (step.type == StepType.DECISION)
            return out.set(step.x + step.width * .26f, step.y + step.height * .26f, step.width * .48f, step.height * .48f);
        float inset = step.type == StepType.START || step.type == StepType.END ? step.height * .35f + 8 : 22;
        return out.set(step.x + inset, step.y + 10, Math.max(0, step.width - inset * 2), Math.max(0, step.height - 20));
    }

    protected void drawTransition(CanvasGraphics g, Transition edge, float alpha) {
        float sx = edge.from.x + edge.from.width, sy = edge.from.y + edge.from.height * .5f;
        float ex = edge.to.x, ey = edge.to.y + edge.to.height * .5f;
        float distance = Math.abs(ex - sx), bend = Math.max(28, distance * .42f);
        float c1x = sx + bend, c1y = sy, c2x = ex - bend, c2y = ey;
        Color color = edge == selectedTransition ? ui.theme().accent : edge.active ? ui.theme().success : ui.theme().subtle;
        float thickness = edge == selectedTransition ? 2.8f : 1.8f;
        if (isWorldCurveVisible(sx, sy, c1x, c1y, c2x, c2y, ex, ey, Math.max(12, 12 / getZoom()))) {
            float lx = sx, ly = sy;
            for (int i = 1; i <= 16; i++) {
                float t = i / 16f, inv = 1 - t;
                float px = inv * inv * inv * sx + 3 * inv * inv * t * c1x + 3 * inv * t * t * c2x + t * t * t * ex;
                float py = inv * inv * inv * sy + 3 * inv * inv * t * c1y + 3 * inv * t * t * c2y + t * t * t * ey;
                g.line(lx, ly, px, py, thickness, color, alpha); lx = px; ly = py;
            }
            g.line(ex - 8, ey + 4, ex, ey, 1.8f, color, alpha);
            g.line(ex - 8, ey - 4, ex, ey, 1.8f, color, alpha);
        }
        if (!edge.label.isEmpty()) {
            float inverseZoom = 1 / getZoom();
            float maximum = Math.min(220, Math.max(0, getWidth() - 28)) * inverseZoom;
            drawingGraphics = g;
            long textBefore = edge.labelFit.layoutCount();
            String label = edge.labelFit.fit(edge.label, maximum, 9, getZoom(), ui.fonts().generation(), detailMeasure);
            textLayoutCount += edge.labelFit.layoutCount() - textBefore;
            if (label.isEmpty()) { edge.labelBounds.set(0, 0, 0, 0); return; }
            float width = g.textWidth(label, 9) + 12 * inverseZoom;
            float height = g.textSize(9) * ui.fonts().getScaleMultiplier() * 1.4f + 8 * inverseZoom;
            transitionCurve[0] = sx; transitionCurve[1] = sy; transitionCurve[2] = c1x; transitionCurve[3] = c1y;
            transitionCurve[4] = c2x; transitionCurve[5] = c2y; transitionCurve[6] = ex; transitionCurve[7] = ey;
            long before = edge.labelLayout.layoutCount();
            EdgeLabelLayout.Placement placement = edge.labelLayout.place(obstacleRevision, transitionCurve, transitionLabelObstacles,
                transitionLabelObstacleCount, width, height, worldX(8), worldY(8),
                worldX(getWidth() - 8), worldY(getHeight() - 8), 6 * inverseZoom);
            edgeLabelLayoutCount += edge.labelLayout.layoutCount() - before;
            if (placement == null) { edge.labelBounds.set(0, 0, 0, 0); return; }
            float cx = placement.centerX, cy = placement.centerY;
            edge.labelBounds.set(cx - width * .5f, cy - height * .5f, width, height);
            if (placement.detached) {
                g.line(placement.anchorX, placement.anchorY, placement.leaderX, placement.leaderY,
                    inverseZoom, color, alpha * .45f);
                g.roundRect(placement.anchorX - 1.5f * inverseZoom, placement.anchorY - 1.5f * inverseZoom,
                    3 * inverseZoom, 3 * inverseZoom, 1.5f * inverseZoom, color, alpha * .65f);
            }
            g.roundRect(edge.labelBounds.x, edge.labelBounds.y, width, height, 6 * inverseZoom, ui.theme().surface, alpha);
            g.border(edge.labelBounds.x, edge.labelBounds.y, width, height, 6 * inverseZoom, inverseZoom,
                edge == selectedTransition ? ui.theme().accent : ui.theme().border, alpha);
            g.text(label, cx - g.textWidth(label, 9) * .5f,
                g.centeredTextBaseline(edge.labelBounds.y, height, 9, false), 9, ui.theme().muted, alpha);
        } else edge.labelBounds.set(0, 0, 0, 0);
    }

    static EdgeLabelLayout.Placement transitionLabelPlacement(Transition edge, float[] obstacles, int obstacleCount,
        float width, float height, float minX, float minY, float maxX, float maxY, float gap) {
        float sx = edge.from.x + edge.from.width, sy = edge.from.y + edge.from.height * .5f;
        float ex = edge.to.x, ey = edge.to.y + edge.to.height * .5f;
        float bend = Math.max(28, Math.abs(ex - sx) * .42f);
        return EdgeLabelLayout.place(sx, sy, sx + bend, sy, ex - bend, ey, ex, ey,
            obstacles, obstacleCount, width, height, minX, minY, maxX, maxY, gap);
    }

    static EdgeLabelLayout.Placement transitionLabelPlacement(Transition edge, Array<Step> nodes, float width, float height) {
        float sx = edge.from.x + edge.from.width, sy = edge.from.y + edge.from.height * .5f;
        float ex = edge.to.x, ey = edge.to.y + edge.to.height * .5f;
        float bend = Math.max(28, Math.abs(ex - sx) * .42f);
        EdgeLabelLayout.Placement preferred = EdgeLabelLayout.place(sx, sy, sx + bend, sy, ex - bend, ey, ex, ey,
            edge.from.x, edge.from.y, edge.from.width, edge.from.height,
            edge.to.x, edge.to.y, edge.to.width, edge.to.height, width, height);
        for (int ring = 0; ring <= 16; ring++) for (int side = -1; side <= 1; side += 2) {
            float cy = preferred.centerY + ring * (height + 8) * side;
            boolean overlaps = false;
            for (Step node : nodes) if (EdgeLabelLayout.overlapsNode(preferred.centerX, cy, width, height,
                node.x, node.y, node.width, node.height, 7)) { overlaps = true; break; }
            if (!overlaps) return new EdgeLabelLayout.Placement(preferred.centerX, cy);
        }
        float top = preferred.centerY;
        for (Step node : nodes) top = Math.max(top, node.y + node.height);
        return new EdgeLabelLayout.Placement(preferred.centerX, top + height * .5f + 8);
    }

    protected void drawPort(CanvasGraphics g, float x, float y, boolean output, float alpha) {
        g.roundRect(x - 4, y - 4, 8, 8, 4, output ? ui.theme().accent : ui.theme().surface, alpha);
        if (!output) g.border(x - 4, y - 4, 8, 8, 4, 1.4f, ui.theme().accent, alpha);
    }

    protected boolean handleKey(int key) {
        boolean command = commandDown();
        if (command) {
            if (key == Input.Keys.A) { selectAll(); return true; }
            if (key == Input.Keys.Z) return shiftDown() ? redo() : undo();
            if (key == Input.Keys.Y || key == Input.Keys.R) return redo();
            if (key == Input.Keys.C) { copySelection(); return true; }
            if (key == Input.Keys.V) { pasteSelection(); return true; }
            if (key == Input.Keys.D) { duplicateSelection(); return true; }
            if (key == Input.Keys.G) { arrange(); return true; }
            if (key == Input.Keys.F) { fitToContent(); return true; }
        }
        switch (key) {
            case Input.Keys.BACKSPACE: case Input.Keys.FORWARD_DEL: removeSelection(); return true;
            case Input.Keys.ESCAPE: onCanvasGestureCancelled(); clearSelection(); return true;
            case Input.Keys.F2: case Input.Keys.ENTER: return editSelection();
            case Input.Keys.INSERT: createStep(StepType.TASK, worldX(getWidth() * .5f), worldY(getHeight() * .5f)); return true;
            case Input.Keys.MENU: return onCanvasContextMenu(worldX(getWidth() * .5f), worldY(getHeight() * .5f));
            case Input.Keys.LEFT: case Input.Keys.RIGHT: case Input.Keys.UP: case Input.Keys.DOWN:
                nudge(key); return true;
            default: return false;
        }
    }

    private void nudge(int key) {
        if (selected.size == 0) return;
        Snapshot before = snapshot();
        float amount = shiftDown() ? snap * 4 : snap;
        float dx = key == Input.Keys.LEFT ? -amount : key == Input.Keys.RIGHT ? amount : 0;
        float dy = key == Input.Keys.DOWN ? -amount : key == Input.Keys.UP ? amount : 0;
        for (Step step : selected) { step.x += dx; step.y += dy; }
        record(before); viewportChanged();
    }

    public void copySelection() {
        clipboard = new ArrayList<StepState>(); clipboardTransitions.clear(); pasteCount = 0;
        for (Step step : selected) clipboard.add(new StepState(step));
        for (Transition edge : transitions) if (selected.contains(edge.from, true) && selected.contains(edge.to, true))
            clipboardTransitions.add(new TransitionState(edge));
    }

    public void pasteSelection() {
        if (clipboard == null || clipboard.isEmpty()) return;
        Snapshot before = snapshot(); selected.clear(); selectedTransition = null; pasteCount++;
        Map<String, Step> clones = new HashMap<String, Step>();
        for (StepState state : clipboard) {
            Step clone = new Step(uniqueCopyId(state.id), state.title, state.type,
                state.x + snap * 2 * pasteCount, state.y - snap * 2 * pasteCount);
            clone.description = state.description; clone.width = state.width; clone.height = state.height;
            steps.add(clone); selected.add(clone); clones.put(state.id, clone);
        }
        for (TransitionState edge : clipboardTransitions) if (clones.containsKey(edge.from) && clones.containsKey(edge.to))
            transitions.add(new Transition(clones.get(edge.from), clones.get(edge.to), edge.label));
        record(before); validateWorkflow(); notifySelection(); viewportChanged();
    }

    public void duplicateSelection() { copySelection(); pasteSelection(); }

    private String uniqueCopyId(String base) {
        String id;
        do { id = base + "_copy" + nextCopy++; } while (findStep(id) != null);
        return id;
    }

    protected Step hit(float x, float y) {
        // Keep a minimum physical touch target when the canvas is zoomed out.
        // The model remains in world coordinates, so the slop is derived from
        // the current zoom and does not change the rendered node bounds.
        float slop = Math.max(0f, 8f / Math.max(.01f, getZoom()));
        for (int i = steps.size - 1; i >= 0; i--) {
            Step step = steps.get(i);
            if (x >= step.x - slop && x <= step.x + step.width + slop
                && y >= step.y - slop && y <= step.y + step.height + slop) return step;
        }
        return null;
    }

    protected boolean portHit(Step step, float px, float py, boolean output) {
        // Port visuals are intentionally small, but touch interaction should
        // remain reliable at every zoom level. Use a 16px minimum screen
        // radius while retaining the normal 14px world-space target.
        float radius = Math.max(14f, 16f / Math.max(.01f, getZoom()));
        float portX = output ? step.x + step.width : step.x;
        return Math.abs(px - portX) <= radius && Math.abs(py - (step.y + step.height * .5f)) <= radius;
    }

    /** Finds a transition using a screen-space tolerance, matching its rendered bezier route. */
    protected Transition hitTransition(float x, float y) {
        float tolerance = (isTouchInput() ? 12f : 7f) / getZoom();
        Transition nearest = null;
        float distance = tolerance;
        for (int i = transitions.size - 1; i >= 0; i--) {
            Transition candidate = transitions.get(i);
            if (candidate.labelBounds.width > 0 && candidate.labelBounds.height > 0
                && candidate.labelBounds.contains(x, y)) return candidate;
            float current = distanceToTransition(candidate, x, y);
            if (current <= distance) { nearest = candidate; distance = current; }
        }
        return nearest;
    }

    static float distanceToTransition(Transition edge, float x, float y) {
        float sx = edge.from.x + edge.from.width, sy = edge.from.y + edge.from.height * .5f;
        float ex = edge.to.x, ey = edge.to.y + edge.to.height * .5f;
        float bend = Math.max(28f, Math.abs(ex - sx) * .42f);
        float lx = sx, ly = sy, minimum = Float.POSITIVE_INFINITY;
        for (int i = 1; i <= 32; i++) {
            float t = i / 32f, inv = 1 - t;
            float px = inv * inv * inv * sx + 3 * inv * inv * t * (sx + bend) + 3 * inv * t * t * (ex - bend) + t * t * t * ex;
            float py = inv * inv * inv * sy + 3 * inv * inv * t * sy + 3 * inv * t * t * ey + t * t * t * ey;
            float dx = px - lx, dy = py - ly, length = dx * dx + dy * dy;
            float projection = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - lx) * dx + (y - ly) * dy) / length));
            float nx = x - lx - projection * dx, ny = y - ly - projection * dy;
            minimum = Math.min(minimum, nx * nx + ny * ny);
            lx = px; ly = py;
        }
        return (float)Math.sqrt(minimum);
    }

    private float snap(float value) { return Math.round(value / snap) * snap; }
    private boolean shiftDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)); }
    private boolean commandDown() { return com.badlogic.gdx.Gdx.input != null && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT) || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SYM)); }
    private void requireUniqueId(String id) { if (id == null || id.trim().isEmpty() || findStep(id) != null) throw new IllegalArgumentException("Workflow step id must be non-empty and unique"); }
    private void requireStep(Step step) { if (step == null || !steps.contains(step, true)) throw new IllegalArgumentException("Step is not in this workflow"); }
    private void notifySelection() { if (selectionListener != null) selectionListener.changed(getSelection()); }
    /** Extension hook for subclasses that render or persist a custom workflow model. */
    protected void workflowChanged() { if (workflowListener != null) workflowListener.changed(this); }
    private void record(Snapshot before) {
        if (before == null || before.same(snapshot())) return;
        undo.add(before); if (undo.size > 100) undo.removeIndex(0); redo.clear(); workflowChanged();
    }
    private Snapshot snapshot() { return new Snapshot(steps, transitions, selected, selectedTransition); }
    private void restore(Snapshot snapshot) {
        steps.clear(); transitions.clear(); selected.clear();
        selectedTransition = pressedTransition = null; connectingFrom = draggingStep = hovered = null;
        clickConnecting = selecting = dragging = dragMoved = false;
        Map<String, Step> copy = new HashMap<String, Step>();
        for (StepState state : snapshot.steps) { Step step = state.create(); steps.add(step); copy.put(step.id, step); }
        for (TransitionState state : snapshot.transitions) { Step from = copy.get(state.from), to = copy.get(state.to); if (from != null && to != null) { Transition edge = new Transition(from, to, state.label); edge.active = state.active; transitions.add(edge); } }
        for (String id : snapshot.selection) { Step step = copy.get(id); if (step != null) selected.add(step); }
        if (snapshot.selectedTransition >= 0 && snapshot.selectedTransition < transitions.size)
            selectedTransition = transitions.get(snapshot.selectedTransition);
        validateWorkflow();
    }
    private static String safe(String value) { return value == null ? "" : value; }
    private static void requireNonNegativeFinite(float value, String name) {
        if (value < 0 || Float.isNaN(value) || Float.isInfinite(value))
            throw new IllegalArgumentException(name + " must be finite and non-negative");
    }
    private static Color typeColor(StepType type) {
        switch (type) {
            case START: return Color.valueOf("35A980");
            case DECISION: return Color.valueOf("D99828");
            case END: return Color.valueOf("D95C68");
            case SUBPROCESS: return Color.valueOf("607DCA");
            default: return Color.valueOf("7357E8");
        }
    }
    private Color stateColor(RunState state) {
        switch (state) {
            case READY: return ui.theme().warning;
            case RUNNING: return ui.theme().accent;
            case SUCCEEDED: return ui.theme().success;
            case FAILED: return ui.theme().danger;
            case SKIPPED: return ui.theme().subtle;
            default: return ui.theme().border;
        }
    }

    public interface StepListener { void changed(Array<Step> selection); }
    public interface WorkflowListener { void changed(UiWorkflow workflow); }

    public static final class Step {
        public final String id;
        public String title, description = "";
        public final StepType type;
        public float x, y, width = 188, height = 78;
        public RunState state = RunState.IDLE;
        private final GraphTextLayout.Cache titleFit = new GraphTextLayout.Cache(), detailFit = new GraphTextLayout.Cache();
        public Step(String id, String title, StepType type, float x, float y) {
            this.id = id; this.title = title == null ? "" : title; this.type = type == null ? StepType.TASK : type; this.x = x; this.y = y;
            if (this.type == StepType.DECISION) { width = 176; height = 96; }
            if (this.type == StepType.START || this.type == StepType.END) { width = 156; height = 60; }
        }
        public Rectangle bounds() { return new Rectangle(x, y, width, height); }
    }

    public static final class Transition {
        public final Step from, to;
        public String label;
        public boolean active;
        private final Rectangle labelBounds = new Rectangle();
        private final GraphTextLayout.Cache labelFit = new GraphTextLayout.Cache();
        private final EdgeLabelLayout.Cache labelLayout = new EdgeLabelLayout.Cache();
        Transition(Step from, Step to, String label) { this.from = from; this.to = to; this.label = label == null ? "" : label; }
        /** Last rendered chip in workflow-world coordinates; empty when omitted or offscreen. */
        public Rectangle getLabelBounds() { return new Rectangle(labelBounds); }
    }

    private static final class Snapshot {
        final List<StepState> steps = new ArrayList<StepState>();
        final List<TransitionState> transitions = new ArrayList<TransitionState>();
        final List<String> selection = new ArrayList<String>();
        final int selectedTransition;
        Snapshot(Array<Step> sourceSteps, Array<Transition> sourceEdges, Array<Step> sourceSelection, Transition selectedEdge) {
            for (Step step : sourceSteps) steps.add(new StepState(step));
            for (Transition edge : sourceEdges) transitions.add(new TransitionState(edge));
            for (Step step : sourceSelection) if (step != null) selection.add(step.id);
            selectedTransition = sourceEdges.indexOf(selectedEdge, true);
        }
        boolean same(Snapshot other) {
            if (steps.size() != other.steps.size() || transitions.size() != other.transitions.size() || !selection.equals(other.selection)
                || selectedTransition != other.selectedTransition) return false;
            for (int i = 0; i < steps.size(); i++) if (!steps.get(i).same(other.steps.get(i))) return false;
            for (int i = 0; i < transitions.size(); i++) if (!transitions.get(i).same(other.transitions.get(i))) return false;
            return true;
        }
    }
    private static final class StepState {
        final String id, title, description;
        final StepType type;
        final float x, y, width, height;
        final RunState state;
        StepState(Step step) { id = step.id; title = step.title; description = step.description; type = step.type; x = step.x; y = step.y; width = step.width; height = step.height; state = step.state; }
        boolean same(StepState other) { return id.equals(other.id) && title.equals(other.title) && description.equals(other.description) && type == other.type && x == other.x && y == other.y && width == other.width && height == other.height && state == other.state; }
        Step create() { Step step = new Step(id, title, type, x, y); step.description = description; step.width = width; step.height = height; step.state = state; return step; }
    }
    private static final class TransitionState {
        final String from, to, label; final boolean active;
        TransitionState(Transition edge) { from = edge.from.id; to = edge.to.id; label = edge.label; active = edge.active; }
        boolean same(TransitionState other) { return from.equals(other.from) && to.equals(other.to) && label.equals(other.label) && active == other.active; }
    }
}
