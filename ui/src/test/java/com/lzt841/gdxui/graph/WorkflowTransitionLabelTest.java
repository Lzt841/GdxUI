package com.lzt841.gdxui.graph;

import com.badlogic.gdx.math.Rectangle;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WorkflowTransitionLabelTest {
    @Test void decisionLabelsAvoidEachOtherAndAllStepsInsideViewport() {
        UiWorkflow.Step decision = step("decision", UiWorkflow.StepType.DECISION, 190, 92);
        UiWorkflow.Step yes = step("yes", UiWorkflow.StepType.TASK, 410, 150);
        UiWorkflow.Step no = step("no", UiWorkflow.StepType.TASK, 410, 25);
        float[] obstacles = boxes(decision, yes, no);
        EdgeLabelLayout.Placement accepted = place(new UiWorkflow.Transition(decision, yes, "valid"), obstacles, 3, 80, 28);
        assertNotNull(accepted);
        assertClear(accepted, 80, 28, obstacles, 3);
        int p = 12;
        obstacles[p] = accepted.centerX - 40; obstacles[p + 1] = accepted.centerY - 14;
        obstacles[p + 2] = 80; obstacles[p + 3] = 28;
        EdgeLabelLayout.Placement rejected = place(new UiWorkflow.Transition(decision, no, "invalid"), obstacles, 4, 90, 28);
        assertNotNull(rejected);
        assertClear(rejected, 90, 28, obstacles, 4);
        assertFalse(new Rectangle(accepted.centerX - 40, accepted.centerY - 14, 80, 28)
            .overlaps(new Rectangle(rejected.centerX - 45, rejected.centerY - 14, 90, 28)));
    }

    @Test void boundedWorkflowChipIsOmittedWhenViewportCannotContainIt() {
        UiWorkflow.Step first = step("first", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step last = step("last", UiWorkflow.StepType.TASK, 400, 0);
        assertNull(UiWorkflow.transitionLabelPlacement(new UiWorkflow.Transition(first, last, "label"),
            boxes(first, last), 2, 120, 28, 200, 0, 260, 100, 6));
    }

    @Test void reverseTransitionAvoidsUnrelatedStepAndStaysInBounds() {
        UiWorkflow.Step first = step("first", UiWorkflow.StepType.TASK, 530, 15);
        UiWorkflow.Step last = step("last", UiWorkflow.StepType.TASK, 0, 15);
        UiWorkflow.Step obstacle = step("obstacle", UiWorkflow.StepType.TASK, 270, 0);
        float[] obstacles = boxes(first, last, obstacle);
        EdgeLabelLayout.Placement result = place(new UiWorkflow.Transition(first, last, "retry"), obstacles, 3, 100, 28);
        assertNotNull(result);
        assertClear(result, 100, 28, obstacles, 3);
    }

    @Test void droppingPriorChipReservationRestoresDeterministicPreferredLocation() {
        UiWorkflow.Step first = step("first", UiWorkflow.StepType.TASK, 0, 0);
        UiWorkflow.Step last = step("last", UiWorkflow.StepType.TASK, 500, 0);
        UiWorkflow.Transition edge = new UiWorkflow.Transition(first, last, "next");
        float[] obstacles = boxes(first, last);
        EdgeLabelLayout.Placement original = place(edge, obstacles, 2, 80, 28);
        assertNotNull(original);
        obstacles[8] = original.centerX - 40; obstacles[9] = original.centerY - 14;
        obstacles[10] = 80; obstacles[11] = 28;
        EdgeLabelLayout.Placement shifted = place(edge, obstacles, 3, 80, 28);
        assertNotNull(shifted);
        assertTrue(Math.abs(original.centerX - shifted.centerX) > 1 || Math.abs(original.centerY - shifted.centerY) > 1);
        EdgeLabelLayout.Placement restored = place(edge, obstacles, 2, 80, 28);
        assertNotNull(restored);
        assertEquals(original.centerX, restored.centerX, .001f);
        assertEquals(original.centerY, restored.centerY, .001f);
    }

    private static UiWorkflow.Step step(String id, UiWorkflow.StepType type, float x, float y) {
        return new UiWorkflow.Step(id, id, type, x, y);
    }

    private static float[] boxes(UiWorkflow.Step... nodes) {
        float[] result = new float[(nodes.length + 1) * 4];
        for (int i = 0; i < nodes.length; i++) {
            UiWorkflow.Step node = nodes[i]; int p = i * 4;
            result[p] = node.x; result[p + 1] = node.y;
            result[p + 2] = node.width; result[p + 3] = node.height;
        }
        return result;
    }

    private static EdgeLabelLayout.Placement place(UiWorkflow.Transition edge, float[] obstacles, int count,
                                                  float width, float height) {
        return UiWorkflow.transitionLabelPlacement(edge, obstacles, count, width, height, -80, -100, 900, 360, 6);
    }

    private static void assertClear(EdgeLabelLayout.Placement result, float width, float height,
                                    float[] obstacles, int count) {
        assertTrue(result.centerX - width * .5f >= -80);
        assertTrue(result.centerX + width * .5f <= 900);
        assertTrue(result.centerY - height * .5f >= -100);
        assertTrue(result.centerY + height * .5f <= 360);
        for (int i = 0; i < count; i++) {
            int p = i * 4;
            assertFalse(EdgeLabelLayout.overlapsNode(result.centerX, result.centerY, width, height,
                obstacles[p], obstacles[p + 1], obstacles[p + 2], obstacles[p + 3], 6));
            if (result.detached) assertFalse(EdgeLabelLayout.crossesNode(result.anchorX, result.anchorY,
                result.leaderX, result.leaderY, obstacles[p], obstacles[p + 1], obstacles[p + 2], obstacles[p + 3]));
        }
    }
}
