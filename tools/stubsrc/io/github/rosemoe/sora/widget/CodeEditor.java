package io.github.rosemoe.sora.widget;

import android.content.Context;
import android.graphics.Typeface;
import io.github.rosemoe.sora.lang.Language;
import io.github.rosemoe.sora.text.Content;
import io.github.rosemoe.sora.widget.schemes.EditorColorScheme;

public class CodeEditor extends android.view.View {
    public CodeEditor(Context c) { super(c); }
    public void setEditorLanguage(Language l) {}
    public void setText(CharSequence t) {}
    public Content getText() { return null; }
    public void setTextSize(float s) {}
    public void setTypefaceText(Typeface t) {}
    public void setLineNumberEnabled(boolean e) {}
    public void setColorScheme(EditorColorScheme s) {}
    public EditorColorScheme getColorScheme() { return null; }
    public void undo() {}
    public void redo() {}
    public void ensureSelectionVisible() {}
    public boolean canUndo() { return false; }
    public boolean canRedo() { return false; }
    public void insertText(String text, int offset) {}
    public void setSelection(int s, int e) {}
    public void deleteText() {}
    public void moveSelection(SelectionMovement m) {}
    public void selectAll() {}
    public void copyText() {}
    public void cutText() {}
    public void pasteText() {}
    public void cutLine() {}
}
