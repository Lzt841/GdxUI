package com.lzt841.gdxui.widget;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.utils.Array;

/** A draw-scoped viewport in each structural group's own coordinates. */
final class UiViewportCuller {
    private final Array<Entry> entries = new Array<Entry>();
    private final Vector2 point = new Vector2();
    private int count;

    void begin(Actor content, Rectangle viewport) {
        if (content instanceof Group) visit((Group)content, viewport);
    }

    void end() {
        // Custom content may already own a culling area. Never retain our
        // temporary rectangles after drawing, detachment, or an exception.
        while (count > 0) {
            Entry entry = entries.get(--count);
            entry.group.setCullingArea(entry.previous);
            entry.group = null;
            entry.previous = null;
        }
    }

    int getGroupCount() { return count; }

    private void visit(Group group, Rectangle parentArea) {
        if (group instanceof Layout) ((Layout)group).validate();
        Entry entry;
        if (count == entries.size) { entry = new Entry(); entries.add(entry); }
        else entry = entries.get(count);
        count++;
        entry.group = group;
        entry.previous = group.getCullingArea();
        toLocalBounds(group, parentArea, entry.area);
        if (entry.previous != null) intersect(entry.area, entry.previous);

        // Scene2D's direct-child culling tests untransformed actor bounds. A
        // rotating/scaled child or an unbounded Group can paint outside those
        // bounds, so keep that level conservative and cull its descendants.
        boolean boundedChildren = true;
        for (int i = 0; i < group.getChildren().size; i++) {
            Actor child = group.getChildren().get(i);
            if (!child.isVisible()) continue;
            if (child.getRotation() != 0 || child.getScaleX() != 1 || child.getScaleY() != 1
                || child instanceof Group && (child.getWidth() <= 0 || child.getHeight() <= 0)) {
                boundedChildren = false;
                break;
            }
        }
        if (boundedChildren) group.setCullingArea(entry.area);
        // The nested pane intersects this inherited area with its own viewport.
        if (group instanceof UiScrollPane) return;
        for (int i = 0; i < group.getChildren().size; i++) {
            Actor child = group.getChildren().get(i);
            if (!(child instanceof Group) || !child.isVisible()) continue;
            if (boundedChildren && !overlaps(entry.area, child)) continue;
            visit((Group)child, entry.area);
        }
    }

    private void toLocalBounds(Actor actor, Rectangle source, Rectangle target) {
        // Tables and UI structural groups normally disable transforms. Avoid
        // converting all four corners for a plain translation on every frame.
        if (actor instanceof Group && !((Group)actor).isTransform()
            || actor.getRotation() == 0 && actor.getScaleX() == 1 && actor.getScaleY() == 1) {
            target.set(source.x - actor.getX(), source.y - actor.getY(), source.width, source.height);
            return;
        }
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int corner = 0; corner < 4; corner++) {
            point.set(source.x + ((corner & 1) == 0 ? 0 : source.width),
                source.y + ((corner & 2) == 0 ? 0 : source.height));
            if (actor instanceof Group && !((Group)actor).isTransform()) point.sub(actor.getX(), actor.getY());
            else actor.parentToLocalCoordinates(point);
            minX = Math.min(minX, point.x); maxX = Math.max(maxX, point.x);
            minY = Math.min(minY, point.y); maxY = Math.max(maxY, point.y);
        }
        target.set(minX, minY, Math.max(0, maxX - minX), Math.max(0, maxY - minY));
    }

    static void intersect(Rectangle target, Rectangle limit) {
        float x = Math.max(target.x, limit.x), y = Math.max(target.y, limit.y);
        float right = Math.min(target.x + target.width, limit.x + limit.width);
        float top = Math.min(target.y + target.height, limit.y + limit.height);
        target.set(x, y, Math.max(0, right - x), Math.max(0, top - y));
    }

    private static boolean overlaps(Rectangle area, Actor actor) {
        return actor.getX() <= area.x + area.width && actor.getY() <= area.y + area.height
            && actor.getX() + actor.getWidth() >= area.x && actor.getY() + actor.getHeight() >= area.y;
    }

    private static final class Entry {
        Group group;
        Rectangle previous;
        final Rectangle area = new Rectangle();
    }
}
