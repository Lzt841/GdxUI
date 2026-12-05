package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Files;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiContext;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiFormTest {
    @Test void requiredValidationReplacesHelpAndResetRetainsValueAndRules() {
        UiContext ui = NoGlUiContext.create();
        UiTextField name = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Name", name).required(true)
            .requiredMessage("Please enter your name").help("Shown on your profile");
        assertEquals("Shown on your profile", item.getMessage());
        assertFalse(item.hasValidated());
        name.setText("   ");
        assertFalse(item.validateValue());
        assertEquals("Please enter your name", item.getError());
        assertEquals(item.getError(), item.getMessage());
        assertTrue(name.hasError());
        item.resetValidation();
        assertEquals("   ", name.getText());
        assertTrue(item.isRequired());
        assertFalse(item.hasValidated());
        assertFalse(name.hasError());
        assertEquals("Shown on your profile", item.getMessage());
        assertFalse(item.validateValue());
    }

    @Test void allFieldsValidateEvenWhenTheFirstHasAnError() {
        UiContext ui = NoGlUiContext.create();
        AtomicInteger calls = new AtomicInteger();
        UiFormItem one = new UiFormItem(ui, "One", new UiTextField(ui)).required(true);
        UiFormItem two = new UiFormItem(ui, "Two", new UiTextField(ui)).validator(value -> {
            calls.incrementAndGet(); return "Invalid value";
        });
        UiForm form = new UiForm(ui).addItem(one).addItem(two);
        assertFalse(form.validateForm());
        assertEquals(1, calls.get());
        assertTrue(one.hasError());
        assertTrue(two.hasError());
        form.resetValidation();
        assertFalse(one.hasError());
        assertFalse(two.hasError());
        assertFalse(one.hasValidated());
    }

    @Test void customActorCanProvideAValueWithoutChangingItsState() {
        UiContext ui = NoGlUiContext.create();
        String[] state = {"bad"};
        UiFormItem item = new UiFormItem(ui, "Code", new Actor()).value(() -> state[0])
            .validator(value -> value.equals("valid") ? null : "Use a valid code");
        assertFalse(item.validateValue());
        assertEquals("bad", state[0]);
        state[0] = "valid";
        assertTrue(item.validateValue());
        assertEquals("", item.getError());
        state[0] = null;
        item.required(true);
        assertFalse(item.validateValue());
    }

    @Test void aCustomFieldWithoutRulesNeedsNoValueSupplier() {
        UiFormItem item = new UiFormItem(NoGlUiContext.create(), "Preview", new Actor());
        assertTrue(item.validateValue());
        item.required(true);
        assertThrows(IllegalStateException.class, item::validateValue);
    }

    @Test void selectAndMultilineFieldsHaveDefaultValueReaders() {
        UiContext ui = NoGlUiContext.create();
        UiSelect select = new UiSelect(ui, "", "Choice");
        UiFormItem selection = new UiFormItem(ui, "Choice", select).required(true);
        assertFalse(selection.validateValue());
        select.setSelected("Choice");
        assertTrue(selection.validateValue());
        UiTextArea area = new UiTextArea(ui);
        UiFormItem paragraph = new UiFormItem(ui, "Description", area).required(true);
        assertFalse(paragraph.validateValue());
        area.setText("Paragraph\nsecond line");
        assertTrue(paragraph.validateValue());
    }

    @Test void validationWaitsForTheAcceptedValueAfterAChangeVeto() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Name", field).required(true);
        assertFalse(item.validateValue());
        item.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); }
        });
        field.setText("Vetoed");
        assertEquals("", field.getText());
        item.act(0);
        assertTrue(item.hasError());
    }

    @Test void rejectedEditsRetainServerFeedbackUntilTheValueReallyChanges() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui); field.setText("Original");
        UiFormItem item = new UiFormItem(ui, "Name", field).error("Name is already registered");
        ChangeListener veto = new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { event.cancel(); }
        };
        item.addListener(veto);
        field.setText("Rejected"); item.act(0);
        assertEquals("Original", field.getText());
        assertEquals("Name is already registered", item.getError());
        assertTrue(field.hasError());
        item.removeListener(veto);
        field.setText("Accepted"); item.act(0);
        assertEquals("Accepted", field.getText());
        assertFalse(item.hasError());
        assertFalse(field.hasError());
    }

    @Test void unchangedFeedbackDoesNotInvalidateAncestorsOnEveryValidation() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Name", field).validator(value -> "Still invalid");
        TrackingGroup root = new TrackingGroup(); root.addActor(item);
        item.setWidth(250);
        assertFalse(item.validateValue());
        item.setHeight(item.getPrefHeight()); item.validate();
        root.invalidations = 0;
        assertFalse(item.validateValue());
        assertEquals(0, root.invalidations);
        field.setText("Edited"); item.act(0);
        assertEquals("Still invalid", item.getError());
        assertEquals(0, root.invalidations);
        item.help("A hidden help message");
        assertEquals(0, root.invalidations);
        item.error("A different error");
        assertTrue(root.invalidations > 0);
    }

    @Test void validationTracksEditsOnlyAfterExplicitValidation() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Name", field).required(true);
        field.setText("A"); item.act(0);
        assertFalse(item.hasValidated());
        field.setText("");
        assertFalse(item.validateValue());
        field.setText("Accepted"); item.act(0);
        assertFalse(item.hasError());
        assertTrue(item.hasValidated());
        item.resetValidation();
        field.setText(""); item.act(0);
        assertFalse(item.hasError());
        assertFalse(item.hasValidated());
    }

    @Test void automaticValidationCanBeDisabledForSubmitOnlyForms() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Name", field).required(true).validateOnChange(false);
        assertFalse(item.validateValue());
        field.setText("Ready"); item.act(0);
        assertTrue(item.hasError());
        assertTrue(item.validateValue());
    }

    @Test void hiddenDisabledAndRemovedFieldsDoNotBlockSubmission() {
        UiContext ui = NoGlUiContext.create();
        UiTextField hiddenField = new UiTextField(ui), disabledField = new UiTextField(ui);
        UiFormItem hidden = new UiFormItem(ui, "Hidden", hiddenField).required(true);
        UiFormItem disabled = new UiFormItem(ui, "Disabled", disabledField).required(true);
        UiFormItem removed = new UiFormItem(ui, "Removed", new UiTextField(ui)).required(true);
        UiForm form = new UiForm(ui).addItem(hidden).addItem(disabled).addItem(removed);
        hidden.setVisible(false); disabledField.setDisabled(true); removed.remove();
        assertTrue(form.validateForm());
        assertEquals(2, form.getItems().size());
        hidden.setVisible(true); hiddenField.setVisible(false);
        assertTrue(form.validateForm());
        hiddenField.setVisible(true);
        assertFalse(form.validateForm());
        assertThrows(UnsupportedOperationException.class, () -> form.getItems().clear());
    }

    @Test void itemStacksItsLabelAndWrapsFeedbackAtNarrowWidths() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui);
        UiFormItem item = new UiFormItem(ui, "Display name", field).required(true)
            .help("A helpful message that should wrap onto several lines in a small window.");
        item.setWidth(520); item.setHeight(item.getPrefHeight()); item.validate();
        assertFalse(item.isStacked());
        assertTrue(field.getX() > 0);
        assertEquals(520, field.getRight(), .01f);
        float wideHeight = item.getHeight();
        item.setWidth(200); item.setHeight(item.getPrefHeight()); item.validate();
        assertTrue(item.isStacked());
        assertEquals(0, field.getX(), .01f);
        assertEquals(200, field.getWidth(), .01f);
        assertTrue(item.getHeight() > wideHeight);
        for (Actor actor : item.getChildren()) {
            assertTrue(actor.getX() >= 0);
            assertTrue(actor.getRight() <= 200.01f);
            assertTrue(actor.getY() >= -.01f);
        }
        assertEquals(0, item.getMinWidth());
    }

    @Test void formTracksWidthAwareFieldHeightAndSpacing() {
        UiContext ui = NoGlUiContext.create();
        UiForm form = new UiForm(ui).gap(10);
        UiFormItem one = new UiFormItem(ui, "One", new WrappingField());
        UiFormItem two = new UiFormItem(ui, "Two", new WrappingField());
        form.addItem(one).addItem(two);
        form.setWidth(520); form.setHeight(form.getPrefHeight()); form.validate();
        assertEquals(form.getHeight(), one.getTop(), .01f);
        assertEquals(10, one.getY() - two.getTop(), .01f);
        float wide = form.getHeight();
        form.setWidth(150); form.setHeight(form.getPrefHeight()); form.validate();
        assertTrue(form.getHeight() > wide);
        assertEquals(150, one.getField().getWidth(), .01f);
        assertEquals(0, two.getY(), .01f);
        two.setVisible(false);
        assertEquals(one.getPrefHeight(), form.getPrefHeight(), .01f);
        assertEquals(0, form.getMinWidth());
    }

    @Test void visibilityChangesInvalidateTheRealParentLayoutAndCollapseItemSpace() {
        Files previousFiles = Gdx.files;
        try {
            // Cell.defaults uses the Files instance as an application identity.
            // A non-null identity prevents its initialization from recursing in
            // this pure layout fixture; no filesystem operations are required.
            if (Gdx.files == null) Gdx.files = (Files)Proxy.newProxyInstance(Files.class.getClassLoader(),
                new Class<?>[]{Files.class}, (proxy, method, args) -> {
                    throw new UnsupportedOperationException("Layout must not access the filesystem");
                });
            UiContext ui = NoGlUiContext.create();
            UiFormItem one = new UiFormItem(ui, "One", new UiTextField(ui));
            UiFormItem two = new UiFormItem(ui, "Two", new UiTextField(ui));
            UiForm form = new UiForm(ui).addItem(one).addItem(two);
            Table parent = new Table(); parent.add(form).growX().minWidth(0);
            parent.setSize(520, 400); parent.validate();
            assertFalse(parent.needsLayout());
            float fullHeight = form.getHeight();
            two.setVisible(false);
            assertTrue(parent.needsLayout());
            assertTrue(form.needsLayout());
            parent.validate();
            assertFalse(parent.needsLayout());
            assertTrue(form.getHeight() < fullHeight);
            assertEquals(one.getPrefHeight(), form.getHeight(), .01f);
            two.setVisible(true);
            assertTrue(parent.needsLayout());
            parent.validate();
            assertEquals(fullHeight, form.getHeight(), .01f);
            form.setVisible(false);
            assertTrue(parent.needsLayout());
            parent.validate();
            assertFalse(parent.needsLayout());
            form.setVisible(false);
            assertFalse(parent.needsLayout(), "Setting the same visibility should not invalidate again");
            form.setVisible(true);
            assertTrue(parent.needsLayout());
        } finally {
            Gdx.files = previousFiles;
        }
    }

    @Test void fontScalingAndLiveLocalizationReflowLabelAndFeedback() {
        UiContext ui = NoGlUiContext.create();
        UiFormItem item = new UiFormItem(ui, "Name", new UiTextField(ui))
            .help("Help text that uses more than one word");
        item.setWidth(180);
        float initial = item.getPrefHeight();
        ui.fonts().setScaleMultiplier(2);
        assertTrue(item.getPrefHeight() > initial);
        item.localizeLabel("empty.description");
        float englishHeight = item.getPrefHeight();
        item.label("A longer label that must wrap into additional lines at this width");
        assertTrue(item.getPrefHeight() > englishHeight);
    }

    @Test void externalErrorsCanBeResetWithoutReplacingTheField() {
        UiContext ui = NoGlUiContext.create();
        UiTextField field = new UiTextField(ui); field.setText("existing");
        UiFormItem item = new UiFormItem(ui, "Name", field).help("Hint");
        item.error("Already used");
        assertTrue(item.hasError());
        assertEquals("Already used", item.getMessage());
        item.resetValidation();
        assertSame(field, item.getField());
        assertEquals("existing", field.getText());
        assertEquals("Hint", item.getMessage());
    }

    @Test void invalidConfigurationFailsImmediately() {
        UiContext ui = NoGlUiContext.create();
        UiFormItem item = new UiFormItem(ui, "Name", new Actor());
        assertThrows(IllegalArgumentException.class, () -> new UiForm(null));
        assertThrows(IllegalArgumentException.class, () -> new UiFormItem(ui, "Name", null));
        assertThrows(IllegalArgumentException.class, () -> item.value(null));
        assertThrows(IllegalArgumentException.class, () -> item.requiredMessage(" "));
        assertThrows(IllegalArgumentException.class, () -> item.labelWidth(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> item.breakpoint(0));
        UiForm form = new UiForm(ui);
        assertThrows(IllegalArgumentException.class, () -> form.addItem(null));
        assertThrows(IllegalArgumentException.class, () -> form.gap(-1));
        assertThrows(IllegalArgumentException.class, () -> form.labelWidth(Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> form.breakpoint(-1));
    }

    private static final class WrappingField extends Widget {
        @Override public float getPrefWidth() { return 320; }
        @Override public float getPrefHeight() { return 24 * (float)Math.ceil(320 / Math.max(1, getWidth())); }
    }
    private static final class TrackingGroup extends WidgetGroup {
        int invalidations;
        @Override public void invalidate() { super.invalidate(); invalidations++; }
    }
}
