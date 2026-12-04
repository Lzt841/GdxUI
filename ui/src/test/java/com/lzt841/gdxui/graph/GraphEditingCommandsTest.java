package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Rectangle;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiLocalization;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises editor commands without constructing GL resources or native dialogs. */
class GraphEditingCommandsTest {
    @Test void workflowDoubleClickAndF2OpenTheStepEditorWithoutMovingTheNode() {
        Workflow editor = new Workflow(context());
        UiWorkflow.Step node = editor.addStep("task", "Task", UiWorkflow.StepType.TASK, 3, 7);
        tap(editor, 45, 30); tap(editor, 45, 30);
        assertEquals(1, editor.nodeEdits);
        assertEquals("task", editor.editedId);
        assertEquals(3, node.x, .001f);
        assertTrue(editor.key(Input.Keys.F2));
        assertEquals(2, editor.nodeEdits);
    }

    @Test void workflowBlankDoubleClickCreatesASelectedEditableTask() {
        Workflow editor = new Workflow(context());
        tap(editor, 330, 210); tap(editor, 330, 210);
        assertEquals(1, editor.getSteps().size);
        assertEquals(UiWorkflow.StepType.TASK, editor.getSelectedStep().type);
        assertEquals(editor.getSelectedStep().id, editor.editedId);
        assertEquals(336, editor.getSelectedStep().x, .001f);
        assertEquals(208, editor.getSelectedStep().y, .001f);
    }

