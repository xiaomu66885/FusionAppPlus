package com.android.aluaide.project;

import android.os.Bundle;

import java.util.ArrayList;

import io.github.rosemoe.sora.lang.Language;
import io.github.rosemoe.sora.lang.QuickQuoteHandler;
import io.github.rosemoe.sora.lang.analysis.AnalyzeManager;
import io.github.rosemoe.sora.lang.analysis.SimpleAnalyzeManager;
import io.github.rosemoe.sora.lang.completion.CompletionPublisher;
import io.github.rosemoe.sora.lang.format.Formatter;
import io.github.rosemoe.sora.lang.smartEnter.NewlineHandler;
import io.github.rosemoe.sora.lang.styling.MappedSpans;
import io.github.rosemoe.sora.lang.styling.SpanFactory;
import io.github.rosemoe.sora.lang.styling.Styles;
import io.github.rosemoe.sora.lang.styling.TextStyle;
import io.github.rosemoe.sora.text.CharPosition;
import io.github.rosemoe.sora.text.ContentReference;
import io.github.rosemoe.sora.widget.SymbolPairMatch;

/**
 * Dedicated XML syntax language for the AndroidManifest.xml editor.
 *
 * The manifest editor runs on the app's Sora based code editor (LuaEditor) but uses its own
 * palette: tag names, attribute names, attribute values, comments, entities and the XML
 * declaration all get distinct style slots (0x15, 0x65, 0x18, 0x16, 0x19, 0x1a, 0x66) whose
 * colours are written directly into the editor's EditorColorScheme by ManifestEditorActivity.
 * Nothing here depends on the Lua highlighter or on the user's Lua editor theme.
 */
public class XmlLanguage implements Language {

    private static final long STYLE_TEXT = TextStyle.makeStyle(5);
    private static final long STYLE_TAG = TextStyle.makeStyle(0x15, 0, true, false, false);
    private static final long STYLE_COMMENT = TextStyle.makeStyle(0x16);
    private static final long STYLE_STRING = TextStyle.makeStyle(0x18);
    private static final long STYLE_ENTITY = TextStyle.makeStyle(0x19);
    private static final long STYLE_DECL = TextStyle.makeStyle(0x1a);
    private static final long STYLE_ATTR = TextStyle.makeStyle(0x65);
    private static final long STYLE_PUNCT = TextStyle.makeStyle(0x66);

    private final SymbolPairMatch symbolPairs = new SymbolPairMatch();

    private final AnalyzeManager analyzeManager = new SimpleAnalyzeManager<Object>() {
        @Override
        protected Styles analyze(StringBuilder text, Delegate<Object> delegate) {
            return analyzeXml(text == null ? "" : text, delegate);
        }
    };

    public XmlLanguage() {
        symbolPairs.putPair('(', new SymbolPairMatch.SymbolPair("(", ")"));
        symbolPairs.putPair('[', new SymbolPairMatch.SymbolPair("[", "]"));
        symbolPairs.putPair('{', new SymbolPairMatch.SymbolPair("{", "}"));
        symbolPairs.putPair('"', new SymbolPairMatch.SymbolPair("\"", "\""));
        symbolPairs.putPair('\'', new SymbolPairMatch.SymbolPair("'", "'"));
    }

    // ------------------------------------------------------------------ tokenizer

