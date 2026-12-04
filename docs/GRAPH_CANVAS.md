# Canvas, node graphs and flowcharts

The `ui` module includes an immediate-mode `UiCanvas`, `UiNodeGraph` / `UiGraphEditor`, flowcharts, workflows, and mind maps. They use the GdxUI theme and render through the shared batch renderer.

```java
UiNodeGraph graph = new UiNodeGraph(ui);
UiNodeGraph.Node input = graph.addNode("input", "Input", "Receive events", 0, 100);
UiNodeGraph.Node filter = graph.addNode("filter", "Filter", "Keep matching items", 250, 100);
UiNodeGraph.Node output = graph.addNode("output", "Output", "Publish result", 500, 100);
graph.connect(input, filter, "events");
graph.connect(filter, output, "matches");
graph.fitToContent();
stage.addActor(graph);
```

`UiNodeGraph` supports card nodes, labeled edges, node selection callbacks, dragging, viewport framing, multi-selection, frame selection, alignment/distribution helpers, copy/paste, and an optional click-to-connect mode. Its default editing loop is:

- Drag a node body to move it; drag the bottom-right handle of a singly selected node to resize it.
- Drag one of the four connection ports onto another node or port. Explicit `Edge.fromPort` / `toPort` anchors survive copy/paste and undo/redo; `Port.AUTO` retains automatic direction-aware routing.
- Click a connection curve to select it. Double-click a node or connection, or press F2 / Enter, to edit its title / description or connection label. The shared edit dialog uses `UiTextField`, including the platform text-input bridge.
- A selected connection exposes two Bézier control handles and a midpoint handle. Drag a control to shape that end, or drag the midpoint to move the curve while both endpoint ports stay anchored. The context menu and gallery toolbar reset the path. A complete drag or reset is one undoable edit; a cancelled gesture, second finger, read-only switch or undo during a drag restores its starting path.
- On desktop, drag empty space to box-select. Hold Space or use the middle mouse button to pan, including when the drag starts over a node. Ctrl/Cmd+wheel zooms around the pointer; ordinary wheel events remain available to enclosing scroll panes.
- On touch devices, empty-space drags pan and two fingers pan / pinch. Long-press opens the same commands as desktop right-click. The menu includes an explicit box-selection toggle, so selection and navigation do not compete for the same drag.
- Use Insert or the context menu to create a node; Delete removes the selected nodes or connection. Ctrl/Cmd+C/V/D supports copy/paste/duplicate; Ctrl/Cmd+Z and Ctrl/Cmd+Shift+Z (or Ctrl/Cmd+Y) undo and redo complete edits.

`select(node)`, `selectEdge(edge)`, `editNode(...)`, `editEdge(...)`, `removeEdge(...)`, `addNodeAt(...)`, `canUndo()` and `canRedo()` let an application toolbar or inspector use the same model and history as pointer commands. Supply `onEditRequested(EditListener)` to replace the default dialog with a custom inspector. Subclass `createNodeAt(...)` to customize user-created node types. Node IDs must be unique and non-empty; connections reject nodes belonging to another graph. `UiGraphEditor.readOnly(true)` disables interactive mutation while retaining selection, copying and viewport navigation. Programmatic model APIs remain available for loading or synchronizing data.

`UiFlowChart` adds `START_END`, `PROCESS`, `DECISION`, and `INPUT_OUTPUT` symbols and a vertical auto-layout helper:

```java
UiFlowChart flow = new UiFlowChart(ui);
UiNodeGraph.Node start = flow.addStep("start", "Start", UiFlowChart.Kind.START_END);
UiNodeGraph.Node check = flow.addStep("check", "Valid input?", UiFlowChart.Kind.DECISION);
UiNodeGraph.Node save = flow.addStep("save", "Save result", UiFlowChart.Kind.PROCESS);
flow.connectSteps(start, check, "");
flow.connectSteps(check, save, "yes");
```

