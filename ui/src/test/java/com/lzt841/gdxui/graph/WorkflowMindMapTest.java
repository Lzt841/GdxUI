package com.lzt841.gdxui.graph;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorkflowMindMapTest {
    @Test void workflowRunsValidatedRoutesAndRestoresSelectionWithLayoutUndo() {
        UiContext context = testContext();
        UiWorkflow workflow = new UiWorkflow(context);
        UiWorkflow.Step start = workflow.addStep("start", "Start", UiWorkflow.StepType.START, 20, 320);
        UiWorkflow.Step task = workflow.addStep("task", "Task", UiWorkflow.StepType.TASK, 420, 80);
        UiWorkflow.Step end = workflow.addStep("end", "End", UiWorkflow.StepType.END, 760, 320);
        workflow.connect(start, task, "");
        workflow.connect(task, end, "");

        assertTrue(workflow.validateWorkflow().isEmpty());
        assertTrue(workflow.startRun());
        Array<UiWorkflow.Step> activated = workflow.complete(start, "");
        assertEquals(1, activated.size);
        assertEquals(UiWorkflow.RunState.RUNNING, task.state);
        activated = workflow.complete(task, "");
        assertEquals(1, activated.size);
        assertEquals(UiWorkflow.RunState.RUNNING, end.state);

        workflow.resetRun();
        workflow.selectAll();
        float originalTaskX = task.x;
        workflow.arrange();
        assertEquals(3, workflow.getSelection().size);
        assertTrue(workflow.undo());
        assertEquals(originalTaskX, workflow.findStep("task").x, .001f);
        assertEquals(3, workflow.getSelection().size);
    }

    @Test void mindMapUndoRestoresLayoutSelectionAndCollapsedBranches() {
        UiContext context = testContext();
        UiMindMap map = new UiMindMap(context);
        UiMindMap.MindNode root = map.addRoot("root", "Root");
        UiMindMap.MindNode child = map.addChild(root, "child", "Child");
        map.addChild(child, "leaf", "Leaf");
        map.fitToContent();
        map.setSize(640, 480);
        map.layout();
        assertTrue(map.getZoom() > 0 && map.getZoom() <= 1);
        map.selectAllVisible();
        map.arrange(UiMindMap.Layout.TOP_TO_BOTTOM);
        assertEquals(UiMindMap.Layout.TOP_TO_BOTTOM, map.getLayout());
        assertEquals(3, map.getSelection().size);
        assertTrue(map.undo());
        assertEquals(UiMindMap.Layout.LEFT_TO_RIGHT, map.getLayout());
        assertEquals(3, map.getSelection().size);

        assertEquals(3, map.getVisibleNodes().size);
        child = map.find("child");
        map.toggleCollapsed(child);
        assertEquals(2, map.getVisibleNodes().size);
        assertTrue(map.undo());
        assertFalse(map.find("child").collapsed);
        assertEquals(3, map.getVisibleNodes().size);
    }

    @Test void graphEditorChangeListenerSeesMutationsAndHistory() {
        UiGraphEditor editor = new UiGraphEditor(testContext());
        final int[] changes = {0};
        editor.onGraphChanged(value -> changes[0]++);
        UiNodeGraph.Node first = editor.addNode("first", "First", 0, 0);
        UiNodeGraph.Node second = editor.addNode("second", "Second", 220, 0);
        editor.connect(first, second, "next");
        assertEquals(3, changes[0]);
        assertTrue(editor.undo());
        assertEquals(4, changes[0]);
        assertTrue(editor.redo());
        assertEquals(5, changes[0]);
    }

    @Test void graphEditorStyleIsUndoableAndNotifiesListeners() {
        UiGraphEditor editor = new UiGraphEditor(testContext());
        final int[] changes = {0};
        editor.onGraphChanged(value -> changes[0]++);
        UiNodeGraph.Node node = editor.addNode("styled", "Styled", 0, 0);
        editor.style(node, Color.CYAN, UiNodeGraph.Shape.DECISION);
        assertEquals(UiNodeGraph.Shape.DECISION, node.shape);
        assertEquals(2, changes[0]);
        assertTrue(editor.undo());
        assertEquals(UiNodeGraph.Shape.CARD, editor.getNodes().first().shape);
        assertEquals(3, changes[0]);
    }

    @Test void workflowAndMindMapExposeModelChangeHooksForCustomPersistence() {
        UiWorkflow workflow = new UiWorkflow(testContext());
        final int[] workflowChanges = {0};
        workflow.onWorkflowChanged(value -> workflowChanges[0]++);
        workflow.addStep("start", "Start", UiWorkflow.StepType.START, 0, 0);
        workflow.addStep("end", "End", UiWorkflow.StepType.END, 220, 0);
        assertEquals(2, workflowChanges[0]);
        assertTrue(workflow.undo());
        assertEquals(3, workflowChanges[0]);

        UiMindMap map = new UiMindMap(testContext());
        final int[] mapChanges = {0};
        map.onMapChanged(value -> mapChanges[0]++);
        UiMindMap.MindNode root = map.addRoot("root", "Root");
        map.addChild(root, "child", "Child");
        assertEquals(2, mapChanges[0]);
        assertTrue(map.undo());
        assertEquals(3, mapChanges[0]);
    }

    @Test void decisionExecutionActivatesOnlyTheMatchingRoute() {
        UiWorkflow workflow = new UiWorkflow(testContext());
        UiWorkflow.Step start = workflow.addStep("start", "Start", UiWorkflow.StepType.START, 0, 0);
        UiWorkflow.Step decision = workflow.addStep("decision", "Choose", UiWorkflow.StepType.DECISION, 180, 0);
        UiWorkflow.Step yes = workflow.addStep("yes", "Yes", UiWorkflow.StepType.END, 420, 100);
        UiWorkflow.Step no = workflow.addStep("no", "No", UiWorkflow.StepType.END, 420, -100);
        workflow.connect(start, decision, "");
        workflow.connect(decision, yes, "yes");
        workflow.connect(decision, no, "no");
        assertTrue(workflow.startRun());
        workflow.complete(start, "");
        Array<UiWorkflow.Step> activated = workflow.complete(decision, "yes");
        assertEquals(1, activated.size);
        assertEquals("yes", activated.first().id);
        assertEquals(UiWorkflow.RunState.READY, no.state);
    }

    @Test void cyclicWorkflowLayoutDoesNotKeepPushingItsFeedbackRouteOutward() {
        UiWorkflow workflow = new UiWorkflow(testContext());
        UiWorkflow.Step start = workflow.addStep("start", "Start", UiWorkflow.StepType.START, 0, 0);
        UiWorkflow.Step loopA = workflow.addStep("loop-a", "Loop A", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step loopB = workflow.addStep("loop-b", "Loop B", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step branch = workflow.addStep("branch", "Branch", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step next = workflow.addStep("next", "Next", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step later = workflow.addStep("later", "Later", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step finalStep = workflow.addStep("finish", "Finish", UiWorkflow.StepType.END, 0, 0);
        workflow.connect(start, loopA, "");
        workflow.connect(loopA, loopB, "");
        workflow.connect(loopA, branch, "");
        workflow.connect(branch, next, "");
        workflow.connect(next, later, "");
        workflow.connect(later, finalStep, "");
        workflow.connect(loopB, loopA, "retry");

        workflow.arrange();

        assertEquals(0f, start.x, .001f);
        assertEquals(start.width + workflow.getLayerGap(), loopA.x, .001f);
        assertTrue(finalStep.x < 8 * (finalStep.width + workflow.getLayerGap()));
    }

    @Test void workflowFitRequestedBeforeLayoutIsAppliedAfterItsViewportGetsSize() {
        UiWorkflow workflow = new UiWorkflow(testContext());
        workflow.addStep("start", "Start", UiWorkflow.StepType.START, 0, 0);
        workflow.fitToContent();
        assertEquals(1f, workflow.getZoom(), .001f);

        workflow.setSize(400, 300);
        workflow.act(0);

        assertEquals(2f, workflow.getZoom(), .001f);
    }

    @Test void mindMapLayoutSpacingAndNodeGeometryAreCustomizable() {
        UiMindMap map = new UiMindMap(testContext());
        UiMindMap.MindNode root = map.addRoot("root", "Root");
        map.addChild(root, "child", "Child");
        map.layoutSpacing(90, 22, 44).nodeSize(240, 190, 76);
        UiMindMap.MindNode child = map.find("child");
        assertEquals(240, root.width, .001f);
        assertEquals(190, child.width, .001f);
        assertEquals(76, child.height, .001f);
        assertEquals(330, child.x, .001f);
    }

    private static UiContext testContext() {
        try {
            Class<?> unsafeClass = Class.forName("sun.misc.Unsafe");
            Field field = unsafeClass.getDeclaredField("theUnsafe");
            field.setAccessible(true);
            Object unsafe = field.get(null);
            return (UiContext) unsafeClass.getMethod("allocateInstance", Class.class)
                .invoke(unsafe, UiContext.class);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Unable to allocate a headless UiContext", exception);
        }
    }
}