    private static Styles analyzeXml(CharSequence text, SimpleAnalyzeManager.Delegate<Object> delegate) {
        int length = text.length();
        int lineCount = 1;
        for (int i = 0; i < length; i++) {
            if (text.charAt(i) == '\n') {
                lineCount++;
            }
        }
        int[] lineStarts = new int[lineCount];
        int li = 1;
        for (int i = 0; i < length; i++) {
            if (text.charAt(i) == '\n') {
                lineStarts[li++] = i + 1;
            }
        }

        ArrayList<long[]> tokens = new ArrayList<>();
        int i = 0;
        while (i < length) {
            if (delegate != null && (i & 0x3FF) == 0 && delegate.isCancelled()) {
                break;
            }
            char c = text.charAt(i);
            if (c == '<') {
                if (startsWith(text, i, "<!--")) {
                    int end = indexOf(text, "-->", i + 4);
                    end = end < 0 ? length : end + 3;
                    tokens.add(new long[]{i, end, STYLE_COMMENT});
                    i = end;
                    continue;
                }
                if (startsWith(text, i, "<![CDATA[")) {
                    int end = indexOf(text, "]]>", i + 9);
                    end = end < 0 ? length : end + 3;
                    tokens.add(new long[]{i, end, STYLE_DECL});
                    i = end;
                    continue;
                }
                if (startsWith(text, i, "<!")) {
                    int end = scanTagEnd(text, i + 2, length);
                    tokens.add(new long[]{i, end, STYLE_COMMENT});
                    i = Math.max(end, i + 1);
                    continue;
                }
                int end = scanTagEnd(text, i + 1, length);
                tokenizeTag(text, i, end, tokens);
                i = Math.max(end, i + 1);
                continue;
            }
            if (c == '&') {
                int end = scanEntity(text, i, length);
                if (end > i) {
                    tokens.add(new long[]{i, end, STYLE_ENTITY});
                    i = end;
                    continue;
                }
            }
            i++;
        }

        MappedSpans.Builder builder = new MappedSpans.Builder();
        int tokenIndex = 0;
        int tokenCount = tokens.size();
        for (int line = 0; line < lineCount; line++) {
            if (delegate != null && delegate.isCancelled()) {
                break;
            }
            int lineStart = lineStarts[line];
            int lineEnd = line + 1 < lineCount ? lineStarts[line + 1] - 1 : length;
            while (tokenIndex < tokenCount && tokens.get(tokenIndex)[1] <= lineStart) {
                tokenIndex++;
            }
            ArrayList<long[]> segments = null;
            for (int k = tokenIndex; k < tokenCount; k++) {
                long[] token = tokens.get(k);
                if (token[0] >= lineEnd) {
                    break;
                }
                int s = (int) Math.max(token[0], lineStart);
                int e = (int) Math.min(token[1], lineEnd);
                if (e <= s) {
                    continue;
                }
                if (segments == null) {
                    segments = new ArrayList<>();
                }
                segments.add(new long[]{s - lineStart, e - lineStart, token[2]});
            }
            emitLine(builder, line, segments, lineEnd - lineStart);
        }
        builder.determine(Math.max(0, lineCount - 1));
        builder.addNormalIfNull();
        return new Styles(builder.build());
    }

    private static void emitLine(MappedSpans.Builder builder, int line,
                                 ArrayList<long[]> segments, int lineLength) {
        if (segments == null || segments.isEmpty()) {
            builder.add(line, SpanFactory.obtain(0, STYLE_TEXT));
            return;
        }
        int pos = 0;
        long current = -1;
        for (int k = 0; k < segments.size(); k++) {
            long[] seg = segments.get(k);
            int s = (int) seg[0];
            int e = (int) seg[1];
            long style = seg[2];
            if (s < pos) {
                s = pos;
            }
            if (e <= s) {
                continue;
            }
            if (s > pos) {
                if (current != STYLE_TEXT) {
                    builder.add(line, SpanFactory.obtain(pos, STYLE_TEXT));
                    current = STYLE_TEXT;
                }
                pos = s;
            }
            if (current != style) {
                builder.add(line, SpanFactory.obtain(pos, style));
                current = style;
            }
            pos = e;
        }
        if (current == -1) {
            builder.add(line, SpanFactory.obtain(0, STYLE_TEXT));
        } else if (current != STYLE_TEXT && pos < lineLength) {
            builder.add(line, SpanFactory.obtain(pos, STYLE_TEXT));
        }
    }

    private static void tokenizeTag(CharSequence text, int start, int end, ArrayList<long[]> tokens) {
        int i = start;
        if (i < end && text.charAt(i) == '<') {
            tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
            i++;
        }
        boolean pi = false;
        if (i < end && text.charAt(i) == '?') {
            pi = true;
            tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
            i++;
        }
        if (i < end && text.charAt(i) == '/') {
            tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
            i++;
        }
        while (i < end && isSpace(text.charAt(i))) {
            i++;
        }
        int nameStart = i;
        while (i < end && isNameChar(text.charAt(i))) {
            i++;
        }
        if (i > nameStart) {
            tokens.add(new long[]{nameStart, i, pi ? STYLE_DECL : STYLE_TAG});
        }
        while (i < end) {
            char c = text.charAt(i);
            if (isSpace(c)) {
                i++;
                continue;
            }
            if (c == '>') {
                tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
                i++;
                break;
            }
            if ((c == '/' || c == '?') && i + 1 < end && text.charAt(i + 1) == '>') {
                tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
                tokens.add(new long[]{i + 1, i + 2, STYLE_PUNCT});
                i += 2;
                break;
            }
            if (c == '=') {
                tokens.add(new long[]{i, i + 1, STYLE_PUNCT});
                i++;
                continue;
            }
            if (c == '"' || c == '\'') {
                int valueStart = i;
                char quote = c;
                i++;
                while (i < end && text.charAt(i) != quote) {
                    i++;
                }
                if (i < end) {
                    i++;
                }
                tokens.add(new long[]{valueStart, i, STYLE_STRING});
                continue;
            }
            int attrStart = i;
            while (i < end && isAttrChar(text.charAt(i))) {
                i++;
            }
            if (i == attrStart) {
                i++;
                continue;
            }
            tokens.add(new long[]{attrStart, i, STYLE_ATTR});
        }
    }