`UiFlowChart` layout commands are undoable. `arrangeVertical()` is useful for a simple linear flow; `arrangeFlow()` preserves branch rows. Adding a step or edge creates one history entry even when automatic layout is enabled. A `null` step kind defaults to `PROCESS`, and invalid spacing values (`NaN`, infinity or negative values) are rejected.

`UiWorkflow` is the editable process surface for applications that need execution state in addition to diagram editing. It provides `START`, `TASK`, `DECISION`, `END` and `SUBPROCESS` steps, transition labels, validation, run-state feedback, multi-selection, region selection, grid snapping, keyboard nudging, duplicate/copy/paste, port-to-port connection previews and undo/redo. `startRun()` validates the graph before activating the start step; `complete(step, outcome)` activates matching downstream routes. Workflow edits and selection are preserved when a second touch takes over a drag as a pinch gesture.

Workflow condition labels avoid step bounds and previously placed condition chips inside the visible canvas. A displaced chip has a leader back to its own transition; clicking it selects that transition for F2/Enter editing. `Transition.getLabelBounds()` returns a defensive copy of the last rendered world-space chip bounds. When the viewport has no safe placement the bounds are empty and the condition remains in the model/editor. This is bounded label placement, not automatic obstacle routing of transition curves.

`UiMindMap` stores the complete tree even when branches are folded. It supports arbitrary-depth children, sibling/child insertion, collapse/expand, hidden-descendant counts, branch copy/paste, multi-selection, region selection, grid snapping, left-to-right or top-to-bottom layout, fit-to-content, keyboard insertion (`Tab` for child and `Enter` for sibling) and undo/redo. Fold buttons have a touch-sized hit target and a cancelled pinch restores both node positions and selection.

Mind-map branch dragging edits structure as well as position. Drop in a topic's center to adopt the dragged branch as a child; drop at an edge to insert before/after that topic. In a left-to-right map the top/bottom edges control order; in a top-to-bottom map the left/right edges do. The live target border or insertion line describes the proposed operation. Dropping on empty space retains free positioning. Self/descendant targets are rejected, and selecting an ancestor and its descendants moves each subtree once. Multi-selection preserves tree order; one drag plus structural change is one history entry. `Alt+Left/Right` promotes/indents and `Alt+Up/Down` reorders. The context menu and gallery tools expose the same commands without a keyboard.

`reparent(branch, parent, index)`, `moveBranch(branch, target, DropPosition)`, `moveSelection(...)`, `promoteSelection()`, `indentSelection()`, `moveSelectionEarlier/Later()` and `makeSelectionRoots()` expose these commands to inspectors and toolbars. The insertion index for `reparent` is evaluated after removal from the old sibling array. `branchDragEnabled`, `autoLayoutBranchMoves`, `branchDragThreshold` and `dropZoneFraction` configure the gesture. Automatic layout after structural edits defaults to enabled. A `branchMovePolicy` can reject domain-specific moves during preview and again at release; it must be free of side effects. `onBranchMoved` receives committed old/new parent/index information, while `onMapChanged` remains the general persistence notification, including undo/redo. `getDropPreview()` exposes the current proposal for custom UI. Use these APIs rather than directly assigning `MindNode.parent` or changing child arrays.

Connection path offsets can be saved through the edge's four control-offset getters and restored with `setEdgePathOffsets(edge, sourceDx, sourceDy, targetDx, targetDy)`. `getEdgeCurve(edge, float[8])` returns the exact cubic used for drawing and hit testing. `moveEdgeHandle`, `offsetEdgePath`, `resetEdgePath` and `resetSelectedEdgePath` share history and read-only checks. Subclasses can override `routeEdge`, `drawEdgeHandles` and `hitEdgeHandle`. Paths and offsets survive copy/paste, undo/redo and framing. This is a single cubic path editor; multiple orthogonal waypoints, endpoint reconnection and automatic obstacle avoidance remain separate work.

