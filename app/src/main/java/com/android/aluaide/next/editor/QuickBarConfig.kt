package com.android.aluaide.next.editor

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** 快捷功能栏支持的动作类型。 */
enum class QuickActionType(val id: String, val label: String, val needsText: Boolean) {
    NONE("none", "无", false),
    INSERT("insert", "插入文本", true),
    FIND_REPLACE("find_replace", "查找替换", false),
    COPY("copy", "复制", false),
    CUT("cut", "剪切", false),
    PASTE("paste", "粘贴", false),
    COPY_LINE("copy_line", "复制行", false),
    CUT_LINE("cut_line", "剪切行", false),
    DELETE_LINE("delete_line", "删除行", false),
    CLEAR_LINE("clear_line", "清空行", false),
    UNDO("undo", "撤销", false),
    REDO("redo", "重做", false),
    SELECT_ALL("select_all", "全选", false),
    CURSOR_LEFT("cursor_left", "光标左移", false),
    CURSOR_RIGHT("cursor_right", "光标右移", false),
    CURSOR_UP("cursor_up", "光标上移", false),
    CURSOR_DOWN("cursor_down", "光标下移", false),
    LINE_START("line_start", "光标到行首", false),
    LINE_END("line_end", "光标到行尾", false),
    INDENT("indent", "增加缩进", false),
    UNINDENT("unindent", "减少缩进", false);

    companion object {
        fun fromId(id: String?): QuickActionType = entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class QuickAction(val type: QuickActionType, val text: String = "")

data class QuickItem(
    val id: String,
    val title: String,
    val shortPress: QuickAction,
    val longPress: QuickAction = QuickAction(QuickActionType.NONE)
)

data class QuickGroup(val id: String, val name: String, val items: List<QuickItem>)

/**
 * 快捷功能栏配置存储（SharedPreferences + JSON）。
 * 支持多套配置组，每组是有序的快捷项列表；编辑页使用 active 组。
 */
object QuickBarStore {
    private const val PREF = "fusion_quick_bar"
    private const val KEY_GROUPS = "groups_json"
    private const val KEY_ACTIVE = "active_group"
    const val DEFAULT_GROUP_ID = "default"

    fun prefs(c: Context): SharedPreferences = c.getSharedPreferences(PREF, Context.MODE_PRIVATE)

    fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(12)

    /** 默认配置：与原快捷栏一致的 27 个常用符号。 */
    fun defaultGroups(): MutableList<QuickGroup> {
        val symbols = listOf(
            "(", ")", "[", "]", "{", "}", "\"", "=", ":", ".", ",", "_",
            "+", "-", "*", "/", "\\", "%", "#", "^", "$", "|", "<", ">", "~", ";", "'"
        )
        val items = symbols.mapIndexed { index, s ->
            QuickItem(
                id = "sym_$index",
                title = s,
                shortPress = QuickAction(QuickActionType.INSERT, s)
            )
        }
        return mutableListOf(QuickGroup(DEFAULT_GROUP_ID, "默认", items))
    }

    fun loadGroups(c: Context): MutableList<QuickGroup> {
        val raw = prefs(c).getString(KEY_GROUPS, null)
        if (raw.isNullOrEmpty()) return defaultGroups()
        return try {
            val arr = JSONObject(raw).optJSONArray("groups") ?: return defaultGroups()
            val list = mutableListOf<QuickGroup>()
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                val items = mutableListOf<QuickItem>()
                val ia = g.optJSONArray("items") ?: JSONArray()
                for (j in 0 until ia.length()) {
                    val it = ia.optJSONObject(j) ?: continue
                    items.add(
                        QuickItem(
                            id = it.optString("id", newId()),
                            title = it.optString("title", ""),
                            shortPress = parseAction(it.optJSONObject("short")),
                            longPress = parseAction(it.optJSONObject("long"))
                        )
                    )
                }
                list.add(QuickGroup(g.optString("id", newId()), g.optString("name", "配置"), items))
            }
            if (list.isEmpty()) defaultGroups() else list
        } catch (_: Throwable) {
            defaultGroups()
        }
    }

    fun saveGroups(c: Context, groups: List<QuickGroup>) {
        val arr = JSONArray()
        for (g in groups) {
            val go = JSONObject()
            go.put("id", g.id)
            go.put("name", g.name)
            val ia = JSONArray()
            for (it in g.items) {
                val io = JSONObject()
                io.put("id", it.id)
                io.put("title", it.title)
                io.put("short", actionJson(it.shortPress))
                io.put("long", actionJson(it.longPress))
                ia.put(io)
            }
            go.put("items", ia)
            arr.put(go)
        }
        val root = JSONObject().put("groups", arr)
        prefs(c).edit().putString(KEY_GROUPS, root.toString()).apply()
    }

    fun activeGroupId(c: Context): String = prefs(c).getString(KEY_ACTIVE, DEFAULT_GROUP_ID) ?: DEFAULT_GROUP_ID

    fun setActiveGroup(c: Context, id: String) {
        prefs(c).edit().putString(KEY_ACTIVE, id).apply()
    }

    fun currentGroup(c: Context): QuickGroup {
        val groups = loadGroups(c)
        return groups.firstOrNull { it.id == activeGroupId(c) } ?: groups.first()
    }

    private fun actionJson(a: QuickAction): JSONObject =
        JSONObject().put("type", a.type.id).put("text", a.text)

    private fun parseAction(o: JSONObject?): QuickAction {
        if (o == null) return QuickAction(QuickActionType.NONE)
        return QuickAction(QuickActionType.fromId(o.optString("type", "none")), o.optString("text", ""))
    }
}
