package com.lzt841.gdxui.graph;

import com.badlogic.gdx.Application;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiOverlays;
import com.lzt841.gdxui.widget.UiLabel;
import com.lzt841.gdxui.widget.UiTextField;
import java.util.function.BiConsumer;

/** Shared, native-input-compatible edit surface for graph labels and descriptions. */
public final class GraphEditSupport {
    private GraphEditSupport() { }

    /** A null detail omits the description field (for example when editing an edge label). */
    public static UiOverlays.Dialog edit(UiContext ui, String caption, String value, String detail,
                                         BiConsumer<String, String> commit) {
        Table content = new Table();
        content.defaults().growX().minWidth(0).space(8);
        UiTextField title = new UiTextField(ui, ui.tr("graph.title")).text(value);
        content.add(new UiLabel(ui, ui.tr("graph.title"))).left().row();
        content.add(title).row();
        UiTextField description = detail == null ? null : new UiTextField(ui, ui.tr("graph.description")).text(detail);
        if (description != null) {
            content.add(new UiLabel(ui, ui.tr("graph.description"))).left().padTop(8).row();
            content.add(description).row();
        }
        Runnable apply = () -> { if (commit != null) commit.accept(title.getText(), description == null ? "" : description.getText()); };
        UiOverlays.Dialog dialog = ui.overlays().dialog(caption, "", content, ui.tr("file.saveAction"), apply);
        Runnable submit = () -> { dialog.close(); apply.run(); };
        title.onSubmit(submit);
        if (description != null) description.onSubmit(submit);
        ui.stage().setKeyboardFocus(title);
        title.selectAll();
        if (Gdx.app != null && (Gdx.app.getType() == Application.ApplicationType.Android
            || Gdx.app.getType() == Application.ApplicationType.iOS)) {
            dialog.validate();
            title.requestNativeInput();
        }
        return dialog;
    }
}