Canvas settings and diagram renderers are extensible. `UiCanvas.gridStep(...)`, `gridColor(...)`, `gridOpacity(...)`, `zoomRange(...)` and `wheelZoomRequiresModifier(...)` customize navigation and the background. Subclass a graph control to override its protected `drawNode`, `drawEdge`, `drawStep`, `drawTransition`, `drawPort` or `drawContent` hooks; workflow hit testing and port hit targets are protected as well, so a custom visual shape can keep matching pointer behavior. `UiWorkflow.layoutSpacing(layerGap, siblingGap)` changes automatic layout spacing. `UiMindMap.layoutSpacing(depthGap, siblingGap, rootGap)` and `nodeSize(rootWidth, childWidth, height)` configure its tree layout. The spacing setters create an undoable layout edit when the diagram contains content. `onGraphChanged`, `onWorkflowChanged` and `onMapChanged` provide persistence/extension notifications; workflow notifications also include run-state transitions, while selection and viewport-only changes do not.

For example, a product-specific mind map can retain the stock editing and selection model while replacing only the visual node treatment:

```java
UiMindMap map = new UiMindMap(ui) {
    @Override protected void drawNode(CanvasGraphics g, MindNode node, float alpha) {
        // Draw a custom card in world coordinates; input and tree editing stay shared.
        g.roundRect(node.x, node.y, node.width, node.height, 14, ui.theme().surface, alpha);
        g.textMedium(node.title, node.x + 18, node.y + node.height * .58f, 13, ui.theme().text, alpha);
    }
};
map.layoutSpacing(300, 26, 72).nodeSize(240, 200, 76);
map.onMapChanged(changed -> saveMindMap(changed.getRoots()));
```

All graph controls expose model coordinates in their public node objects. Call `fitToContent()` after the control has a non-zero size; `UiMindMap` defers this request until its first layout pass when necessary. The controls provide configurable layouts, subclass rendering/input hooks, model-change callbacks, editing history and mouse/touch gestures. They remain a foundation for application-specific editors rather than a full diagramming suite with arbitrary typed ports, constraint solvers, concurrent collaboration, or a complete workflow persistence/execution engine; those domain policies can be layered through the model APIs and hooks.

`UiCanvas` is the base for application-specific drawing surfaces. Override `drawContent` and use `CanvasGraphics` primitives in world coordinates. Override the pointer callbacks to consume gestures for selection, drawing, or object manipulation; when a callback leaves a pointer-down unhandled, the canvas pans that gesture.

The canvas targets the libGDX `Batch` path and caps grid-line counts for large views. GPU-backed rendering needs a live libGDX graphics context, so widget appearance and pointer behavior should also be exercised in the target backend and device before shipping.

`UiCanvas.cancelGesture()` cancels the current navigation/edit gesture and releases its pointer focus. Hiding, removing or disabling hit testing on a canvas invokes the same path; a hidden/disabled ancestor is checked during `act`. Graph subclasses receive `onCanvasGestureCancelled()`, restoring their in-progress transaction snapshot. A canceled node drag does not leave a partial model mutation or a history entry. Applications can call this method before replacing a canvas document or switching tools. `tools/component-lifecycle-qa.gradle` checks hide/remove/ancestor-hide cancellation, stale input events and subsequent undo/redo with real Stage dispatch.

`gradlew -I tools/graph-editing-qa.gradle :lwjgl3:graphEditingQa` runs real Scene2D input assertions and captures light / dark framebuffer images at desktop and phone dimensions in `build/visual-qa/editing/`. The fixture exercises actual node and connection editors, editing history, port drag, resizing, box selection, navigation, workflow editing, mind-map child insertion and touch long-press menus. Touch-mode dispatch is simulated in the LWJGL fixture; native Android / iOS keyboard and gesture behavior still needs device validation.
