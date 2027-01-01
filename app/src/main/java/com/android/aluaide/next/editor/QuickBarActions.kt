package com.android.aluaide.next.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import com.android.aluaide.ui.view.luaeditor.LuaEditor
import io.github.rosemoe.sora.widget.SelectionMovement

/** 快捷功能栏动作执行器：把配置里的动作落到当前编辑器上。 */
object QuickBarActions {

    fun execute(editor: LuaEditor?, action: QuickAction) {
        if (editor == null) return
        when (action.type) {
            QuickActionType.NONE -> {}
            QuickActionType.INSERT -> insertTemplate(editor, action.text)
            QuickActionType.FIND_REPLACE -> editor.e1()
            QuickActionType.COPY -> editor.copyText()
            QuickActionType.CUT -> editor.cutText()
            QuickActionType.PASTE -> editor.pasteText()
            QuickActionType.COPY_LINE -> copyLine(editor)
            QuickActionType.CUT_LINE -> editor.cutLine()
            QuickActionType.DELETE_LINE -> deleteLine(editor)
            QuickActionType.CLEAR_LINE -> clearLine(editor)
            QuickActionType.UNDO -> if (editor.canUndo()) editor.undo()
            QuickActionType.REDO -> if (editor.canRedo()) editor.redo()
            QuickActionType.SELECT_ALL -> editor.selectAll()
            QuickActionType.CURSOR_LEFT -> editor.moveSelection(SelectionMovement.LEFT)
            QuickActionType.CURSOR_RIGHT -> editor.moveSelection(SelectionMovement.RIGHT)
            QuickActionType.CURSOR_UP -> editor.moveSelection(SelectionMovement.UP)
            QuickActionType.CURSOR_DOWN -> editor.moveSelection(SelectionMovement.DOWN)
            QuickActionType.LINE_START -> editor.moveSelection(SelectionMovement.LINE_START)
            QuickActionType.LINE_END -> editor.moveSelection(SelectionMovement.LINE_END)
            QuickActionType.INDENT -> indent(editor)
            QuickActionType.UNINDENT -> unindent(editor)
        }
    }

    /**
     * 插入文本，支持占位符：
     *  $$ -> $；$T -> 当前选中文本；$S -> 插入后选区起点；$E -> 插入后选区终点。
     * 无选区时直接插入并把光标放到文本末尾（或 $S/$E 指定位置）。
     */
    fun insertTemplate(editor: LuaEditor, template: String) {
        val content = editor.text ?: return
        val cursor = content.cursor
        var start = cursor.left
        var end = cursor.right
        if (start > end) {
            val t = start
            start = end
            end = t
        }
        val len = content.length
        start = start.coerceIn(0, len)
        end = end.coerceIn(0, len)
        val selected = content.subSequence(start, end).toString()

        val sb = StringBuilder()
        var selStart = -1
        var selEnd = -1
        var i = 0
        while (i < template.length) {
            val c = template[i]
            if (c == '$' && i + 1 < template.length) {
                when (template[i + 1]) {
                    '$' -> {
                        sb.append('$')
                        i += 2
                        continue
                    }
                    'T' -> {
                        sb.append(selected)
                        i += 2
                        continue
                    }
                    'S' -> {
                        selStart = sb.length
                        i += 2
                        continue
                    }
                    'E' -> {
                        selEnd = sb.length
                        i += 2
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        val text = sb.toString()
        if (text.isEmpty() && selected.isEmpty()) return
        val caret = when {
            selStart >= 0 -> selStart
            selEnd >= 0 -> selEnd
            else -> text.length
        }
        editor.insertText(text, caret)
        if (selStart >= 0 && selEnd > selStart) {
            editor.setSelection(start + selStart, start + selEnd)
        }
        editor.ensureSelectionVisible()
    }

    private fun copyLine(editor: LuaEditor) {
        val content = editor.text ?: return
        val line = content.cursor.leftLine.coerceIn(0, content.lineCount - 1)
        val text = content.getLineString(line)
        val cm = editor.context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("line", text))
        Toast.makeText(editor.context, "已复制当前行", Toast.LENGTH_SHORT).show()
    }

    private fun deleteLine(editor: LuaEditor) {
        val content = editor.text ?: return
        val line = content.cursor.leftLine.coerceIn(0, content.lineCount - 1)
        val start = content.getCharIndex(line, 0)
        val end = if (line + 1 < content.lineCount) content.getCharIndex(line + 1, 0) else content.length
        editor.setSelection(start, end)
        editor.deleteText()
    }

    private fun clearLine(editor: LuaEditor) {
        val content = editor.text ?: return
        val line = content.cursor.leftLine.coerceIn(0, content.lineCount - 1)
        val start = content.getCharIndex(line, 0)
        val end = content.getCharIndex(line, content.getColumnCount(line))
        if (end > start) {
            editor.setSelection(start, end)
            editor.deleteText()
        }
    }

    private fun indent(editor: LuaEditor) {
        val content = editor.text ?: return
        val line = content.cursor.leftLine.coerceIn(0, content.lineCount - 1)
        val start = content.getCharIndex(line, 0)
        editor.setSelection(start)
        editor.insertText("\t", 1)
    }

    private fun unindent(editor: LuaEditor) {
        val content = editor.text ?: return
        val line = content.cursor.leftLine.coerceIn(0, content.lineCount - 1)
        val lineText = content.getLineString(line)
        val remove = when {
            lineText.startsWith("\t") -> 1
            lineText.startsWith("    ") -> 4
            lineText.startsWith("  ") -> 2
            else -> 0
        }
        if (remove > 0) {
            val start = content.getCharIndex(line, 0)
            editor.setSelection(start, start + remove)
            editor.deleteText()
        }
    }
}
