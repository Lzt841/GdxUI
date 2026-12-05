package com.lzt841.gdxui.widget;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.lzt841.gdxui.NoGlUiContext;
import com.lzt841.gdxui.UiControl;
import com.lzt841.gdxui.text.UiTextBoundary;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UiTextNavigationPerformanceTest {
    @Test void singleLineWordSelectionAndRepeatedCaretMovesReuseOneIndex() throws Exception {
        TextEditModel model = new TextEditModel(); model.setText(longWord() + " tail");
        model.selectWordAt(2000); assertEquals(longWord(), model.selectedText());
        long before = builds(model);
        for (int i = 0; i < 1000; i++) { model.setCaret(i, false); model.move(1, false, false); }
        assertEquals(before, builds(model));
        model.setCaret(3, false); model.insert("😀"); model.setCaret(4, false); assertEquals(3, model.getCaret());
        model.undo(); model.setCaret(4, false); assertEquals(4, model.getCaret());
        model.redo(); model.setCaret(4, false); assertEquals(3, model.getCaret());
    }
    @Test void multilineWordSelectionAndImeSelectionOnlyUpdatesReuseOneIndex() throws Exception {
        TextAreaModel model = new TextAreaModel(); model.setText(longWord() + "\ntail");
        model.selectWordAt(2000); assertEquals(longWord(), model.selectedText());
        long before = builds(model);
        for (int i = 0; i < 1000; i++) {
            model.setCaret(i, false); model.moveHorizontal(1, false, false);
            assertFalse(model.replaceExternal(new String(model.getText()), i + 1, i));
        }
        assertEquals(before, builds(model), "Equal IME snapshots must retain the same immutable document index");
        model.setCaret(3, false); model.insert("👨‍💻"); model.setCaret(6, false); assertEquals(3, model.getCaret());
        model.undo(); model.setCaret(6, false); assertEquals(6, model.getCaret());
        model.redo(); model.setCaret(6, false); assertEquals(3, model.getCaret());
    }
    @Test void settingTheSameDisabledStateDoesNotKeepAnIdleApplicationRendering() {
        Graphics old = Gdx.graphics; int[] requests = {0};
        Gdx.graphics = (Graphics)Proxy.newProxyInstance(Graphics.class.getClassLoader(), new Class<?>[]{Graphics.class}, (proxy, method, args) -> {
            if (method.getName().equals("requestRendering")) requests[0]++;
            Class<?> type = method.getReturnType();
            if (type == boolean.class) return false; if (type == int.class) return 0; if (type == float.class) return 0f; if (type == long.class) return 0L;
            return null;
        });
        try {
            UiControl control = new UiButton(NoGlUiContext.create(), "Action");
            int start = requests[0];
            for (int i = 0; i < 1000; i++) control.setDisabled(false);
            assertEquals(start, requests[0]);
            control.setDisabled(true); assertTrue(requests[0] > start); start = requests[0];
            for (int i = 0; i < 1000; i++) control.setDisabled(true);
            assertEquals(start, requests[0]);
        } finally { Gdx.graphics = old; }
    }
    private static String longWord() { StringBuilder out = new StringBuilder(); for (int i = 0; i < 4096; i++) out.append('a'); return out.toString(); }
    private static long builds(Object model) throws Exception {
        Field field = model.getClass().getDeclaredField("graphemes"); field.setAccessible(true);
        return ((UiTextBoundary.Index)field.get(model)).getBuildCount();
    }
}
