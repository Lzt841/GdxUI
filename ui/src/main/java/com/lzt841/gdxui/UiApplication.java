package com.lzt841.gdxui;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.InputProcessor;
import com.badlogic.gdx.utils.ScreenUtils;

/** Lifecycle template: subclasses only build their content and register application actions. */
public abstract class UiApplication extends ApplicationAdapter {
    protected UiContext ui;
    protected UiStage stage;
    private InputProcessor previousInput;

    @Override public final void create() {
        ui = createContext();
        stage = new UiStage(ui);
        previousInput = Gdx.input.getInputProcessor();
        Gdx.input.setInputProcessor(previousInput == null ? stage : new InputMultiplexer(stage, previousInput));
        build(ui, stage);
        resize(Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
    }

    protected UiContext createContext() { return new UiContext(); }
    protected abstract void build(UiContext context, UiStage stage);

    @Override public void render() {
        // Incremental CJK pages are created/uploaded only on the render/GL thread.
        ui.updateFonts();
        ScreenUtils.clear(ui.theme().background);
        stage.act(Math.min(Gdx.graphics.getDeltaTime(), 1f / 15f));
        stage.draw();
    }

    @Override public void resize(int width, int height) {
        if (stage != null) {
            stage.getViewport().update(width, height, true);
            ui.refreshPlatformInsets();
            stage.windowInsetsChanged();
        }
    }

    @Override public void pause() { if (stage != null) stage.cancelInteraction(); }
    public UiContext context() { return ui; }
    public UiStage stage() { return stage; }

    @Override public void dispose() {
        if (stage != null) stage.dispose();
        if (ui != null) ui.dispose();
        Gdx.input.setInputProcessor(previousInput);
    }
}
