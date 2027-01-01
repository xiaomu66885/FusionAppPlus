package com.android.aluaide.next

import android.app.Dialog
import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatDialog
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * 供 Lua import 重定向使用的对话框兼容壳：
 * 与系统 / Material 原生类构造函数、方法签名完全一致，仅重写 create() / show()，
 * 在对话框创建或显示后调用 [FusionViewTheme.applyDialog] 把整棵对话框视图树
 * （包括 Lua `loadlayout` 直接 new 出来的自定义 View）换成项目调色板。
 *
 * import.lua 会把 MaterialAlertDialogBuilder / AlertDialog.Builder / Dialog 等类名
 * 映射到这些类；即使不经过 Lua（模板内部 Java 代码），FusionViewTheme 的 inflater
 * 拦截与 attach 监听也会兜底处理。
 */

class FusionMaterialAlertDialogBuilder : MaterialAlertDialogBuilder {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun create(): AlertDialog {
        val d = super.create()
        FusionViewTheme.applyDialog(d)
        return d
    }

    override fun show(): AlertDialog {
        val d = super.show()
        FusionViewTheme.applyDialog(d)
        return d
    }
}

class FusionAppCompatAlertDialogBuilder : AlertDialog.Builder {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun create(): AlertDialog {
        val d = super.create()
        FusionViewTheme.applyDialog(d)
        return d
    }

    override fun show(): AlertDialog {
        val d = super.show()
        FusionViewTheme.applyDialog(d)
        return d
    }
}

class FusionFrameworkAlertDialogBuilder : android.app.AlertDialog.Builder {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun create(): android.app.AlertDialog {
        val d = super.create()
        FusionViewTheme.applyDialog(d)
        return d
    }

    override fun show(): android.app.AlertDialog {
        val d = super.show()
        FusionViewTheme.applyDialog(d)
        return d
    }
}

open class FusionDialog : Dialog {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun show() {
        super.show()
        FusionViewTheme.applyDialog(this)
    }
}

open class FusionAppCompatDialog : AppCompatDialog {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun show() {
        super.show()
        FusionViewTheme.applyDialog(this)
    }
}

open class FusionBottomSheetDialog : BottomSheetDialog {
    constructor(context: Context) : super(context)
    constructor(context: Context, themeResId: Int) : super(context, themeResId)

    override fun show() {
        super.show()
        FusionViewTheme.applyDialog(this)
    }
}
