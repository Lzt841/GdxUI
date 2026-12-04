package com.lzt841.gdxui.graph;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.utils.Array;
import com.lzt841.gdxui.UiContext;

/**
 * Higher-level graph editor facade for applications that need a reusable
 * diagram editor surface. It keeps the low-level node graph model available
 * while adding read-only mode, selection commands and change notifications.
 */
public class UiGraphEditor extends UiNodeGraph {
    private boolean readOnly;
    private GraphListener graphListener;

    public UiGraphEditor(UiContext ui) {
        super(ui);
        setName("ui-graph-editor");
    }

    public boolean isReadOnly() { return readOnly; }
    public UiGraphEditor readOnly(boolean value) {
        if (readOnly == value) return this;
        if (value && !readOnly) { onCanvasGestureCancelled(); connectMode(false); }
        readOnly = value; viewportChanged(); return this;
    }
    public UiGraphEditor onGraphChanged(GraphListener listener) { graphListener = listener; return this; }
    @Override public UiGraphEditor connectMode(boolean enabled) { super.connectMode(enabled); return this; }
    @Override public UiGraphEditor snap(boolean enabled) { super.snap(enabled); return this; }
    @Override public UiGraphEditor snapSize(float value) { super.snapSize(value); return this; }
    @Override public UiGraphEditor frameSelectionMode(boolean enabled) { super.frameSelectionMode(enabled); return this; }

    @Override protected void graphChanged() { changed(); }

    /** Connects the first two selected nodes in selection order. */
    public Edge connectSelection(String label) {
        if (readOnly) return null;
        Array<Node> selected = getSelection();
        if (selected.size < 2) return null;
        return connect(selected.get(0), selected.get(1), label);
    }

    /** Moves the viewport to show selected nodes or the complete selected connection route. */
    @Override public void fitSelection() { super.fitSelection(); }

    /** Applies a consistent editor palette to a node and returns it for chaining. */
    public Node style(Node node, Color accent, Shape shape) {
        if (node == null) return null;
        if (getNodes().contains(node, true)) {
            recordGraphMutation(() -> node.color(accent).shape(shape));
        } else {
            // Keep the convenience API useful for nodes being configured before
            // insertion; detached nodes cannot participate in graph history.
            node.color(accent).shape(shape);
        }
        return node;
    }

    @Override protected boolean isEditingEnabled() { return !readOnly; }

    private void changed() { if (graphListener != null) graphListener.changed(this); }

    public interface GraphListener { void changed(UiGraphEditor editor); }
}
