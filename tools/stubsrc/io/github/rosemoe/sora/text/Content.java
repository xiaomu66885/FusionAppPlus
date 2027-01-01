package io.github.rosemoe.sora.text;

public class Content implements CharSequence {
    public Content() {}
    public int length() { return 0; }
    public char charAt(int i) { return 0; }
    public CharSequence subSequence(int s, int e) { return ""; }
    public String toString() { return ""; }
    public void addContentListener(ContentListener l) {}
    public void removeContentListener(ContentListener l) {}
    public void replace(int s, int e, CharSequence t) {}
    public void insert(int i, CharSequence t) {}
    public void delete(int s, int e) {}
    public Cursor getCursor() { return null; }
    public int getLineCount() { return 0; }
    public String getLineString(int line) { return ""; }
    public int getCharIndex(int line, int col) { return 0; }
    public int getColumnCount(int line) { return 0; }
}
