package com.lzt841.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.lzt841.gdxui.UiApplication;
import com.lzt841.gdxui.UiContext;
import com.lzt841.gdxui.UiStage;
import com.lzt841.gdxui.UiTheme;
import com.lzt841.ui.demo.ComponentGallery;

/** {@link com.badlogic.gdx.ApplicationListener} implementation shared by all platforms. */
public class Main extends UiApplication {
    private ComponentGallery gallery;

    @Override protected void build(UiContext ui, UiStage stage) {
        Preferences preferences = Gdx.app.getPreferences("GdxUI");
        ui.setTheme(preferences.getBoolean("dark", false) ? UiTheme.dark() : UiTheme.light());
        ui.setReducedMotion(preferences.getBoolean("reducedMotion", false));
        gallery = createGallery(ui);
        gallery.setFillParent(true);
        stage.content().addActor(gallery);
        stage.onBack(() -> gallery != null && gallery.navigateBack());
    }

    /** Creates the gallery after platform-specific page registration can be applied. */
    protected ComponentGallery createGallery(UiContext ui) { return new ComponentGallery(ui); }

    public ComponentGallery gallery() { return gallery; }

    @Override public void dispose() {
        if (gallery != null) gallery.dispose();
        super.dispose();
    }
}
