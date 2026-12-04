package com.lzt841.gdxui.graph;

import com.badlogic.gdx.utils.Array;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/** Arranges flow rows using top edges, so mixed symbol heights never overlap. */
final class FlowLayout {
    private FlowLayout() { }

    /**
     * Assigns stable layers with a breadth-first walk. A longest-path relaxation
     * does not converge for cyclic graphs and can keep pushing nodes outward on
     * every pass. Shortest reachable depth keeps feedback edges local while
     * preserving the insertion order of disconnected components.
     */
    static <N, E> IdentityHashMap<N, Integer> depths(Iterable<N> nodes, Iterable<E> edges,
            Function<E, N> from, Function<E, N> to, Predicate<N> preferredSource) {
        IdentityHashMap<N, Integer> depth = new IdentityHashMap<N, Integer>();
        IdentityHashMap<N, ArrayList<N>> outgoing = new IdentityHashMap<N, ArrayList<N>>();
        IdentityHashMap<N, Boolean> incoming = new IdentityHashMap<N, Boolean>();
        ArrayList<N> ordered = new ArrayList<N>();
        for (N node : nodes) {
            ordered.add(node);
            depth.put(node, -1);
            outgoing.put(node, new ArrayList<N>());
        }
        for (E edge : edges) {
            N source = from.apply(edge), target = to.apply(edge);
            ArrayList<N> targets = outgoing.get(source);
            if (targets == null || !outgoing.containsKey(target)) continue;
            targets.add(target);
            incoming.put(target, Boolean.TRUE);
        }

        ArrayDeque<N> queue = new ArrayDeque<N>();
        for (N node : ordered) if (preferredSource != null && preferredSource.test(node)) {
            depth.put(node, 0);
            queue.addLast(node);
        }
        for (N node : ordered) if (!incoming.containsKey(node) && depth.get(node) < 0) {
            depth.put(node, 0);
            queue.addLast(node);
        }
        drain(queue, depth, outgoing);

        // A closed component has no natural root. Seed it in model order so
        // every node still receives a deterministic layer.
        for (N node : ordered) if (depth.get(node) < 0) {
            depth.put(node, 0);
            queue.addLast(node);
            drain(queue, depth, outgoing);
        }
        return depth;
    }

    private static <N> void drain(ArrayDeque<N> queue, Map<N, Integer> depth,
            IdentityHashMap<N, ArrayList<N>> outgoing) {
        while (!queue.isEmpty()) {
            N source = queue.removeFirst();
            int nextDepth = depth.get(source) + 1;
            for (N target : outgoing.get(source)) if (depth.get(target) < 0) {
                depth.put(target, nextDepth);
                queue.addLast(target);
            }
        }
    }

    static void vertical(Array<UiNodeGraph.Node> nodes, float gap) {
        float top = 0;
        for (UiNodeGraph.Node node : nodes) {
            node.x = -node.width * .5f;
            node.y = top - node.height;
            top = node.y - gap;
        }
    }

    static void rows(Array<Array<UiNodeGraph.Node>> rows, float gap) {
        float top = 0;
        for (Array<UiNodeGraph.Node> items : rows) {
            float totalWidth = Math.max(0, items.size - 1) * 36;
            float rowHeight = 0;
            for (UiNodeGraph.Node node : items) { totalWidth += node.width; rowHeight = Math.max(rowHeight, node.height); }
            float x = -totalWidth * .5f;
            for (UiNodeGraph.Node node : items) {
                node.x = x;
                node.y = top - node.height;
                x += node.width + 36;
            }
            top -= rowHeight + gap;
        }
    }
}