    private static int scanTagEnd(CharSequence text, int from, int length) {
        char quote = 0;
        for (int i = from; i < length; i++) {
            char c = text.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '>') {
                return i + 1;
            } else if (c == '<') {
                return i;
            }
        }
        return length;
    }

    private static int scanEntity(CharSequence text, int start, int length) {
        int max = Math.min(length, start + 14);
        for (int i = start + 1; i < max; i++) {
            char c = text.charAt(i);
            if (c == ';') {
                return i > start + 1 ? i + 1 : start;
            }
            if (!(Character.isLetterOrDigit(c) || c == '#' || c == 'x' || c == 'X')) {
                return start;
            }
        }
        return start;
    }

    private static boolean startsWith(CharSequence text, int offset, String prefix) {
        if (offset < 0 || offset + prefix.length() > text.length()) {
            return false;
        }
        for (int i = 0; i < prefix.length(); i++) {
            if (text.charAt(offset + i) != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    private static int indexOf(CharSequence text, String needle, int from) {
        int limit = text.length() - needle.length();
        for (int i = Math.max(0, from); i <= limit; i++) {
            if (startsWith(text, i, needle)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static boolean isNameChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ':' || c == '.';
    }

    private static boolean isAttrChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ':' || c == '.';
    }

    // ------------------------------------------------------------------ Language API

    @Override
    public void destroy() {
    }

    @Override
    public AnalyzeManager getAnalyzeManager() {
        return analyzeManager;
    }

    /** Non-null no-op formatter: Sora dereferences it without null checks (isFormatting etc.). */
    private static final Formatter NO_OP_FORMATTER = new Formatter() {
        @Override
        public void cancel() {
        }

        @Override
        public void destroy() {
        }

        @Override
        public void format(io.github.rosemoe.sora.text.Content content,
                           io.github.rosemoe.sora.text.TextRange cursorRange) {
        }

        @Override
        public void formatRegion(io.github.rosemoe.sora.text.Content content,
                                 io.github.rosemoe.sora.text.TextRange range,
                                 io.github.rosemoe.sora.text.TextRange cursorRange) {
        }

        @Override
        public boolean isRunning() {
            return false;
        }

        @Override
        public void setReceiver(Formatter.FormatResultReceiver receiver) {
        }
    };

    @Override
    public Formatter getFormatter() {
        return NO_OP_FORMATTER;
    }

    /** Auto-indent for XML: +4 after an opening tag, -4 before a closing tag. */
    @Override
    public int getIndentAdvance(ContentReference reference, int line, int column) {
        if (reference == null || line < 0 || line >= reference.getLineCount()) {
            return 0;
        }
        String lineText;
        try {
            lineText = reference.getLine(line);
        } catch (Throwable error) {
            return 0;
        }
        if (lineText == null) {
            return 0;
        }
        String trimmed = lineText.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        if (trimmed.startsWith("</")) {
            return -4;
        }
        if (trimmed.startsWith("<")
                && trimmed.endsWith(">")
                && !trimmed.endsWith("/>")
                && !trimmed.endsWith("?>")
                && !trimmed.endsWith("-->")
                && !trimmed.endsWith("]]>")
                && !trimmed.startsWith("<!")) {
            return 4;
        }
        return 0;
    }

    @Override
    public int getInterruptionLevel() {
        return 1;
    }

    @Override
    public NewlineHandler[] getNewlineHandlers() {
        return null;
    }

    @Override
    public QuickQuoteHandler getQuickQuoteHandler() {
        return null;
    }

    @Override
    public SymbolPairMatch getSymbolPairs() {
        return symbolPairs;
    }

    @Override
    public void requireAutoComplete(ContentReference reference, CharPosition position,
                                    CompletionPublisher publisher, Bundle extraArguments) {
    }

    @Override
    public boolean useTab() {
        return false;
    }
}