    @Test void workflowTransitionsCanBeSelectedEditedDeletedAndRestored() {
        Workflow editor = new Workflow(context());
        UiWorkflow.Step source = editor.addStep("source", "Source", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step target = editor.addStep("target", "Target", UiWorkflow.StepType.TASK, 400, 0);
        UiWorkflow.Transition edge = editor.connect(source, target, "route");
        assertEquals(0, UiWorkflow.distanceToTransition(edge, 294, 39), .001f);
        tap(editor, 294, 39);
        assertSame(edge, editor.getSelectedTransition());
        assertTrue(editor.key(Input.Keys.F2));
        assertEquals(1, editor.edgeEdits);
        assertTrue(editor.key(Input.Keys.FORWARD_DEL));
        assertEquals(0, editor.getTransitions().size);
        assertTrue(editor.undo());
        assertEquals("route", editor.getSelectedTransition().label);
        assertEquals(1, editor.getTransitions().size);
    }

    @Test void workflowSupportsExplicitTwoTapConnectionsAndGroupSnapPreservesSpacing() {
        Workflow editor = new Workflow(context());
        UiWorkflow.Step source = editor.addStep("source", "Source", UiWorkflow.StepType.TASK, 3, 7);
        UiWorkflow.Step target = editor.addStep("target", "Target", UiWorkflow.StepType.TASK, 253, 57);
        editor.selectStep(source);
        assertTrue(editor.connectSelection());
        tap(editor, target.x + 40, target.y + 25);
        assertEquals(1, editor.getTransitions().size);
        assertSame(target, editor.getTransitions().first().to);

        editor.selectAll();
        editor.down(43, 32); editor.drag(62, 50); editor.up(62, 50);
        assertEquals(250, target.x - source.x, .001f);
        assertEquals(50, target.y - source.y, .001f);
        assertEquals(0, source.x % 16, .001f);
        assertEquals(0, source.y % 16, .001f);
    }

    @Test void workflowClipboardSurvivesDeletingItsOriginalNodes() {
        Workflow editor = new Workflow(context());
        UiWorkflow.Step source = editor.addStep("source", "Original", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step target = editor.addStep("target", "Target", UiWorkflow.StepType.END, 400, 0);
        editor.connect(source, target, "route");
        editor.selectAll(); editor.copySelection();
        editor.editStep(source, "Changed after copy", "");
        editor.removeSelection(); editor.pasteSelection();
        assertEquals(2, editor.getSteps().size);
        assertEquals("Original", editor.getSteps().first().title);
        assertEquals(1, editor.getTransitions().size);
        assertEquals("route", editor.getTransitions().first().label);
    }

    @Test void mindMapTabAndEnterCreateAndImmediatelyEditNodesInSiblingOrder() {
        MindMap editor = new MindMap(context());
        UiMindMap.MindNode root = editor.addRoot("root", "Root");
        editor.selectNode(root);
        assertTrue(editor.capturesTab(false));
        assertFalse(editor.capturesTab(true));
        assertTrue(editor.key(Input.Keys.TAB));
        UiMindMap.MindNode child = editor.getSelectedNode();
        assertSame(root, child.parent);
        assertEquals(child.id, editor.editedId);
        UiMindMap.MindNode tail = editor.addChild(root, "tail", "Tail");
        editor.selectNode(child);
        assertTrue(editor.key(Input.Keys.ENTER));
        UiMindMap.MindNode sibling = editor.getSelectedNode();
        assertSame(root, sibling.parent);
        assertSame(sibling, root.getChildren().get(1));
        assertSame(tail, root.getChildren().get(2));
        assertEquals(sibling.id, editor.editedId);
        assertEquals(2, editor.edits);
        assertTrue(editor.key(Input.Keys.F2));
        assertEquals(3, editor.edits);
    }

    @Test void mindMapDraggingABranchMovesEachDescendantOnceAndUndoRestoresIt() {
        MindMap editor = new MindMap(context()); editor.snap(false);
        UiMindMap.MindNode root = editor.addRoot("root", "Root");
        UiMindMap.MindNode child = editor.addChild(root, "child", "Child");
        UiMindMap.MindNode leaf = editor.addChild(child, "leaf", "Leaf");
        root.x = 0; root.y = 0; child.x = 300; child.y = 0; leaf.x = 600; leaf.y = 0;
        editor.selectAllVisible();
        editor.down(40, 25); editor.drag(60, 35); editor.up(60, 35);
        assertEquals(20, root.x, .001f);
        assertEquals(320, child.x, .001f);
        assertEquals(620, leaf.x, .001f);
        assertTrue(editor.undo());
        assertEquals(0, editor.find("root").x, .001f);
        assertEquals(300, editor.find("child").x, .001f);
        assertEquals(600, editor.find("leaf").x, .001f);
    }

    @Test void mindMapDuplicateCreatesASiblingAndCollapseKeepsSelectionVisible() {
        MindMap editor = new MindMap(context());
        UiMindMap.MindNode root = editor.addRoot("root", "Root");
        UiMindMap.MindNode child = editor.addChild(root, "child", "Child");
        editor.addChild(child, "leaf", "Leaf");
        editor.selectNode(child); editor.duplicateSelection();
        UiMindMap.MindNode copy = editor.getSelectedNode();
        assertSame(root, copy.parent);
        assertEquals(1, copy.getChildren().size);
        assertSame(copy, root.getChildren().get(1));
        editor.setCollapsed(root, true);
        assertSame(root, editor.getSelectedNode());
        assertTrue(editor.undo());
        assertEquals(copy.id, editor.getSelectedNode().id);
    }

    @Test void symbolTextBoundsStayInsideDiamondAndAwayFromFoldTargets() {
        UiWorkflow.Step decision = new UiWorkflow.Step("decision", "Title", UiWorkflow.StepType.DECISION, 20, 30);
        Rectangle box = UiWorkflow.stepTextBounds(decision);
        float cornerX = Math.abs((box.x - decision.x - decision.width * .5f) / (decision.width * .5f));
        float cornerY = Math.abs((box.y - decision.y - decision.height * .5f) / (decision.height * .5f));
        assertTrue(cornerX + cornerY < 1);
        MindMap map = new MindMap(context());
        UiMindMap.MindNode root = map.addRoot("root", "Root");
        map.addChild(root, "child", "Child");
        Rectangle text = UiMindMap.nodeTextBounds(root);
        assertTrue(text.x + text.width <= root.x + root.width - 30);
    }

    @Test void workflowLabelsAvoidEveryNodeIncludingUnrelatedObstacles() {
        Workflow editor = new Workflow(context());
        UiWorkflow.Step source = editor.addStep("a", "A", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step target = editor.addStep("b", "B", UiWorkflow.StepType.TASK, 600, 0);
        editor.addStep("obstacle", "Obstacle", UiWorkflow.StepType.TASK, 280, 0);
        UiWorkflow.Transition edge = editor.connect(source, target, "Long label");
        EdgeLabelLayout.Placement placement = UiWorkflow.transitionLabelPlacement(edge, editor.getSteps(), 180, 30);
        for (UiWorkflow.Step node : editor.getSteps()) assertFalse(EdgeLabelLayout.overlapsNode(
            placement.centerX, placement.centerY, 180, 30, node.x, node.y, node.width, node.height, 7));
    }

    private static void tap(Workflow editor, float x, float y) { editor.down(x, y); editor.up(x, y); }
    private static final class Workflow extends UiWorkflow {
        int nodeEdits, edgeEdits; String editedId;
        Workflow(UiContext context) { super(context); }
        @Override protected void requestStepEditor(Step step) { nodeEdits++; editedId = step.id; }
        @Override protected void requestTransitionEditor(Transition edge) { edgeEdits++; }
        boolean key(int key) { return handleKey(key); }
        void down(float x, float y) { onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
    }
    private static final class MindMap extends UiMindMap {
        int edits; String editedId;
        MindMap(UiContext context) { super(context); }
        @Override protected void requestNodeEditor(MindNode node) { edits++; editedId = node.id; }
        boolean key(int key) { return handleKey(key); }
        void down(float x, float y) { onCanvasPointerDown(x, y, 0, Input.Buttons.LEFT); }
        void drag(float x, float y) { onCanvasPointerDragged(x, y, 0); }
        void up(float x, float y) { onCanvasPointerUp(x, y, 0, Input.Buttons.LEFT); }
    }
    private static UiContext context() {
        try {
            Class<?> type = Class.forName("sun.misc.Unsafe");
            Field instance = type.getDeclaredField("theUnsafe"); instance.setAccessible(true);
            UiContext context = (UiContext)type.getMethod("allocateInstance", Class.class).invoke(instance.get(null), UiContext.class);
            Field localization = UiContext.class.getDeclaredField("localization"); localization.setAccessible(true);
            localization.set(context, new UiLocalization());
            return context;
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
}
